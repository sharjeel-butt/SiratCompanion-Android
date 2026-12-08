// app/src/main/java/com/siratcompanion/android/ramadan/RamadanStorage.kt

package com.siratcompanion.android.ramadan

import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistence and pure helpers for the Ramadan tracker.
 *
 * Ported 1:1 from `ramadan/RamadanStorage.ets`.
 *
 * ## Storage model
 *
 * The entire store lives under one preference key ([StorageKeys.RAMADAN_LOG],
 * `ramadan_log`) as a JSON string. The store is small — a few KB even after many
 * years — so a single read on load is cheaper than N per-year reads.
 *
 * ```
 * { "years": [ { "hijriYear": 1447, "totalDays": 30,
 *                "days": [ { "status": "fasted", "madeUp": false }, … ],
 *                "taraweehNights": [ false, true, … ],
 *                "qadaMadeUp": 0 } ] }
 * ```
 *
 * ## Concurrency
 *
 * Every read-modify-write goes through [enqueue] (a [Mutex]), so two rapid UI
 * events — toggling taraweeh on two rows in quick succession — cannot both read
 * the pre-write state and have one overwrite the other's change. [load] does not
 * queue: a read that lands mid-write sees the pre-write state, which is
 * corrected by the version bump at the end of the write (every page observing
 * [StorageKeys.RAMADAN_STATE_VERSION] re-reads on that bump).
 *
 * ## Version counter
 *
 * Every successful write bumps [StorageKeys.RAMADAN_STATE_VERSION], the Android
 * equivalent of the ArkTS `AppStorage` bump ([AppState.bump]). Background
 * migrations deliberately do **not** bump it — see [doPersistMigrated].
 */
object RamadanStorage {

    private const val TAG = "RamadanStorage"

    /** Serializes read-modify-write sequences; see the class docs. */
    private val mutex = Mutex()

    // ============================================================
    // PUBLIC READ
    // ============================================================

    /**
     * Load the entire store. Never throws — malformed JSON or a missing key both
     * yield an empty store, so a corrupt file degrades to "no data tracked yet"
     * rather than crashing the app.
     *
     * Performs the legacy `qadaMadeUp` → per-day `madeUp` migration and persists
     * it once, the first time legacy data is seen.
     */
    suspend fun load(): RamadanLogStore = withContext(Dispatchers.IO) { doLoad() }

    /**
     * Return the entry for a Hijri year, creating it (and persisting it) if
     * absent. Called from the details screen on open so the heatmap has a full
     * `days[]` array even before the user touches anything.
     *
     * If the year exists but `totalDays` changed (a calendar-type switch flipped a
     * 30-day Ramadan to 29, or vice versa), the existing days/nights are preserved
     * and padded or trimmed at the tail.
     */
    suspend fun getOrCreateYear(
        hijriYear: Int,
        totalDays: Int
    ): RamadanYearData = mutex.withLock {
        withContext(Dispatchers.IO) {
            val store = doLoad()

            val idx = findYearIndex(store, hijriYear)
            if (idx >= 0) {
                val existing = store.years[idx]
                if (existing.totalDays == totalDays &&
                    existing.days.size == totalDays &&
                    existing.taraweehNights.size == totalDays
                ) {
                    existing
                } else {
                    // Resize — preserve what we have, pad/trim the tail.
                    val resized = resizeYear(existing, totalDays)
                    val years = store.years.toMutableList()
                    years[idx] = resized
                    doSave(store.copy(years = years))
                    resized
                }
            } else {
                val created = createEmptyYear(hijriYear, totalDays)
                doSave(store.copy(years = store.years + created))
                created
            }
        }
    }

    /**
     * Load a year's data without creating it. Returns null if the year is absent.
     * Used by the year-detail sheet, which should not create empty data just by
     * opening.
     */
    suspend fun getYear(hijriYear: Int): RamadanYearData? {
        val store = load()
        return store.years.firstOrNull { it.hijriYear == hijriYear }
    }

