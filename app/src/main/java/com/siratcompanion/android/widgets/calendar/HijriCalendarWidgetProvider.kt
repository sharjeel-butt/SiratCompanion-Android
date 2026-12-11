package com.siratcompanion.android.widgets.calendar

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.siratcompanion.android.MainActivity
import com.siratcompanion.android.R
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.hijricalendar.HIJRI_MONTH_NAMES
import com.siratcompanion.android.hijricalendar.HijriCalendarHelper
import com.siratcompanion.android.hijricalendar.HijriEngineResolver
import com.siratcompanion.android.i18n.L
import java.time.LocalDate

class HijriCalendarWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        PreferencesHelper.init(context.applicationContext)
        ids.forEach { update(context.applicationContext, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action in REFRESH_ACTIONS) refreshAll(context.applicationContext)
    }

    companion object {
        private val DAY_IDS = intArrayOf(
                R.id.calendar_day_0,
                R.id.calendar_day_1,
                R.id.calendar_day_2,
                R.id.calendar_day_3,
                R.id.calendar_day_4,
                R.id.calendar_day_5,
                R.id.calendar_day_6,
                R.id.calendar_day_7,
                R.id.calendar_day_8,
                R.id.calendar_day_9,
                R.id.calendar_day_10,
                R.id.calendar_day_11,
                R.id.calendar_day_12,
                R.id.calendar_day_13,
                R.id.calendar_day_14,
                R.id.calendar_day_15,
                R.id.calendar_day_16,
                R.id.calendar_day_17,
                R.id.calendar_day_18,
                R.id.calendar_day_19,
                R.id.calendar_day_20,
                R.id.calendar_day_21,
                R.id.calendar_day_22,
                R.id.calendar_day_23,
                R.id.calendar_day_24,
                R.id.calendar_day_25,
                R.id.calendar_day_26,
                R.id.calendar_day_27,
                R.id.calendar_day_28,
                R.id.calendar_day_29,
                R.id.calendar_day_30,
                R.id.calendar_day_31,
                R.id.calendar_day_32,
                R.id.calendar_day_33,
                R.id.calendar_day_34,
                R.id.calendar_day_35,
                R.id.calendar_day_36,
                R.id.calendar_day_37,
                R.id.calendar_day_38,
                R.id.calendar_day_39,
                R.id.calendar_day_40,
                R.id.calendar_day_41
        )
        private val DOT_IDS = intArrayOf(
                R.id.calendar_dot_0,
                R.id.calendar_dot_1,
                R.id.calendar_dot_2,
                R.id.calendar_dot_3,
                R.id.calendar_dot_4,
                R.id.calendar_dot_5,
                R.id.calendar_dot_6,
                R.id.calendar_dot_7,
                R.id.calendar_dot_8,
                R.id.calendar_dot_9,
                R.id.calendar_dot_10,
                R.id.calendar_dot_11,
                R.id.calendar_dot_12,
                R.id.calendar_dot_13,
                R.id.calendar_dot_14,
                R.id.calendar_dot_15,
                R.id.calendar_dot_16,
                R.id.calendar_dot_17,
                R.id.calendar_dot_18,
                R.id.calendar_dot_19,
                R.id.calendar_dot_20,
                R.id.calendar_dot_21,
                R.id.calendar_dot_22,
                R.id.calendar_dot_23,
                R.id.calendar_dot_24,
                R.id.calendar_dot_25,
                R.id.calendar_dot_26,
                R.id.calendar_dot_27,
                R.id.calendar_dot_28,
                R.id.calendar_dot_29,
                R.id.calendar_dot_30,
                R.id.calendar_dot_31,
                R.id.calendar_dot_32,
                R.id.calendar_dot_33,
                R.id.calendar_dot_34,
                R.id.calendar_dot_35,
                R.id.calendar_dot_36,
                R.id.calendar_dot_37,
                R.id.calendar_dot_38,
                R.id.calendar_dot_39,
                R.id.calendar_dot_40,
                R.id.calendar_dot_41
        )
        private val REFRESH_ACTIONS = setOf(
            AppWidgetManager.ACTION_APPWIDGET_UPDATE,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED
        )

        fun update(context: Context, manager: AppWidgetManager, id: Int) {
            PreferencesHelper.init(context)
            L.init(context)
            val today = LocalDate.now()
            val offset = PreferencesHelper.getInt(StorageKeys.HIJRI_OFFSET, 0).coerceIn(-3, 3)
            val perspective = PreferencesHelper.getString(StorageKeys.EVENT_PERSPECTIVE, "universal")
            val engine = HijriEngineResolver.current()
            val visibleToday = HijriCalendarHelper.getHijriDate(today, offset, engine)
            val monthNames = L.getArray("hijri_months").ifEmpty { HIJRI_MONTH_NAMES }
            val monthName = monthNames.getOrNull(visibleToday.month - 1).orEmpty()
            val days = HijriCalendarHelper.buildMonthDays(
                visibleToday.year,
                visibleToday.month,
                offset,
                today,
                perspective,
                engine
            )
            val weeks = HijriCalendarHelper.buildPaddedWeeks(days)
            val cells = weeks.flatten().toMutableList().apply { while (size < 42) add(null) }
            val views = RemoteViews(context.packageName, R.layout.widget_hijri_calendar)
            views.setTextViewText(R.id.calendar_month_title, "$monthName ${visibleToday.year}")

            for (index in 0 until 42) {
                val day = cells.getOrNull(index)
                val dayId = DAY_IDS[index]
                val dotId = DOT_IDS[index]
                if (day == null) {
                    views.setTextViewText(dayId, "")
                    views.setViewVisibility(dotId, View.GONE)
                    views.setInt(dayId, "setBackgroundResource", android.R.color.transparent)
                } else {
                    views.setTextViewText(dayId, day.hijri.day.toString())
                    val isToday = day.gregorianDate == today
                    views.setTextColor(dayId, if (isToday) 0xFF172033.toInt() else 0xFFF3F5F8.toInt())
                    views.setInt(dayId, "setBackgroundResource", if (isToday) R.drawable.widget_calendar_today else android.R.color.transparent)
                    views.setViewVisibility(dotId, if (day.events.isNotEmpty()) View.VISIBLE else View.GONE)
                }
            }

            val open = Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_DEEP_LINK, "calendar")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            views.setOnClickPendingIntent(
                R.id.hijri_calendar_widget_root,
                PendingIntent.getActivity(context, id + 83000, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            )
            manager.updateAppWidget(id, views)
        }

        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, HijriCalendarWidgetProvider::class.java))
                .forEach { update(context, manager, it) }
        }
    }
}
