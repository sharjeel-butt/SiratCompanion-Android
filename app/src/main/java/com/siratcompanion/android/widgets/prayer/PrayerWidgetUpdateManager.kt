package com.siratcompanion.android.widgets.prayer

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import com.siratcompanion.android.SiratApplication
import com.siratcompanion.android.widgets.faith.DailyFaithWidgetProvider

/** Refreshes placed prayer widgets after any persisted setting changes. */
object PrayerWidgetUpdateManager {
    fun requestRefresh() {
        val context = runCatching { SiratApplication.instance.applicationContext }.getOrNull() ?: return
        val manager = AppWidgetManager.getInstance(context)
        val component = ComponentName(context, PrayerTimesWidgetProvider::class.java)
        manager.getAppWidgetIds(component).forEach { PrayerTimesWidgetProvider.update(context, manager, it) }
        DailyFaithWidgetProvider.refreshAll(context)
    }
}