    /**
     * Set a single day's fasting status.
     *
     * [reason] is only meaningful when [status] is [FastingStatus.MISSED];
     * [customReason] only when [reason] is [MissedReason.OTHER]. Both are silently
     * ignored otherwise.
     *
     * The `madeUp` flag is preserved only when the day is re-marked as MISSED with
     * the same reason. Every other transition (MISSED → FASTED, MISSED →
     * UNMARKED, MISSED → MISSED with a different reason) clears it — the user is
     * correcting an error and made-up status should start fresh.
     *
     * Silently no-ops if the year has not been created yet, or if [day] is outside
     * `1..totalDays`. Callers are expected to have called [getOrCreateYear] first
     * and to supply a valid day.
     */
    suspend fun markDay(
        hijriYear: Int,
        day: Int,
        status: FastingStatus,
        reason: MissedReason? = null,
        customReason: String? = null
    ): Unit = mutex.withLock {
        withContext(Dispatchers.IO) {
            val store = doLoad()
            val idx = findYearIndex(store, hijriYear)
            if (idx < 0) {
                AppLogger.warn(TAG, "markDay: year $hijriYear not found")
                return@withContext
            }
            val year = store.years[idx]
            if (day < 1 || day > year.totalDays) {
                AppLogger.warn(TAG, "markDay: day $day out of range 1..${year.totalDays}")
                return@withContext
            }

            val isMissed = status == FastingStatus.MISSED
            val previous = year.days.getOrNull(day - 1)
            val expectedCustomReason =
                if (reason == MissedReason.OTHER) customReason else null

            val sameMissed = isMissed &&
                previous != null &&
                previous.status == FastingStatus.MISSED &&
                previous.reason == reason &&
                previous.customReason == expectedCustomReason

            val preservedMadeUp = if (sameMissed) previous!!.madeUp else false
            val preservedMadeUpAt = if (sameMissed) previous!!.madeUpAt else null

            val entry = FastingDay(
                status = status,
                reason = if (isMissed) reason else null,
                customReason = if (isMissed && reason == MissedReason.OTHER) {
                    customReason
                } else {
                    null
                },
                madeUp = preservedMadeUp,
                madeUpAt = preservedMadeUpAt
            )

            val days = year.days.toMutableList()
            while (days.size < day) {
                days.add(FastingDay(status = FastingStatus.UNMARKED))
            }
            days[day - 1] = entry

            val years = store.years.toMutableList()
            years[idx] = year.copy(days = days)
            doSave(store.copy(years = years))
        }
    }

    // ============================================================
    // PUBLIC WRITES
    // ============================================================

    /** Flip one night's taraweeh toggle. */
    suspend fun toggleTaraweeh(
        hijriYear: Int,
        night: Int
    ): Unit = mutex.withLock {
        withContext(Dispatchers.IO) {
            val store = doLoad()
            val idx = findYearIndex(store, hijriYear)
            if (idx < 0) {
                return@withContext
            }
            val year = store.years[idx]
            if (night < 1 || night > year.totalDays) {
                return@withContext
            }
            val nights = year.taraweehNights.toMutableList()
            while (nights.size < night) {
                nights.add(false)
            }
            nights[night - 1] = !nights[night - 1]

            val years = store.years.toMutableList()
            years[idx] = year.copy(taraweehNights = nights)
            doSave(store.copy(years = years))
        }
    }

