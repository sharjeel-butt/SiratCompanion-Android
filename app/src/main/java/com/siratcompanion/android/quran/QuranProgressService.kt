package com.siratcompanion.android.quran

import com.siratcompanion.android.data.prefs.PreferencesHelper
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** HarmonyOS-compatible Quran resume, recent-surah, and streak persistence. */
object QuranProgressService {
    private const val LAST_SURAH = "quran_last_surah"
    private const val LAST_AYAH = "quran_last_ayah"
    private const val LAST_READ = "quran_last_read"
    private const val RECENT = "quran_recent_surahs"
    private const val CURRENT_STREAK = "quran_current_streak"
    private const val BEST_STREAK = "quran_best_streak"
    private const val LAST_STREAK_DAY = "quran_last_streak_day"
    private const val VERSION = "quran_progress_version"

    fun savePosition(surahId: Int, ayahId: Int) {
        require(surahId in 1..114) { "surahId must be 1..114" }
        require(ayahId >= 1) { "ayahId must be positive" }
        val now = System.currentTimeMillis()
        PreferencesHelper.setInt(LAST_SURAH, surahId)
        PreferencesHelper.setInt(LAST_AYAH, ayahId)
        PreferencesHelper.setLong(LAST_READ, now)
        PreferencesHelper.setLong(VERSION, now)
        saveRecentSurah(surahId, now)
        updateStreak()
    }

    fun getPosition(): QuranReadingPosition? {
        val timestamp = PreferencesHelper.getLong(LAST_READ, 0L)
        if (timestamp == 0L) return null
        return QuranReadingPosition(
            PreferencesHelper.getInt(LAST_SURAH, 1).coerceIn(1, 114),
            PreferencesHelper.getInt(LAST_AYAH, 1).coerceAtLeast(1),
            timestamp
        )
    }

    fun getRecentSurahs(): List<RecentSurah> = runCatching {
        val array = JSONArray(PreferencesHelper.getString(RECENT, "[]"))
        buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val surahId = item.optInt("surahId", -1)
                if (surahId in 1..114) add(RecentSurah(surahId, item.optLong("timestamp", 0L)))
            }
        }
    }.getOrDefault(emptyList())

    fun getStreak(): QuranStreak = QuranStreak(
        PreferencesHelper.getInt(CURRENT_STREAK, 0).coerceAtLeast(0),
        PreferencesHelper.getInt(BEST_STREAK, 0).coerceAtLeast(0)
    )

    fun clear() {
        listOf(LAST_SURAH, LAST_AYAH, LAST_READ, RECENT, CURRENT_STREAK, BEST_STREAK, LAST_STREAK_DAY)
            .forEach(PreferencesHelper::remove)
        PreferencesHelper.setLong(VERSION, System.currentTimeMillis())
    }

    private fun saveRecentSurah(surahId: Int, timestamp: Long) {
        val items = getRecentSurahs().filterNot { it.surahId == surahId }.toMutableList()
        items.add(0, RecentSurah(surahId, timestamp))
        val array = JSONArray()
        items.take(6).forEach { array.put(JSONObject().put("surahId", it.surahId).put("timestamp", it.timestamp)) }
        PreferencesHelper.setString(RECENT, array.toString())
    }

    private fun updateStreak() {
        val today = LocalDate.now()
        val todayKey = today.toString()
        val lastDay = PreferencesHelper.getString(LAST_STREAK_DAY, "")
        if (lastDay == todayKey) return
        val current = PreferencesHelper.getInt(CURRENT_STREAK, 0)
        val next = if (lastDay == today.minusDays(1).toString()) current + 1 else 1
        PreferencesHelper.setInt(CURRENT_STREAK, next)
        PreferencesHelper.setInt(BEST_STREAK, maxOf(PreferencesHelper.getInt(BEST_STREAK, 0), next))
        PreferencesHelper.setString(LAST_STREAK_DAY, todayKey)
    }
}
