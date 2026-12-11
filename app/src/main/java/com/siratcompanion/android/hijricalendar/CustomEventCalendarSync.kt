package com.siratcompanion.android.hijricalendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.siratcompanion.android.core.AppLogger
import java.time.LocalDate
import java.time.ZoneId

/** Mirrors opted-in custom Hijri events into the user's writable system calendar. */
object CustomEventCalendarSync {
    private const val TAG = "CustomEventCalendarSync"
    private const val PREFS = "custom_event_system_calendar"
    private const val TITLE_PREFIX = "Sirat Companion · "
    private const val TAG_STANDARD = "Sirat Companion Custom Event"
    private const val TAG_YEARLY = "Sirat Companion Yearly Reminder"

    fun sync(context: Context, event: CustomEvent, offsetDays: Int) {
        if (!event.notificationEnabled) { remove(context, event.id); return }
        if (!hasPermission(context)) return
        val date = resolveOccurrence(event, offsetDays) ?: return
        val calendarId = firstWritableCalendarId(context) ?: run {
            AppLogger.warn(TAG, "No writable device calendar is available")
            return
        }
        val start = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val yearly = (event.recurrence ?: RecurrenceType.NONE) == RecurrenceType.YEARLY
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, TITLE_PREFIX + event.title)
            put(CalendarContract.Events.DESCRIPTION, if (yearly) TAG_YEARLY else TAG_STANDARD)
            put(CalendarContract.Events.DTSTART, start)
            put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
            put(CalendarContract.Events.ALL_DAY, 1)
            put(CalendarContract.Events.HAS_ALARM, 1)
            if (yearly) {
                put(CalendarContract.Events.DURATION, "P1D")
                put(CalendarContract.Events.RRULE, "FREQ=YEARLY")
                putNull(CalendarContract.Events.DTEND)
            } else {
                put(CalendarContract.Events.DTEND, start + 86_400_000L)
                putNull(CalendarContract.Events.DURATION)
                putNull(CalendarContract.Events.RRULE)
            }
        }
        val resolver = context.contentResolver
        val existingId = storedCalendarId(context, event.id)
        val eventId = if (existingId != null) {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existingId)
            if (resolver.update(uri, values, null, null) > 0) existingId else insert(resolver, values)
        } else insert(resolver, values)
        if (eventId != null) {
            resolver.delete(CalendarContract.Reminders.CONTENT_URI, "${CalendarContract.Reminders.EVENT_ID}=?", arrayOf(eventId.toString()))
            resolver.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply {
                put(CalendarContract.Reminders.EVENT_ID, eventId)
                put(CalendarContract.Reminders.MINUTES, 0)
                put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
            })
            storeCalendarId(context, event.id, eventId)
            AppLogger.info(TAG, "System calendar event synchronized for ${event.id}")
        }
    }

    fun remove(context: Context, customEventId: String) {
        if (!hasPermission(context)) return
        storedCalendarId(context, customEventId)?.let { id ->
            context.contentResolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), null, null)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(customEventId).apply()
    }

    private fun insert(resolver: android.content.ContentResolver, values: ContentValues): Long? =
        resolver.insert(CalendarContract.Events.CONTENT_URI, values)?.lastPathSegment?.toLongOrNull()

    private fun firstWritableCalendarId(context: Context): Long? {
        val projection = arrayOf(CalendarContract.Calendars._ID)
        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL}>=? AND ${CalendarContract.Calendars.VISIBLE}=1"
        val args = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        return context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, selection, args, null)
            ?.use { if (it.moveToFirst()) it.getLong(0) else null }
    }

    private fun resolveOccurrence(event: CustomEvent, offsetDays: Int): LocalDate? {
        val today = LocalDate.now()
        val yearly = (event.recurrence ?: RecurrenceType.NONE) == RecurrenceType.YEARLY
        val targetYear = if (yearly || event.hijriYear < 1) HijriCalendarHelper.getHijriDate(today, offsetDays).year else event.hijriYear
        var date = HijriCalendarHelper.findGregorianForHijri(targetYear, event.hijriMonth, event.hijriDay, offsetDays, today)
        if (yearly && date != null && date.isBefore(today)) {
            date = HijriCalendarHelper.findGregorianForHijri(targetYear + 1, event.hijriMonth, event.hijriDay, offsetDays, today)
        }
        return date
    }

    private fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun storedCalendarId(context: Context, customEventId: String): Long? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(customEventId, -1L).takeIf { it >= 0L }

    private fun storeCalendarId(context: Context, customEventId: String, calendarId: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(customEventId, calendarId).apply()
    }
}
