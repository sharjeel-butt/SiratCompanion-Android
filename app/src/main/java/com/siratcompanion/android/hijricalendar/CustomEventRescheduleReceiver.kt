package com.siratcompanion.android.hijricalendar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.siratcompanion.android.core.AppLogger

/** Restores custom-event alarms after reboot, time, time-zone, or locale changes. */
class CustomEventRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AppLogger.info("CustomEventReschedule", "Rescheduling after ${intent.action}")
        CustomEventNotifier.rescheduleAllAsync(context)
    }
}
