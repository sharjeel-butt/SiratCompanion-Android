package com.siratcompanion.android.hijricalendar

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import com.siratcompanion.android.widgets.calendar.HijriCalendarWidgetProvider
import com.siratcompanion.android.widgets.event.NextEventWidgetProvider
import com.siratcompanion.android.widgets.hijri.HijriDateWidgetProvider
import com.siratcompanion.android.widgets.prayer.PrayerTimesWidgetProvider
import com.siratcompanion.android.widgets.prayer.PrayerTimesWideWidgetProvider

object HijriObservationRefresh {
    fun refresh(context: Context) {
        val appContext = context.applicationContext
        CustomEventNotifier.rescheduleAllAsync(appContext)
        val manager = AppWidgetManager.getInstance(appContext)
        manager.getAppWidgetIds(ComponentName(appContext, PrayerTimesWidgetProvider::class.java))
            .forEach { PrayerTimesWidgetProvider.update(appContext, manager, it) }
        manager.getAppWidgetIds(ComponentName(appContext, PrayerTimesWideWidgetProvider::class.java))
            .forEach { PrayerTimesWidgetProvider.update(appContext, manager, it) }
        manager.getAppWidgetIds(ComponentName(appContext, HijriDateWidgetProvider::class.java))
            .forEach { HijriDateWidgetProvider.update(appContext, manager, it) }
        NextEventWidgetProvider.refreshAll(appContext)
        HijriCalendarWidgetProvider.refreshAll(appContext)
    }
}