    /**
     * Toggle the made-up state of a single missed day.
     *
     * Only meaningful when the day's status is MISSED; a no-op on FASTED or
     * UNMARKED days, and when the year or day does not exist.
     *
     * The counter model (the legacy `qadaMadeUp` field) was replaced with per-day
     * granularity so users can attribute make-ups to specific days. Legacy
     * counters are migrated to flags on first load — see [doLoad].
     */
    suspend fun toggleDayMadeUp(
        hijriYear: Int,
        day: Int
    ): Unit = mutex.withLock {
        withContext(Dispatchers.IO) {
            val store = doLoad()
            val idx = findYearIndex(store, hijriYear)
            if (idx < 0) {
                return@withContext
            }
            val year = store.years[idx]
            if (day < 1 || day > year.totalDays) {
                return@withContext
            }
            val entry = year.days.getOrNull(day - 1)
            if (entry == null || entry.status != FastingStatus.MISSED) {
                return@withContext
            }

            val updated = if (entry.madeUp) {
                entry.copy(madeUp = false, madeUpAt = null)
            } else {
                entry.copy(madeUp = true, madeUpAt = System.currentTimeMillis())
            }

            val days = year.days.toMutableList()
            days[day - 1] = updated

            val years = store.years.toMutableList()
            years[idx] = year.copy(days = days)
            doSave(store.copy(years = years))
        }
    }

    // ============================================================
    // PURE COMPUTATION
    // ============================================================

    /**
     * Compute the Qada summary across every year in the store.
     *
     * Pure — no side effects, no I/O. The same input always produces the same
     * output.
     *
     * ```
     * years = [ { days: [MISSED, MISSED, FASTED], qadaMadeUp: 1 },
     *           { days: [MISSED],                 qadaMadeUp: 0 } ]
     * => totalMissed 3, totalMadeUp 1, remaining 2,
     *    perYear [ {1445: missed 2, madeUp 1}, {1446: missed 1, madeUp 0} ]
     * ```
     */
    fun computeQadaSummary(store: RamadanLogStore): QadaSummary {
        var totalFasted = 0
        var totalMissed = 0
        var totalMadeUp = 0
        var totalUnmarked = 0
        val perYear = ArrayList<QadaYearRow>(store.years.size)

        for (year in store.years) {
            val fasted = countFasted(year)
            val missed = countMissed(year)
            val madeUp = countMadeUp(year)
            val unmarked = countUnmarked(year)
            perYear.add(
                QadaYearRow(
                    hijriYear = year.hijriYear,
                    fasted = fasted,
                    missed = missed,
                    madeUp = madeUp,
                    unmarked = unmarked,
                    outstanding = maxOf(0, missed - madeUp)
                )
            )
            totalFasted += fasted
            totalMissed += missed
            totalMadeUp += madeUp
            totalUnmarked += unmarked
        }

        perYear.sortBy { it.hijriYear }

        val remaining = maxOf(0, totalMissed - totalMadeUp)
        return QadaSummary(
            totalFasted = totalFasted,
            totalMissed = totalMissed,
            totalMadeUp = totalMadeUp,
            totalUnmarked = totalUnmarked,
            remaining = remaining,
            totalOutstanding = remaining,
            perYear = perYear
        )
    }

    /** Count MISSED days in a year. Pure. */
    fun countMissed(year: RamadanYearData): Int =
        year.days.count { it.status == FastingStatus.MISSED }

    /** Count FASTED days in a year. Pure. */
    fun countFasted(year: RamadanYearData): Int =
        year.days.count { it.status == FastingStatus.FASTED }

    /** Count UNMARKED days in a year. Pure. */
    fun countUnmarked(year: RamadanYearData): Int =
        year.days.count { it.status == FastingStatus.UNMARKED }

    /** Count MISSED days that have been made up. Pure. */
    fun countMadeUp(year: RamadanYearData): Int =
        year.days.count { it.status == FastingStatus.MISSED && it.madeUp }

    // ============================================================
    // INTERNALS
    // ============================================================

