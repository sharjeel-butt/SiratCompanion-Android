package com.siratcompanion.android.widgets.faith

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.util.TypedValue
import android.widget.RemoteViews
import com.siratcompanion.android.MainActivity
import com.siratcompanion.android.R
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.prayer.AsrShadowRule
import com.siratcompanion.android.prayer.CalculationMethod
import com.siratcompanion.android.prayer.PrayerTimeCalculator
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

open class DailyFaithWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        PreferencesHelper.init(context.applicationContext)
        ids.forEach { update(context.applicationContext, manager, it, false) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action in REFRESH_ACTIONS) refresh(context.applicationContext, javaClass)
    }

    companion object {
        private const val PREFS = "sirat_settings"
        private val REFRESH_ACTIONS = setOf(
            AppWidgetManager.ACTION_APPWIDGET_UPDATE,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED
        )

        fun update(context: Context, manager: AppWidgetManager, id: Int, expanded: Boolean) {
            PreferencesHelper.init(context)
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val all = p.all
            fun number(key: String, fallback: Double): Double = when (val value = all[key]) {
                is Number -> value.toDouble()
                is String -> value.toDoubleOrNull() ?: fallback
                else -> fallback
            }
            fun text(key: String, fallback: String): String = all[key]?.toString() ?: fallback
            val manual = text("location_mode", "GPS").equals("Manual", ignoreCase = true)
            val lat = number(if (manual) "manual_lat" else "gps_lat", 33.6844)
            val lng = number(if (manual) "manual_lng" else "gps_lng", 73.0479)
            val method = runCatching {
                CalculationMethod.fromValue(text("calc_method", CalculationMethod.KARACHI.value))
            }.getOrDefault(CalculationMethod.KARACHI)
            val asr = runCatching {
                AsrShadowRule.fromValue(number("asr_rule", 1.0).toInt())
            }.getOrDefault(AsrShadowRule.STANDARD)
            val now = Date()
            val zoneOffset = TimeZone.getDefault().getOffset(now.time) / 3_600_000.0
            val values = runCatching {
                PrayerTimeCalculator.calculate(now, lat, lng, zoneOffset, method, asr).let {
                    listOf(it.fajr, it.dhuhr, it.asr, it.maghrib, it.isha)
                }
            }.getOrElse { listOf("--:--", "--:--", "--:--", "--:--", "--:--") }
            val friday = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
            val labels = listOf(
                context.getString(R.string.widget_fajr),
                context.getString(if (friday) R.string.prayer_jummah else R.string.widget_dhuhr),
                context.getString(R.string.widget_asr),
                context.getString(R.string.widget_maghrib),
                context.getString(R.string.widget_isha)
            )
            val views = RemoteViews(context.packageName,
                if (expanded) R.layout.widget_daily_faith_expanded else R.layout.widget_daily_faith_compact)
            val names = intArrayOf(R.id.faith_prayer_name_1, R.id.faith_prayer_name_2, R.id.faith_prayer_name_3, R.id.faith_prayer_name_4, R.id.faith_prayer_name_5)
            val timeIds = intArrayOf(R.id.faith_prayer_time_1, R.id.faith_prayer_time_2, R.id.faith_prayer_time_3, R.id.faith_prayer_time_4, R.id.faith_prayer_time_5)
            val rows = intArrayOf(R.id.faith_prayer_1, R.id.faith_prayer_2, R.id.faith_prayer_3, R.id.faith_prayer_4, R.id.faith_prayer_5)
            val prayerIds = arrayOf("fajr", "dhuhr", "asr", "maghrib", "isha")
            val format = PreferencesHelper.getString(StorageKeys.TIME_FORMAT, "System")
            labels.indices.forEach { index ->
                views.setTextViewText(names[index], labels[index])
                views.setTextViewTextSize(
                    names[index],
                    TypedValue.COMPLEX_UNIT_SP,
                    if (labels[index].length >= 7) 10.5f else 12f
                )
                views.setTextViewText(timeIds[index], adaptTime(context, values[index], format))
                views.setOnClickPendingIntent(rows[index], prayerPendingIntent(context, id, index, prayerIds[index]))
            }
            if (expanded) {
                views.setOnClickPendingIntent(R.id.faith_quran, pagePendingIntent(context, id, 10, "quran"))
                views.setOnClickPendingIntent(R.id.faith_hadith, pagePendingIntent(context, id, 11, "hadith"))
                views.setOnClickPendingIntent(R.id.faith_recitations, pagePendingIntent(context, id, 12, "recitations"))
                views.setOnClickPendingIntent(R.id.faith_duas, pagePendingIntent(context, id, 13, "duas"))
                views.setOnClickPendingIntent(R.id.faith_tasbih, pagePendingIntent(context, id, 14, "tasbih"))
            } else {
                views.setOnClickPendingIntent(R.id.daily_faith_root, pagePendingIntent(context, id, 0, "prayers"))
            }
            manager.updateAppWidget(id, views)
        }

        fun refreshAll(context: Context) {
            refresh(context, DailyFaithWidgetProvider::class.java)
            refresh(context, DailyFaithExpandedWidgetProvider::class.java)
        }

        private fun refresh(context: Context, provider: Class<*>) {
            val manager = AppWidgetManager.getInstance(context)
            val expanded = provider == DailyFaithExpandedWidgetProvider::class.java
            manager.getAppWidgetIds(ComponentName(context, provider)).forEach { update(context, manager, it, expanded) }
        }

        private fun prayerPendingIntent(context: Context, widgetId: Int, index: Int, prayer: String): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = "com.siratcompanion.android.OPEN_DAILY_FAITH_PRAYER_$prayer"
                putExtra(MainActivity.EXTRA_DEEP_LINK, "prayers")
                putExtra(MainActivity.EXTRA_PRAYER_TARGET, prayer)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(context, widgetId * 100 + index, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        private fun pagePendingIntent(context: Context, widgetId: Int, offset: Int, target: String): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = "com.siratcompanion.android.OPEN_DAILY_FAITH_$offset"
                putExtra(MainActivity.EXTRA_DEEP_LINK, target)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(context, widgetId * 100 + 50 + offset, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        private fun adaptTime(context: Context, value: String, format: String?): String {
            val match = Regex("(\\d+):(\\d+)\\s*([AP]M)?", RegexOption.IGNORE_CASE).find(value) ?: return value
            var hour = match.groupValues[1].toIntOrNull() ?: return value
            val minute = match.groupValues[2].toIntOrNull() ?: return value
            when (match.groupValues[3].uppercase(Locale.ROOT)) {
                "PM" -> if (hour != 12) hour += 12
                "AM" -> if (hour == 12) hour = 0
            }
            val use24 = when (format?.lowercase(Locale.ROOT)) {
                "24h", "24", "24-hour" -> true
                "12h", "12", "12-hour" -> false
                else -> DateFormat.is24HourFormat(context)
            }
            return if (use24) "%02d:%02d".format(Locale.ROOT, hour, minute)
            else "%d:%02d".format(Locale.ROOT, if (hour % 12 == 0) 12 else hour % 12, minute)
        }
    }
}

class DailyFaithExpandedWidgetProvider : DailyFaithWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        PreferencesHelper.init(context.applicationContext)
        ids.forEach { update(context.applicationContext, manager, it, true) }
    }
}
