package com.siratcompanion.android.prayer.reminder

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.siratcompanion.android.MainActivity
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppLogger

/**
 * Alarm + notification plumbing for prayer reminders.
 *
 * On HarmonyOS the active backend writes prayer events into a dedicated system
 * calendar account and lets the Calendar app fire the alerts. Android has no
 * permission-free equivalent that behaves the same way, so the port uses
 * `AlarmManager.setExactAndAllowWhileIdle` plus a notification channel:
 *
 *  - one `PendingIntent` per (prayer, date) so cancelling is surgical;
 *  - inexact fallback when `SCHEDULE_EXACT_ALARM` has not been granted;
 *  - a "prayed" prayer is never scheduled (parity with the HarmonyOS
 *    skip-if-prayed behaviour).
 */
object ReminderScheduler {

    const val CHANNEL_PRAYER = "prayer_reminders"
    private const val REQUEST_CODE_BASE = 1000
    private const val TYPE_EXACT = "exact"
    private const val TYPE_ADVANCE = "advance"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_PRAYER) != null) return
        val channel = NotificationChannel(
            CHANNEL_PRAYER,
            context.getString(R.string.notification_channel_prayer),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_prayer_desc)
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    /**
     * Arm one reminder.
     *
     * @param triggerAtMillis absolute wall-clock trigger time.
     * @param prayer stable identifier, e.g. `fajr`.
     * @param dateKey `yyyy-MM-dd` of the prayer day, used for dedupe and messaging.
     */
    fun scheduleExact(context: Context, triggerAtMillis: Long, prayer: String, dateKey: String) =
        schedule(context, triggerAtMillis, prayer, dateKey, TYPE_EXACT, 0)

    fun scheduleAdvance(context: Context, triggerAtMillis: Long, prayer: String, dateKey: String, minutesBefore: Int) =
        schedule(context, triggerAtMillis, prayer, dateKey, TYPE_ADVANCE, minutesBefore)

    private fun schedule(context: Context, triggerAtMillis: Long, prayer: String, dateKey: String, type: String, minutesBefore: Int) {
        if (triggerAtMillis <= System.currentTimeMillis() + 1_000) return
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val operation = pendingIntent(context, prayer, dateKey, type, minutesBefore)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
            AppLogger.warn("ReminderScheduler", "Exact alarm not permitted; used inexact fallback for $prayer/$type")
        } else {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
        }
    }

    fun cancel(context: Context, prayer: String, dateKey: String) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        alarmManager.cancel(pendingIntent(context, prayer, dateKey, TYPE_EXACT, 0))
        alarmManager.cancel(pendingIntent(context, prayer, dateKey, TYPE_ADVANCE, 0))
    }

    fun cancelAll(context: Context, dateKey: String) {
        listOf("fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha").forEach { cancel(context, it, dateKey) }
    }

    private fun pendingIntent(context: Context, prayer: String, dateKey: String, type: String, minutesBefore: Int): PendingIntent {
        val intent = Intent(context, PrayerReminderReceiver::class.java).apply {
            putExtra(PrayerReminderReceiver.EXTRA_PRAYER, prayer)
            putExtra(PrayerReminderReceiver.EXTRA_DATE_KEY, dateKey)
            putExtra(PrayerReminderReceiver.EXTRA_TYPE, type)
            putExtra(PrayerReminderReceiver.EXTRA_MINUTES_BEFORE, minutesBefore)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(prayer, dateKey, type),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun requestCode(prayer: String, dateKey: String, type: String = TYPE_EXACT): Int =
        REQUEST_CODE_BASE + (prayer.hashCode() * 31 + dateKey.hashCode() * 17 + type.hashCode()) and 0xFFFF

    @SuppressLint("StringFormatInvalid")
    fun postNotification(context: Context, prayer: String, dateKey: String, type: String = TYPE_EXACT, minutesBefore: Int = 0) {
        ensureChannel(context)
        val contentIntent = PendingIntent.getActivity(
            context,
            requestCode(prayer, dateKey, type),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_DEEP_LINK, "prayers")
                putExtra(MainActivity.EXTRA_PRAYER_TARGET, prayer)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prayerName = prayer.replaceFirstChar { it.uppercase() }
        val title = if (type == TYPE_ADVANCE) context.getString(R.string.notif_before_title) else prayerName
        val hadithResId = when (prayer) {
            "fajr" -> R.string.hadith_fajr
            "dhuhr" -> R.string.hadith_dhuhr
            "asr" -> R.string.hadith_asr
            "maghrib" -> R.string.hadith_maghrib
            "isha" -> R.string.hadith_isha
            else -> 0
        }
        val body = if (type == TYPE_ADVANCE) {
            "$prayerName ${context.getString(R.string.notif_before_content)} $minutesBefore ${context.getString(R.string.notif_minutes_suffix)}"
        } else if (hadithResId != 0) {
            context.getString(hadithResId)
        } else {
            context.getString(R.string.notification_prayer_body)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_PRAYER)
            .setSmallIcon(R.drawable.ic_notification_prayer)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) {
                AppLogger.warn("ReminderScheduler", "POST_NOTIFICATIONS not granted; dropping $prayer reminder")
                return
            }
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(requestCode(prayer, dateKey, type), notification)
        }.onFailure { AppLogger.warn("ReminderScheduler", "notify failed: ${it.message}") }
    }
}