    /**
     * Read and migrate the store.
     *
     * ## Migration: legacy `qadaMadeUp` counter → per-day `madeUp` flags
     *
     * Pre-3.5.0 data carried a simple `qadaMadeUp` counter with no per-day
     * attribution. The count is distributed to the first N missed days of the
     * year, then the counter is reset to zero. After migration the flags are the
     * single source of truth.
     *
     * This is best-effort attribution: which specific days the user made up cannot
     * be known. If they disagree with the automatic distribution, they can toggle
     * individual days via the year sheet.
     *
     * Every MISSED day that lacks a boolean `madeUp` field is also normalized to
     * `false`. The ArkTS build had to do that explicitly because the field is typed
     * required; this port records it here so the migrated store is persisted in the
     * same explicit shape.
     */
    private suspend fun doLoad(): RamadanLogStore {
        val raw = PreferencesHelper.getString(StorageKeys.RAMADAN_LOG, "")
        if (raw.isEmpty()) {
            return RamadanLogStore()
        }
        val parsed = runCatching { JSONObject(raw) }.getOrNull()
        if (parsed == null) {
            AppLogger.warn(TAG, "load: parse failed, using empty store")
            return RamadanLogStore()
        }
        val yearsArray = parsed.optJSONArray("years")
        if (yearsArray == null) {
            return RamadanLogStore()
        }

        var migrated = false
        val years = ArrayList<RamadanYearData>(yearsArray.length())
        for (i in 0 until yearsArray.length()) {
            val yearObj = yearsArray.optJSONObject(i) ?: continue
            years.add(
                parseYear(yearObj) {
                    // A day without an explicit boolean `madeUp`.
                    migrated = true
                }
            )
        }

        // ---- Migration: qadaMadeUp counter → per-day madeUp flags ----
        val migratedYears = years.map { year ->
            var result = year
            if (result.qadaMadeUp > 0) {
                var remaining = result.qadaMadeUp
                val days = result.days.toMutableList()
                for (j in days.indices) {
                    if (remaining <= 0) {
                        break
                    }
                    val d = days[j]
                    if (d.status == FastingStatus.MISSED && !d.madeUp) {
                        days[j] = d.copy(
                            madeUp = true,
                            madeUpAt = System.currentTimeMillis()
                        )
                        remaining--
                    }
                }
                result = result.copy(days = days, qadaMadeUp = 0)
                migrated = true
            }
            result
        }

        val store = RamadanLogStore(years = migratedYears)
        if (migrated) {
            AppLogger.info(
                TAG,
                "load: migrated legacy qadaMadeUp counters to per-day flags"
            )
            // Persist the migration so it only runs once.
            doPersistMigrated(store)
        }
        return store
    }

