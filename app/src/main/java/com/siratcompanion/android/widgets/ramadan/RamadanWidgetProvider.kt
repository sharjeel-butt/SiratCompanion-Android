package com.siratcompanion.android.widgets.ramadan

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.siratcompanion.android.MainActivity
import com.siratcompanion.android.R
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.hijricalendar.HIJRI_MONTH_NAMES
import com.siratcompanion.android.hijricalendar.HijriCalendarHelper
import com.siratcompanion.android.location.FALLBACK_LOCATION
import com.siratcompanion.android.location.LocationCache
import com.siratcompanion.android.ramadan.RamadanHelper
import com.siratcompanion.android.ui.screens.prayer.PrayerDay
import com.siratcompanion.android.ui.screens.prayer.buildPrayerDay
import java.time.LocalDate
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.runBlocking

open class RamadanWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        PreferencesHelper.init(context)
        ids.forEach { update(context, manager, it, false) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != AppWidgetManager.ACTION_APPWIDGET_UPDATE) {
            val manager = AppWidgetManager.getInstance(context)
            val component = android.content.ComponentName(context, javaClass)
            onUpdate(context, manager, manager.getAppWidgetIds(component))
        }
    }

    companion object {
        private const val GOLD = "#F9A93B"

        fun update(context: Context, manager: AppWidgetManager, id: Int, wide: Boolean) {
            val offset = PreferencesHelper.getInt(StorageKeys.HIJRI_OFFSET, 0)
            val h = HijriCalendarHelper.getHijriDate(LocalDate.now(), offset)
            val hijri = "${h.day} ${HIJRI_MONTH_NAMES.getOrNull(h.month - 1) ?: ""} ${h.year}"
            val city = runCatching { runBlocking { LocationCache.load()?.cityName } }
                .getOrNull().orEmpty().ifBlank { FALLBACK_LOCATION.cityName }
                .uppercase(Locale.getDefault())
            val inRamadan = h.month == 9
            val prayerDay = if (inRamadan) runCatching { runBlocking { buildPrayerDay(0, offset) } }.getOrNull() else null
            val layout = if (wide) R.layout.widget_ramadan_wide else R.layout.widget_ramadan_compact
            val views = RemoteViews(context.packageName, layout)

            views.setTextViewText(R.id.ramadan_hijri, hijri)
            views.setTextViewText(R.id.ramadan_city, city)
            views.setViewVisibility(R.id.ramadan_countdown_state, if (inRamadan && prayerDay != null) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.ramadan_live_state, if (inRamadan && prayerDay != null) View.VISIBLE else View.GONE)

            if (inRamadan && prayerDay != null) {
                bindLiveState(views, prayerDay, wide)
            } else {
                val days = RamadanHelper.getRamadanInfo(offset)?.daysUntilStart?.coerceAtLeast(0) ?: 0
                views.setTextViewText(R.id.ramadan_days, context.resources.getQuantityString(R.plurals.widget_ramadan_days, days, days))
                views.setInt(R.id.ramadan_icon, "setColorFilter", Color.parseColor(GOLD))
            }

            val launch = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_DEEP_LINK, "home")
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            views.setOnClickPendingIntent(
                R.id.ramadan_root,
                PendingIntent.getActivity(context, if (wide) 9102 else 9101, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            )
            manager.updateAppWidget(id, views)
        }

        private fun bindLiveState(views: RemoteViews, day: PrayerDay, wide: Boolean) {
            val sahur = day.extras.firstOrNull { it.id == "imsak" }?.time.orEmpty()
            val iftar = day.timeFor("maghrib")
            val now = System.currentTimeMillis()
            val sahurTarget = targetEpoch(sahur, now)
            val iftarTarget = targetEpoch(iftar, now)
            val nextLabel: String
            val nextTime: String
            val nextTarget: Long
            if (sahurTarget != null && now < sahurTarget) {
                nextLabel = "Sahur"
                nextTime = sahur
                nextTarget = sahurTarget
            } else if (iftarTarget != null && now < iftarTarget) {
                nextLabel = "Iftar"
                nextTime = iftar
                nextTarget = iftarTarget
            } else {
                nextLabel = "Sahur"
                nextTime = sahur
                nextTarget = (sahurTarget ?: now) + 24L * 60L * 60L * 1000L
            }
            views.setTextViewText(R.id.ramadan_next_label, nextLabel)
            views.setTextViewText(R.id.ramadan_next_time, nextTime)
            views.setTextViewText(R.id.ramadan_sahur_time, sahur)
            views.setTextViewText(R.id.ramadan_iftar_time, iftar)
            val base = SystemClock.elapsedRealtime() + (nextTarget - now).coerceAtLeast(0L)
            views.setChronometer(R.id.ramadan_remaining, base, if (wide) "Remaining %s" else "Remaining %s", true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                views.setChronometerCountDown(R.id.ramadan_remaining, true)
            }
            views.setInt(R.id.ramadan_sahur_icon, "setColorFilter", Color.parseColor("#8490A6"))
            views.setInt(R.id.ramadan_iftar_icon, "setColorFilter", Color.parseColor(GOLD))
        }

        private fun targetEpoch(value: String, now: Long): Long? {
            val match = Regex("(\\d{1,2}):(\\d{2})(?:\\s*([AaPp][Mm]))?").find(value) ?: return null
            var hour = match.groupValues[1].toIntOrNull() ?: return null
            val minute = match.groupValues[2].toIntOrNull() ?: return null
            val amPm = match.groupValues.getOrNull(3).orEmpty().uppercase(Locale.US)
            if (amPm == "PM" && hour < 12) hour += 12
            if (amPm == "AM" && hour == 12) hour = 0
            return Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }
    }
}

class RamadanWideWidgetProvider : RamadanWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        PreferencesHelper.init(context)
        ids.forEach { update(context, manager, it, true) }
    }
}
