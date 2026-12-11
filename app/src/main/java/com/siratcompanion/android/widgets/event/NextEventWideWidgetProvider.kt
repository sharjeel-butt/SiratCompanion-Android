package com.siratcompanion.android.widgets.event

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import com.siratcompanion.android.data.prefs.PreferencesHelper

class NextEventWideWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        PreferencesHelper.init(context.applicationContext)
        ids.forEach { NextEventWidgetProvider.update(context.applicationContext, manager, it, true) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != null) {
            val manager = AppWidgetManager.getInstance(context.applicationContext)
            val ids = manager.getAppWidgetIds(android.content.ComponentName(context, javaClass))
            ids.forEach { NextEventWidgetProvider.update(context.applicationContext, manager, it, true) }
        }
    }
}
