package com.siratcompanion.android.notifications

import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.progress.ProgressHelper
import com.siratcompanion.android.ramadan.RamadanHelper
import org.json.JSONArray
import java.time.LocalDate

object NotificationService {
    private const val DISMISSED_ACHIEVEMENTS = "dismissed_achievements"

    fun getSummary(): NotificationSummary {
        val items = getNotifications()
        return NotificationSummary(items = items, unreadCount = items.size)
    }

    fun getNotifications(): List<AppNotification> {
        val items = mutableListOf<AppNotification>()
        buildRamadanNotifications(items)

        val dateKey = ProgressHelper.getDateKey(LocalDate.now())
        val state = ProgressHelper.readState(dateKey)
        val allComplete = state.fajr && state.dhuhr && state.asr && state.maghrib && state.isha
        val progress = ProgressHelper.getPrayerProgress()

        for (streak in listOf(3, 7, 14, 30, 100, 1000, 10000)) {
            if (progress.currentStreak == streak) items += createStreakNotification(streak)
        }

        if (allComplete) {
            items += createCompleteDayNotification(dateKey)
        } else {
            if (!state.fajr) items += createPrayerNotification("fajr", dateKey)
            if (!state.dhuhr) items += createPrayerNotification("dhuhr", dateKey)
            if (!state.asr) items += createPrayerNotification("asr", dateKey)
            if (!state.maghrib) items += createPrayerNotification("maghrib", dateKey)
            if (!state.isha) items += createPrayerNotification("isha", dateKey)
        }

        val dismissed = getDismissedIds()
        return items.filterNot { it.id in dismissed }
    }

    fun getUnreadCount(): Int = getNotifications().size

    fun canDismiss(notification: AppNotification): Boolean =
        notification.category != NotificationCategory.PRAYER &&
            notification.category != NotificationCategory.RAMADAN

    fun dismissAchievement(id: String) {
        val dismissed = getDismissedIds().toMutableSet()
        if (dismissed.add(id)) {
            PreferencesHelper.setString(DISMISSED_ACHIEVEMENTS, JSONArray(dismissed.toList()).toString())
        }
    }

    private fun getDismissedIds(): Set<String> {
        val raw = PreferencesHelper.getString(DISMISSED_ACHIEVEMENTS, "[]")
        return runCatching {
            val array = JSONArray(raw)
            buildSet {
                for (index in 0 until array.length()) {
                    array.optString(index).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.getOrDefault(emptySet())
    }

    private fun createPrayerNotification(prayerId: String, dateKey: String) = AppNotification(
        id = "prayer_pending_${prayerId}_$dateKey",
        titleKey = "notif_prayer_due_title",
        messageKey = "notif_${prayerId}_due",
        category = NotificationCategory.PRAYER,
        priority = NotificationPriority.HIGH,
        payload = prayerId,
        createdAt = System.currentTimeMillis(),
        isRead = false
    )

    private fun createCompleteDayNotification(dateKey: String) = AppNotification(
        id = "complete_day_$dateKey",
        titleKey = "all_prayers_completed",
        messageKey = "all_prayers_completed_subtitle",
        category = NotificationCategory.ACHIEVEMENT,
        priority = NotificationPriority.HIGH,
        payload = dateKey,
        createdAt = System.currentTimeMillis(),
        isRead = false
    )

    private fun createStreakNotification(streak: Int) = AppNotification(
        id = "streak_$streak",
        titleKey = "notif_streak_title",
        messageKey = "notif_streak_$streak",
        category = NotificationCategory.ACHIEVEMENT,
        priority = NotificationPriority.HIGH,
        payload = streak.toString(),
        createdAt = System.currentTimeMillis(),
        isRead = false
    )

    private fun createRamadanNotification(id: String, titleKey: String, messageKey: String) = AppNotification(
        id = id,
        titleKey = titleKey,
        messageKey = messageKey,
        category = NotificationCategory.RAMADAN,
        priority = NotificationPriority.HIGH,
        payload = id,
        createdAt = System.currentTimeMillis(),
        isRead = false
    )

    private fun buildRamadanNotifications(items: MutableList<AppNotification>) {
        val info = RamadanHelper.getRamadanInfo(AppState.hijriOffset) ?: return
        if (info.daysUntilStart == 7) {
            items += createRamadanNotification("ramadan_start_7_${info.hijriYear}", "notif_ramadan_start_title", "notif_ramadan_start_7")
        }
        if (info.isRamadanNow && info.currentDayNumber == 1) {
            items += createRamadanNotification("ramadan_day1_${info.hijriYear}", "notif_ramadan_mubarak_title", "notif_ramadan_mubarak_message")
        }
        if (info.isRamadanNow && info.currentDayNumber in setOf(21, 23, 25, 27, 29)) {
            items += createRamadanNotification("laylatul_qadr_${info.currentDayNumber}_${info.hijriYear}", "notif_laylatul_qadr_title", "notif_laylatul_qadr_${info.currentDayNumber}")
        }
        if (info.isRamadanNow && info.currentDayNumber == 21) {
            items += createRamadanNotification("last_ashra_${info.hijriYear}", "notif_last_ashra_title", "notif_last_ashra_message")
        }
        RamadanHelper.getEidInfo(AppState.hijriOffset)?.let { eid ->
            items += createRamadanNotification("eid_${eid.hijriYear}", "notif_eid_title", "notif_eid_message")
        }
        if (info.isRamadanNow && info.currentDayNumber == 10) {
            items += createRamadanNotification("ramadan_day10_${info.hijriYear}", "notif_day10_title", "notif_day10_message")
        }
        if (info.isRamadanNow && info.currentDayNumber == 20) {
            items += createRamadanNotification("ramadan_day20_${info.hijriYear}", "notif_day20_title", "notif_day20_message")
        }
        if (info.jummahTulWidah == LocalDate.now()) {
            items += createRamadanNotification("jummah_tul_wida_${info.hijriYear}", "notif_jummah_tul_wida_title", "notif_jummah_tul_wida_message")
        }
        val daysRemaining = info.totalDays - info.currentDayNumber
        if (info.isRamadanNow && daysRemaining == 3) {
            items += createRamadanNotification("ramadan_3_days_left_${info.hijriYear}", "notif_ramadan_end_title", "notif_ramadan_3_days_left")
        }
        if (info.isRamadanNow && daysRemaining == 1) {
            items += createRamadanNotification("eid_tomorrow_${info.hijriYear}", "notif_eid_tomorrow_title", "notif_eid_tomorrow_message")
        }
    }
}
