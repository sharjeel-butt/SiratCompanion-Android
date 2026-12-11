package com.siratcompanion.android.widgets.hijri

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Compact Android port of HarmonyOS HijriDateWidget.ets (2x2 form). */
class HijriDateWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        PreferencesHelper.init(context.applicationContext)
        ids.forEach { update(context.applicationContext, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action in REFRESH_ACTIONS) {
            val appContext = context.applicationContext
            PreferencesHelper.init(appContext)
            val manager = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, HijriDateWidgetProvider::class.java)
            manager.getAppWidgetIds(component).forEach { update(appContext, manager, it) }
        }
    }

    companion object {
        private val REFRESH_ACTIONS = setOf(
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED
        )

        fun update(context: Context, manager: AppWidgetManager, id: Int) {
            val appContext = context.applicationContext
            PreferencesHelper.init(appContext)

            val today = LocalDate.now()
            val offset = PreferencesHelper.getInt(StorageKeys.HIJRI_OFFSET, 0).coerceIn(-3, 3)
            val engine = HijriEngineResolver.current()
            val hijri = HijriCalendarHelper.getHijriDate(today, offset, engine)

            val appLanguage = PreferencesHelper.getString(StorageKeys.LANGUAGE, "en")
            val locale = widgetLocale(appLanguage)
            val monthNames = L.getArray("hijri_months").ifEmpty { HIJRI_MONTH_NAMES }
            val monthName = monthNames.getOrNull(hijri.month - 1).orEmpty()
            val weekday = today.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
            val gregorian = today.format(DateTimeFormatter.ofPattern("MMM d", locale))

            val views = RemoteViews(appContext.packageName, R.layout.widget_hijri_date)
            views.setTextViewText(R.id.hijri_widget_weekday, weekday)
            views.setTextViewText(R.id.hijri_widget_month, monthName)
            views.setTextViewText(R.id.hijri_widget_day, hijri.day.toString())
            views.setTextViewText(R.id.hijri_widget_gregorian, gregorian)

            val open = Intent(appContext, MainActivity::class.java).apply {
                action = "com.siratcompanion.android.OPEN_CALENDAR"
                putExtra(MainActivity.EXTRA_DEEP_LINK, "calendar")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pending = PendingIntent.getActivity(
                appContext,
                id,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.hijri_widget_root, pending)
            manager.updateAppWidget(id, views)
        }

        private fun widgetLocale(language: String): Locale = when (language) {
            "ar" -> Locale.forLanguageTag("ar")
            "bn" -> Locale.forLanguageTag("bn")
            "id" -> Locale.forLanguageTag("id")
            "tr" -> Locale.forLanguageTag("tr")
            "ur" -> Locale.forLanguageTag("ur")
            "zh" -> Locale.forLanguageTag("zh-CN")
            else -> Locale.forLanguageTag("en-US")
        }
    }
}
