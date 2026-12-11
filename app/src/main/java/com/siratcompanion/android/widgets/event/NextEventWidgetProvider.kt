package com.siratcompanion.android.widgets.event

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
import com.siratcompanion.android.hijricalendar.DateHelper
import com.siratcompanion.android.hijricalendar.HIJRI_MONTH_NAMES
import com.siratcompanion.android.hijricalendar.IslamicEventService
import com.siratcompanion.android.i18n.L

open class NextEventWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        PreferencesHelper.init(context.applicationContext)
        ids.forEach { update(context.applicationContext, manager, it, false) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action in REFRESH_ACTIONS) {
            refreshAll(context.applicationContext, javaClass)
        }
    }

    companion object {
        private val REFRESH_ACTIONS = setOf(
            AppWidgetManager.ACTION_APPWIDGET_UPDATE,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED
        )

        fun update(context: Context, manager: AppWidgetManager, id: Int, wide: Boolean) {
            PreferencesHelper.init(context)
            L.init(context)
            IslamicEventService.init()

            val language = PreferencesHelper.getString(StorageKeys.LANGUAGE, "en")
            val offset = PreferencesHelper.getInt(StorageKeys.HIJRI_OFFSET, 0).coerceIn(-3, 3)
            val perspective = PreferencesHelper.getString(StorageKeys.EVENT_PERSPECTIVE, "universal")
            val monthNames = L.getArray("hijri_months").ifEmpty { HIJRI_MONTH_NAMES }
            val event = DateHelper.getUpcomingImportantDates(offset, perspective, monthNames).firstOrNull()
            val layout = if (wide) R.layout.widget_next_event_wide else R.layout.widget_next_event_compact
            val views = RemoteViews(context.packageName, layout)

            if (event == null) {
                views.setTextViewText(R.id.next_event_title, context.getString(R.string.widget_next_event_none))
                views.setTextViewText(R.id.next_event_days, "—")
                views.setTextViewText(R.id.next_event_days_label, "")
                if (wide) {
                    views.setViewVisibility(R.id.next_event_hijri_badge, View.GONE)
                    views.setTextViewText(R.id.next_event_description, "")
                }
            } else {
                val name = IslamicEventService.getEventName(event.key, language).ifBlank { event.name }
                views.setTextViewText(R.id.next_event_title, name)
                views.setTextViewText(R.id.next_event_days, event.daysUntil.toString())
                views.setTextViewText(
                    R.id.next_event_days_label,
                    context.resources.getQuantityString(R.plurals.widget_next_event_days, event.daysUntil)
                )
                if (wide) {
                    views.setViewVisibility(R.id.next_event_hijri_badge, View.VISIBLE)
                    views.setTextViewText(R.id.next_event_hijri_badge, event.hijriDate)
                    views.setTextViewText(
                        R.id.next_event_description,
                        IslamicEventService.getEventDesc(event.key, language)
                    )
                }
            }

            val open = Intent(context, MainActivity::class.java).apply {
                action = "com.siratcompanion.android.OPEN_NEXT_EVENT"
                putExtra(MainActivity.EXTRA_DEEP_LINK, "calendar")
                event?.let { putExtra(EXTRA_EVENT_KEY, it.key) }
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pending = PendingIntent.getActivity(
                context,
                id + if (wide) 82000 else 81000,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.next_event_root, pending)
            views.setOnClickPendingIntent(R.id.next_event_details, pending)
            manager.updateAppWidget(id, views)
        }

        fun refreshAll(context: Context) {
            refreshAll(context, NextEventWidgetProvider::class.java)
            refreshAll(context, NextEventWideWidgetProvider::class.java)
        }

        private fun refreshAll(context: Context, provider: Class<*>) {
            PreferencesHelper.init(context)
            val manager = AppWidgetManager.getInstance(context)
            val wide = provider == NextEventWideWidgetProvider::class.java
            manager.getAppWidgetIds(ComponentName(context, provider)).forEach {
                update(context, manager, it, wide)
            }
        }

        const val EXTRA_EVENT_KEY = "com.siratcompanion.android.extra.EVENT_KEY"
    }
}
