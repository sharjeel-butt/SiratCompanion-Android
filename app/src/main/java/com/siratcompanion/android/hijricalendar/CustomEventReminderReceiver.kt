package com.siratcompanion.android.hijricalendar

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.siratcompanion.android.MainActivity
import com.siratcompanion.android.core.AppLogger

class CustomEventReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_EVENT_ID).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Calendar event" }
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Calendar reminders", NotificationManager.IMPORTANCE_DEFAULT))

        val openIntent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_DEEP_LINK, "calendar")
            .putExtra(EXTRA_EVENT_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val contentIntent = PendingIntent.getActivity(context, id.hashCode(), openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val notification = android.app.Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle(title)
            .setContentText("Calendar reminder")
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setCategory(android.app.Notification.CATEGORY_REMINDER)
            .build()
        manager.notify(id.hashCode(), notification)
        AppLogger.info("CustomEventReminder", "Reminder fired for $id: $title")
        CustomEventNotifier.rescheduleAllAsync(context)
    }

    companion object {
        const val EXTRA_EVENT_ID = "custom_event_id"
        const val EXTRA_TITLE = "custom_event_title"
        private const val CHANNEL_ID = "calendar_reminders"
    }
}


