package com.siratcompanion.android.hijricalendar

import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.data.prefs.PreferencesHelper
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

object ObservedMonthStartStorage {
    private const val TAG = "ObservedMonthStartStorage"
    const val KEY = "hijri_observed_month_starts"
    private const val LEGACY_KEY = "observed_hijri_month_starts"
    const val VERSION_KEY = "hijri_observation_version"

    fun loadConfirmed(): List<ObservedMonthStart> = load().filter { it.confirmed }

    fun load(): List<ObservedMonthStart> = try {
        val canonical = PreferencesHelper.getString(KEY, "")
        val raw = if (canonical.isNotBlank()) canonical else PreferencesHelper.getString(LEGACY_KEY, "[]")
        val array = JSONArray(raw)
        buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val year = item.optInt("hijriYear", 0)
                val month = item.optInt("hijriMonth", 0)
                val start = runCatching { LocalDate.parse(item.optString("gregorianStart")) }.getOrNull()
                if (year > 0 && month in 1..12 && start != null) {
                    add(
                        ObservedMonthStart(
                            hijriYear = year,
                            hijriMonth = month,
                            gregorianStart = start,
                            authority = item.optString("authority", ""),
                            region = item.optString("region", ""),
                            confirmed = if (item.has("status")) item.optString("status") == "confirmed" else item.optBoolean("confirmed", true),
                            recordedAtEpochMs = if (item.has("announcedAt")) item.optLong("announcedAt", 0L) else item.optLong("recordedAtEpochMs", 0L)
                        )
                    )
                }
            }
        }.sortedBy { it.gregorianStart }
    } catch (t: Throwable) {
        AppLogger.warn(TAG, "load failed: ${t.message}")
        emptyList()
    }

    fun upsert(value: ObservedMonthStart): Result<Unit> = runCatching {
        validate(value).getOrThrow()
        val updated = load().filterNot { it.key == value.key }.plus(value).sortedBy { it.gregorianStart }
        validateSequence(updated).getOrThrow()
        save(updated)
        bumpVersion()
    }

    fun delete(hijriYear: Int, hijriMonth: Int) {
        save(load().filterNot { it.hijriYear == hijriYear && it.hijriMonth == hijriMonth })
        bumpVersion()
    }

    fun validate(value: ObservedMonthStart): Result<Unit> = runCatching {
        require(value.hijriYear > 0) { "Hijri year must be positive" }
        require(value.hijriMonth in 1..12) { "Hijri month must be between 1 and 12" }
    }

    private fun validateSequence(values: List<ObservedMonthStart>): Result<Unit> = runCatching {
        values.zipWithNext().forEach { (a, b) ->
            val expected = nextMonth(a.hijriYear, a.hijriMonth)
            if (expected.first == b.hijriYear && expected.second == b.hijriMonth) {
                val length = b.gregorianStart.toEpochDay() - a.gregorianStart.toEpochDay()
                require(length in 29L..30L) {
                    "Consecutive observed month starts must be 29 or 30 days apart"
                }
            }
        }
    }

    private fun bumpVersion() {
        val next = PreferencesHelper.getInt(VERSION_KEY, 0) + 1
        PreferencesHelper.setInt(VERSION_KEY, next)
    }

    private fun save(values: List<ObservedMonthStart>) {
        val array = JSONArray()
        values.forEach { value ->
            array.put(JSONObject().apply {
                put("hijriYear", value.hijriYear)
                put("hijriMonth", value.hijriMonth)
                put("gregorianStart", value.gregorianStart.toString())
                put("authority", value.authority)
                put("region", value.region)
                put("announcedAt", value.recordedAtEpochMs)
                put("status", if (value.confirmed) "confirmed" else "manual")
            })
        }
        PreferencesHelper.setString(KEY, array.toString())
    }

    private fun nextMonth(year: Int, month: Int): Pair<Int, Int> =
        if (month == 12) year + 1 to 1 else year to month + 1
}


