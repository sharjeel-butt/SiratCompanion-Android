package com.siratcompanion.android.hijricalendar

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.settings.SettingsHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Schedules the next alarm for every enabled custom calendar event. */
object CustomEventNotifier {
    private const val TAG = "CustomEventNotifier"
    private const val REMINDER_HOUR = 9
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun rescheduleAllAsync(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            val events = CustomEventStorage.load()
            val enabledIds = events.filter { it.notificationEnabled }.mapTo(mutableSetOf()) { it.id }
            events.filterNot { it.notificationEnabled }.forEach { cancel(appContext, it.id) }
            val offset = SettingsHelper.getHijriOffset()
            var scheduled = 0
            events.filter { it.notificationEnabled }.forEach { event ->
                cancel(appContext, event.id)
                resolveNextOccurrence(event, offset)?.let { date ->
                    val trigger = date.atTime(REMINDER_HOUR, 0)
                        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    scheduleAt(appContext, event, trigger)
                    scheduled++
                }
            }
            removeOrphanedIds(appContext, enabledIds)
            AppLogger.info(TAG, "Scheduled $scheduled custom-event reminder(s)")
        }
    }

    fun cancel(context: Context, eventId: String) {
        context.getSystemService(AlarmManager::class.java)
            .cancel(pendingIntent(context, eventId))
        rememberScheduledId(context, eventId, false)
    }

    fun scheduleAt(context: Context, event: CustomEvent, triggerAtMillis: Long) {
        if (!event.notificationEnabled || triggerAtMillis <= System.currentTimeMillis()) return
        val alarm = context.getSystemService(AlarmManager::class.java)
        val operation = pendingIntent(context, event.id, event.title)
        if (alarm.canScheduleExactAlarms()) {
            alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
        } else {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
        }
        rememberScheduledId(context, event.id, true)
    }

    private fun resolveNextOccurrence(event: CustomEvent, offsetDays: Int): LocalDate? {
        val today = LocalDate.now()
        val engine = HijriEngineResolver.current()
        for (i in 0 until 732) {
            val date = today.plusDays(i.toLong())
            val visibleHijri = engine.toHijri(date.plusDays(offsetDays.toLong())) ?: continue
            val recurrence = event.recurrence ?: if (event.hijriYear == -1) RecurrenceType.YEARLY else RecurrenceType.NONE
            val matches = when (recurrence) {
                RecurrenceType.NONE -> visibleHijri.year == event.hijriYear && visibleHijri.month == event.hijriMonth && visibleHijri.day == event.hijriDay
                RecurrenceType.YEARLY -> visibleHijri.month == event.hijriMonth && visibleHijri.day == event.hijriDay
                RecurrenceType.MONTHLY -> visibleHijri.day == event.hijriDay
                RecurrenceType.WEEKLY -> event.gregorianDayOfWeek == date.dayOfWeek.value % 7
            }
            if (matches) {
                val trigger = date.atTime(REMINDER_HOUR, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                if (trigger > System.currentTimeMillis()) return date
            }
        }
        return null
    }

    private fun pendingIntent(context: Context, id: String, title: String = ""): PendingIntent {
        val intent = Intent(context, CustomEventReminderReceiver::class.java)
            .putExtra(CustomEventReminderReceiver.EXTRA_EVENT_ID, id)
            .putExtra(CustomEventReminderReceiver.EXTRA_TITLE, title)
        return PendingIntent.getBroadcast(context, id.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun rememberScheduledId(context: Context, id: String, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ids = prefs.getStringSet(KEY_IDS, emptySet()).orEmpty().toMutableSet()
        if (enabled) ids += id else ids -= id
        prefs.edit().putStringSet(KEY_IDS, ids).apply()
    }

    private fun removeOrphanedIds(context: Context, enabledIds: Set<String>) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val known = prefs.getStringSet(KEY_IDS, emptySet()).orEmpty().toSet()
        (known - enabledIds).forEach { cancel(context, it) }
    }

    private const val PREFS = "custom_event_alarm_state"
    private const val KEY_IDS = "scheduled_ids"
}


