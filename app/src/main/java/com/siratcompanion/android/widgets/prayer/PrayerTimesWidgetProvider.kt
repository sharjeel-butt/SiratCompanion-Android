package com.siratcompanion.android.widgets.prayer

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.RemoteViews
import com.siratcompanion.android.MainActivity
import com.siratcompanion.android.R
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.hijricalendar.HIJRI_MONTH_NAMES
import com.siratcompanion.android.hijricalendar.HijriCalendarHelper
import com.siratcompanion.android.i18n.L
import java.time.LocalDate
import com.siratcompanion.android.prayer.AsrShadowRule
import com.siratcompanion.android.prayer.CalculationMethod
import com.siratcompanion.android.prayer.PrayerTimeCalculator
import com.siratcompanion.android.prayer.PrayerManager
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Android port of the HarmonyOS prayer_widget form. */
class PrayerTimesWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        PreferencesHelper.init(context)
        ids.forEach { update(context, manager, it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        PreferencesHelper.init(context)
        update(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action in REFRESH_ACTIONS) {
            PreferencesHelper.init(context)
            val manager = AppWidgetManager.getInstance(context)
            val component = android.content.ComponentName(context, PrayerTimesWidgetProvider::class.java)
            manager.getAppWidgetIds(component).forEach { update(context, manager, it) }
        }
    }

    companion object {
        private val REFRESH_ACTIONS = setOf(Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_LOCALE_CHANGED)
        private const val PREFS = "sirat_settings"

        fun update(context: Context, manager: AppWidgetManager, id: Int) {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val manual = p.getString("location_mode", "GPS") == "Manual"
            val lat = if (manual) p.getFloat("manual_lat", 33.6844f) else p.getFloat("gps_lat", 33.6844f)
            val lng = if (manual) p.getFloat("manual_lng", 73.0479f) else p.getFloat("gps_lng", 73.0479f)
            val city = (if (manual) p.getString("manual_city", "") else p.getString("gps_city", ""))
                .orEmpty().ifBlank { context.getString(R.string.widget_default_location) }
            val method = CalculationMethod.fromValue(p.getString("calc_method", CalculationMethod.KARACHI.value))
            val asr = AsrShadowRule.fromValue(Math.round(p.getFloat("asr_rule", 1f)))
            val now = Date()
            val zoneOffset = TimeZone.getDefault().getOffset(now.time) / 3_600_000.0
            val times = PrayerTimeCalculator.calculate(now, lat.toDouble(), lng.toDouble(), zoneOffset, method, asr)
            val rows = listOf(
                context.getString(R.string.widget_fajr) to times.fajr,
                context.getString(R.string.widget_dhuhr) to times.dhuhr,
                context.getString(R.string.widget_asr) to times.asr,
                context.getString(R.string.widget_maghrib) to times.maghrib,
                context.getString(R.string.widget_isha) to times.isha
            )
            val current = currentIndex(rows.map { it.second })
            val options = manager.getAppWidgetOptions(id)
            val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 180)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180)
            val compact = minWidth < 210 && minHeight < 210
            val layout = if (compact) R.layout.widget_prayer_times_compact else R.layout.widget_prayer_times
            val views = RemoteViews(context.packageName, layout)
            val hijriOffset = p.getInt(StorageKeys.HIJRI_OFFSET, 0).coerceIn(-3, 3)
            val hijri = HijriCalendarHelper.getHijriDate(LocalDate.now(), hijriOffset)
            val monthNames = L.getArray("hijri_months").ifEmpty { HIJRI_MONTH_NAMES }
            val monthName = monthNames.getOrNull(hijri.month - 1).orEmpty()
            val hijriText = "${hijri.day} $monthName ${hijri.year} AH"
            views.setTextViewText(R.id.widget_location, city.uppercase(Locale.getDefault()))
            views.setTextViewText(R.id.widget_hijri_date, hijriText)
            if (!compact) {
                views.setTextViewText(R.id.widget_date, java.text.SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(now))
                PrayerManager.primeStateMap()
                val state = PrayerManager.getCheckState(PrayerManager.getDateKeyForDate(now))
                val completed = listOf(state.fajr, state.dhuhr, state.asr, state.maghrib, state.isha).count { it }
                views.setProgressBar(R.id.widget_day_progress, 5, completed, false)
            }
            val nameIds = intArrayOf(R.id.prayer_name_1,R.id.prayer_name_2,R.id.prayer_name_3,R.id.prayer_name_4,R.id.prayer_name_5)
            val timeIds = intArrayOf(R.id.prayer_time_1,R.id.prayer_time_2,R.id.prayer_time_3,R.id.prayer_time_4,R.id.prayer_time_5)
            val rowIds = intArrayOf(R.id.prayer_row_1,R.id.prayer_row_2,R.id.prayer_row_3,R.id.prayer_row_4,R.id.prayer_row_5)
            if (compact) {
                val next = nextPrayerIndex(rows.map { it.second })
                val nextMinutes = toMinutes(rows[next].second)
                val nowCalendar = Calendar.getInstance()
                val nowMinutes = nowCalendar.get(Calendar.HOUR_OF_DAY) * 60 + nowCalendar.get(Calendar.MINUTE)
                val remainingMinutes = if (nextMinutes >= nowMinutes) nextMinutes - nowMinutes else (24 * 60 - nowMinutes) + nextMinutes
                views.setTextViewText(R.id.compact_prayer_name, rows[next].first)
                val timeFormat = PreferencesHelper.getString(StorageKeys.TIME_FORMAT, "System")
                views.setTextViewText(R.id.compact_prayer_time, adaptTime(context, rows[next].second, timeFormat))
                views.setTextViewText(R.id.compact_remaining, formatRemaining(context, remainingMinutes))
            } else {
                rows.forEachIndexed { index, pair ->
                    views.setTextViewText(nameIds[index], pair.first)
                    views.setTextViewText(timeIds[index], adaptTime(context, pair.second, PreferencesHelper.getString(StorageKeys.TIME_FORMAT, "System")))
                    views.setInt(rowIds[index], "setBackgroundResource", if (index == current) R.drawable.widget_prayer_row_active else R.drawable.widget_prayer_row)
                }
            }
            val open = Intent(context, MainActivity::class.java).apply {
                action = "com.siratcompanion.android.OPEN_PRAYER"
                putExtra(MainActivity.EXTRA_DEEP_LINK, "prayers")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context,id,open,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            manager.updateAppWidget(id, views)
        }

        private fun nextPrayerIndex(times: List<String>): Int {
            val c = Calendar.getInstance()
            val now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
            return times.indexOfFirst { toMinutes(it) > now }.takeIf { it >= 0 } ?: 0
        }

        private fun currentIndex(times: List<String>): Int {
            val c = Calendar.getInstance(); val now = c.get(Calendar.HOUR_OF_DAY)*60+c.get(Calendar.MINUTE)
            var current = 0
            times.forEachIndexed { i, t -> if (toMinutes(t) <= now) current = i }
            return current
        }
        private fun toMinutes(value: String): Int {
            val m=Regex("(\\d+):(\\d+)\\s*([AP]M)?",RegexOption.IGNORE_CASE).find(value)?:return Int.MAX_VALUE
            var h=m.groupValues[1].toInt(); val min=m.groupValues[2].toInt(); val ap=m.groupValues[3].uppercase()
            if(ap=="PM"&&h!=12)h+=12;if(ap=="AM"&&h==12)h=0;return h*60+min
        }
        private fun adaptTime(context: Context, value: String, format: String?): String {
            val use24 = when (format?.lowercase(Locale.ROOT)) {
                "24h", "24", "24-hour" -> true
                "12h", "12", "12-hour" -> false
                else -> DateFormat.is24HourFormat(context)
            }
            val mins = toMinutes(value)
            if (mins == Int.MAX_VALUE) return value
            val hour24 = mins / 60
            val minute = mins % 60
            return if (use24) {
                "%02d:%02d".format(Locale.ROOT, hour24, minute)
            } else {
                val hour12 = when (val h = hour24 % 12) { 0 -> 12; else -> h }
                "%d:%02d".format(Locale.ROOT, hour12, minute)
            }
        }

        private fun formatRemaining(context: Context, totalMinutes: Int): String {
            val hours = totalMinutes / 60
            val minutes = totalMinutes % 60
            val duration = buildList {
                if (hours > 0) add("$hours h")
                if (minutes > 0) add("$minutes m")
            }.joinToString(" ").ifEmpty { "0 m" }
            val localizedSample = context.getString(R.string.widget_remaining_minutes, totalMinutes)
            // The existing resource is shaped like "Remaining %1$d m". Remove the
            // complete numeric placeholder plus its old minute unit, not only the number.
            val prefix = localizedSample
                .replace(Regex("\\s*${Regex.escape(totalMinutes.toString())}\\s*\\p{L}+\\s*$"), "")
                .trim()
            return if (prefix.isEmpty()) duration else "$prefix $duration"
        }
    }
}
