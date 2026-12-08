package com.siratcompanion.android.prayer.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.hijricalendar.CustomEventNotifier
import com.siratcompanion.android.prayer.PrayerReminderService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Re-arms the reminder calendar after reboot, package update, timezone change
 * or a manual clock change.
 *
 * HarmonyOS does this implicitly through the system Calendar account; on
 * Android every `AlarmManager` entry is lost on reboot, so the schedule has to
 * be rebuilt explicitly. `TIMEZONE_CHANGED` / `TIME_SET` are included because
 * prayer times are timezone- and date-dependent — the same invalidation that
 * `EntryAbility` handles in-process on HarmonyOS.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in SUPPORTED_ACTIONS) return
        AppLogger.info("BootCompletedReceiver", "Re-arming reminders after ${intent.action}")
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                PrayerReminderService.rescheduleAll(context.applicationContext)
                CustomEventNotifier.rescheduleAllAsync(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED
        )
    }
}
