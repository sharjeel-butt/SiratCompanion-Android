package com.siratcompanion.android.prayer

import android.content.Context
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.prayer.reminder.ReminderScheduler
import com.siratcompanion.android.settings.SettingsHelper
import com.siratcompanion.android.ui.screens.prayer.PrayerDay
import com.siratcompanion.android.ui.screens.prayer.buildPrayerDay
import com.siratcompanion.android.ui.screens.prayer.timeToMinutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Date

/**
 * Facade over the prayer-reminder schedule, ported from
 * `prayer/NotificationHelper.ets`.
 *
 * The HarmonyOS implementation dispatches to one of two compile-time backends
 * (Calendar Kit, or `reminderAgentManager`, which never shipped because the
 * AppGallery capability was not approved). On Android there is a single backend —
 * exact alarms — so the class exists to keep the *semantics*: reschedule
 * everything after any change, and never remind for a prayer already marked
 * prayed.
 *
 * ## Why two days are scheduled
 *
 * Alarms fire at an absolute instant, and the app cannot assume it will run
 * between today's Isha and tomorrow's Fajr. Scheduling today *and* tomorrow means
 * a user who opens the app once a day still gets every reminder; the boot and
 * time-change receivers add a third safety net.
 */
object PrayerReminderService {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Fire-and-forget reschedule; safe to call from any callback. */
    fun rescheduleAllAsync(context: Context) {
        val appContext = context.applicationContext
        scope.launch { rescheduleAll(appContext) }
    }

    /**
     * Cancel the existing window and re-arm it from current settings.
     *
     * Idempotent: cancelling first means a setting change (lead time, enabled
     * prayer, method, location) can never leave a stale alarm behind.
     */
    suspend fun rescheduleAll(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            val settings = SettingsHelper.getNotificationSettings()

            // Always clear both days first, whether or not reminders remain on.
            val days = (0..1).mapNotNull { offset ->
                runCatching { buildPrayerDay(offset) }.getOrNull()
            }
            days.forEach { day ->
                ReminderScheduler.cancelAll(context, PrayerManager.getDateKeyForDate(day.date))
            }

            if (!settings.masterEnabled) {
                AppLogger.info("PrayerReminderService", "Reminders disabled; schedule cleared")
                return@runCatching
            }

            val nowMillis = System.currentTimeMillis()
            var scheduled = 0
            days.forEach { day ->
                scheduled += scheduleDay(context, day, settings, nowMillis)
            }
            AppLogger.info(
                "PrayerReminderService",
                "Armed $scheduled reminder(s), lead ${settings.beforeMinutes} min"
            )
        }.onFailure {
            AppLogger.warn("PrayerReminderService", "rescheduleAll failed: ${it.message}")
        }
    }

    private fun scheduleDay(
        context: Context,
        day: PrayerDay,
        settings: com.siratcompanion.android.settings.NotificationsSettings,
        nowMillis: Long
    ): Int {
        val dateKey = PrayerManager.getDateKeyForDate(day.date)
        val state = PrayerManager.getCheckState(dateKey)
        val dayStart = startOfDayMillis(day.date)
        var count = 0

        day.prayers.forEach { prayer ->
            if (!settings.enabledFor(prayer.id)) return@forEach
            // Parity with HarmonyOS: a prayer already marked prayed is skipped.
            if (state.isPrayed(prayer.id)) return@forEach

            val minutes = timeToMinutes(prayer.time) ?: return@forEach
            val exactAt = dayStart + minutes * 60_000L
            if (exactAt > nowMillis) {
                ReminderScheduler.scheduleExact(context, exactAt, prayer.id, dateKey)
                count++
            }
            if (settings.beforeMinutes > 0) {
                val advanceAt = exactAt - settings.beforeMinutes * 60_000L
                if (advanceAt > nowMillis) {
                    ReminderScheduler.scheduleAdvance(context, advanceAt, prayer.id, dateKey, settings.beforeMinutes)
                    count++
                }
            }
        }
        return count
    }

    /** Called when a prayer is marked prayed: its pending reminder is dropped. */
    fun cancelForPrayer(context: Context, prayer: String, dateKey: String) {
        ReminderScheduler.cancel(context, prayer, dateKey)
    }

    /** Cancel everything in the two-day window (used when reminders are turned off). */
    fun cancelAll(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            (0..1).forEach { offset ->
                runCatching { buildPrayerDay(offset) }.getOrNull()?.let { day ->
                    ReminderScheduler.cancelAll(appContext, PrayerManager.getDateKeyForDate(day.date))
                }
            }
        }
    }

    private fun startOfDayMillis(date: Date): Long = Calendar.getInstance().apply {
        time = date
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

/** Map a prayer id onto the per-prayer notification toggle. */
private fun com.siratcompanion.android.settings.NotificationsSettings.enabledFor(id: String): Boolean =
    when (id) {
        "fajr" -> fajrEnabled
        "dhuhr" -> dhuhrEnabled
        "asr" -> asrEnabled
        "maghrib" -> maghribEnabled
        "isha" -> ishaEnabled
        else -> false // Sunrise/sunset and the extra timings have no reminder.
    }

/** Map a prayer id onto the persisted check-mark for a day. */
private fun PrayerCheckState.isPrayed(id: String): Boolean =
    when (id) {
        "fajr" -> fajr
        "dhuhr" -> dhuhr
        "asr" -> asr
        "maghrib" -> maghrib
        "isha" -> isha
        else -> false
    }
