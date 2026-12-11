package com.siratcompanion.android.widgets.prayer

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import com.siratcompanion.android.data.prefs.PreferencesHelper

class PrayerTimesWideWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        PreferencesHelper.init(context)
        ids.forEach { PrayerTimesWidgetProvider.update(context, manager, it) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        options: Bundle
    ) {
        PreferencesHelper.init(context)
        PrayerTimesWidgetProvider.update(context, manager, id)
    }
}


