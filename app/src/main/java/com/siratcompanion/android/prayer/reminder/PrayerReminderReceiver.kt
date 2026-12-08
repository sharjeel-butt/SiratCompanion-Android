package com.siratcompanion.android.prayer.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.siratcompanion.android.core.AppLogger

/**
 * Delivers a scheduled prayer reminder.
 *
 * Replaces the HarmonyOS Calendar-Kit backend: instead of writing events into a
 * dedicated "Sirat Companion" system calendar, Android posts a notification
 * from an exact alarm. The user-facing contract is the same (a reminder at the
 * prayer time minus the configured lead), but the implementation no longer
 * needs calendar permissions, which removes a whole permission tier and two
 * failure modes from the original.
 */
class PrayerReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val prayer = intent.getStringExtra(EXTRA_PRAYER)
            ?.takeIf { it in KNOWN_PRAYERS }
            ?: return
        val dateKey = intent.getStringExtra(EXTRA_DATE_KEY)
            ?.takeIf(DATE_KEY_REGEX::matches)
            ?: return
        val type = intent.getStringExtra(EXTRA_TYPE).orEmpty().ifBlank { "exact" }
        val minutesBefore = intent.getIntExtra(EXTRA_MINUTES_BEFORE, 0).coerceAtLeast(0)
        AppLogger.info("PrayerReminderReceiver", "Firing $type reminder for $prayer ($dateKey)")
        ReminderScheduler.postNotification(context.applicationContext, prayer, dateKey, type, minutesBefore)
    }

    companion object {
        const val EXTRA_PRAYER = "extra_prayer"
        const val EXTRA_DATE_KEY = "extra_date_key"
        const val EXTRA_TYPE = "extra_type"
        const val EXTRA_MINUTES_BEFORE = "extra_minutes_before"
        private val KNOWN_PRAYERS = setOf("fajr", "dhuhr", "asr", "maghrib", "isha")
        private val DATE_KEY_REGEX = Regex("\\d{4}-\\d{2}-\\d{2}")
    }
}