    /**
     * Persist a migrated store.
     *
     * Does **not** bump the version counter — this is a background migration, not
     * a user action. Pages read the migrated state on their next natural load.
     */
    private fun doPersistMigrated(store: RamadanLogStore) {
        try {
            PreferencesHelper.setString(StorageKeys.RAMADAN_LOG, encodeStore(store))
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "migration persist failed: ${t.message}")
        }
    }

    /** Write the store and bump the state-version counter. */
    private fun doSave(store: RamadanLogStore) {
        PreferencesHelper.setString(StorageKeys.RAMADAN_LOG, encodeStore(store))
        AppState.bump(StorageKeys.RAMADAN_STATE_VERSION)
    }

    private fun findYearIndex(store: RamadanLogStore, hijriYear: Int): Int =
        store.years.indexOfFirst { it.hijriYear == hijriYear }

    /** A brand-new year: every day UNMARKED, every night off, counter zero. */
    private fun createEmptyYear(hijriYear: Int, totalDays: Int): RamadanYearData {
        val days = ArrayList<FastingDay>(totalDays)
        val nights = ArrayList<Boolean>(totalDays)
        for (i in 0 until totalDays) {
            days.add(FastingDay(status = FastingStatus.UNMARKED, madeUp = false))
            nights.add(false)
        }
        return RamadanYearData(
            hijriYear = hijriYear,
            totalDays = totalDays,
            days = days,
            taraweehNights = nights,
            qadaMadeUp = 0
        )
    }

    /**
     * Change a year's `totalDays` while preserving every entry that still has a
     * slot in the new length. Trims the tail when the new length is shorter; pads
     * with UNMARKED / false when longer.
     */
    private fun resizeYear(year: RamadanYearData, newTotalDays: Int): RamadanYearData {
        val days = ArrayList<FastingDay>(newTotalDays)
        for (i in 0 until newTotalDays) {
            if (i < year.days.size) {
                days.add(year.days[i])
            } else {
                days.add(FastingDay(status = FastingStatus.UNMARKED, madeUp = false))
            }
        }
        val nights = ArrayList<Boolean>(newTotalDays)
        for (i in 0 until newTotalDays) {
            if (i < year.taraweehNights.size) {
                nights.add(year.taraweehNights[i])
            } else {
                nights.add(false)
            }
        }
        return RamadanYearData(
            hijriYear = year.hijriYear,
            totalDays = newTotalDays,
            days = days,
            taraweehNights = nights,
            qadaMadeUp = year.qadaMadeUp
        )
    }

    // ============================================================
    // JSON — keys are the ArkTS field names, optional fields omitted when unset
    // ============================================================

    private fun encodeStore(store: RamadanLogStore): String {
        val yearsArray = JSONArray()
        for (year in store.years) {
            yearsArray.put(encodeYear(year))
        }
        return JSONObject().put("years", yearsArray).toString()
    }

    private fun encodeYear(year: RamadanYearData): JSONObject {
        val daysArray = JSONArray()
        for (day in year.days) {
            daysArray.put(encodeDay(day))
        }
        val nightsArray = JSONArray()
        for (night in year.taraweehNights) {
            nightsArray.put(night)
        }
        return JSONObject()
            .put("hijriYear", year.hijriYear)
            .put("totalDays", year.totalDays)
            .put("days", daysArray)
            .put("taraweehNights", nightsArray)
            .put("qadaMadeUp", year.qadaMadeUp)
    }

    private fun encodeDay(day: FastingDay): JSONObject {
        val obj = JSONObject()
        obj.put("status", day.status.value)
        day.reason?.let { obj.put("reason", it.value) }
        day.customReason?.let { obj.put("customReason", it) }
        obj.put("madeUp", day.madeUp)
        day.madeUpAt?.let { obj.put("madeUpAt", it) }
        return obj
    }

    /**
     * Parse one year. [onMissingMadeUp] fires for every day whose `madeUp` is not
     * an explicit JSON boolean, which drives the load-time normalization write.
     */
    private fun parseYear(
        obj: JSONObject,
        onMissingMadeUp: () -> Unit
    ): RamadanYearData {
        val days = ArrayList<FastingDay>()
        val daysArray = obj.optJSONArray("days")
        if (daysArray != null) {
            for (i in 0 until daysArray.length()) {
                val dayObj = daysArray.optJSONObject(i) ?: continue
                if (dayObj.opt("madeUp") !is Boolean) {
                    onMissingMadeUp()
                }
                days.add(
                    FastingDay(
                        status = FastingStatus.fromValue(optString(dayObj, "status")),
                        reason = MissedReason.fromValue(optString(dayObj, "reason")),
                        customReason = optString(dayObj, "customReason"),
                        madeUp = dayObj.opt("madeUp") as? Boolean ?: false,
                        madeUpAt = optLongOrNull(dayObj, "madeUpAt")
                    )
                )
            }
        }

        val nights = ArrayList<Boolean>()
        val nightsArray = obj.optJSONArray("taraweehNights")
        if (nightsArray != null) {
            for (i in 0 until nightsArray.length()) {
                nights.add(nightsArray.optBoolean(i, false))
            }
        }

        return RamadanYearData(
            hijriYear = obj.optInt("hijriYear", 0),
            totalDays = obj.optInt("totalDays", 0),
            days = days,
            taraweehNights = nights,
            qadaMadeUp = obj.optInt("qadaMadeUp", 0)
        )
    }

    /** `optString` that maps an absent or explicit JSON `null` to `null`. */
    private fun optString(obj: JSONObject, key: String): String? =
        if (!obj.has(key) || obj.isNull(key)) null else obj.optString(key)

    /** `optLong` that maps an absent or explicit JSON `null` to `null`. */
    private fun optLongOrNull(obj: JSONObject, key: String): Long? =
        if (!obj.has(key) || obj.isNull(key)) null else obj.optLong(key, 0L)
}
