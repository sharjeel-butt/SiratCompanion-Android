// app/src/main/java/com/siratcompanion/android/progress/ProgressHelper.kt

package com.siratcompanion.android.progress

import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.hijricalendar.DAYS_OF_WEEK_SHORT
import com.siratcompanion.android.tasbih.Tasbih
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** One day's five prayer checkboxes. Deliberately just booleans. */
data class PrayerDayState(
    val fajr: Boolean,
    val dhuhr: Boolean,
    val asr: Boolean,
    val maghrib: Boolean,
    val isha: Boolean
)

/**
 * Supplies one day's prayer check state to [ProgressHelper].
 *
 * The ArkTS `ProgressHelper.readState` delegated to
 * `PrayerManager.getCheckState(dateKey)`, an in-memory map owned by the prayer
 * slice. That lookup is injectable here so the progress slice carries no hard
 * dependency on the prayers slice:
 *
 * - The default, [PersistedPrayerCheckStateSource], reads the persisted
 *   [ProgressHelper.PRAYER_STATE_MAP_KEY] record — the same JSON the prayers
 *   slice writes synchronously on every toggle. `SharedPreferences` exposes
 *   those writes to readers immediately, so this is the equivalent of reading
 *   the in-memory map, *and* it cannot be defeated by the in-memory map not
 *   having been primed yet (`PrayerManager.primeStateMap` runs from the Home
 *   controller, not from `Application.onCreate`).
 * - A caller that prefers the in-memory copy can install one line:
 *   `ProgressHelper.checkStateSource = PrayerCheckStateSource { dateKey ->
 *   PrayerManager.getCheckState(dateKey).let {
 *   PrayerDayState(it.fajr, it.dhuhr, it.asr, it.maghrib, it.isha) } }`.
 */
fun interface PrayerCheckStateSource {
    fun getCheckState(dateKey: String): PrayerDayState
}

/**
 * Default [PrayerCheckStateSource]: reads the persisted prayer state map.
 *
 * Format (written by the prayers slice, key [ProgressHelper.PRAYER_STATE_MAP_KEY]):
 *
 * ```
 * { "2026-11-18": "{\"fajr\":true,\"dhuhr\":false,…}", … }
 * ```
 *
 * Each value is itself a JSON *string* — a quirk of the original store. The
 * parsed map is memoized by object identity of the stored string, so the ~430
 * lookups a single progress calculation performs cost one parse per write.
 */
class PersistedPrayerCheckStateSource : PrayerCheckStateSource {

    private var cachedRaw: String? = null
    private var cachedMap: JSONObject? = null

    override fun getCheckState(dateKey: String): PrayerDayState {
        val map = stateMap() ?: return EMPTY
        if (!map.has(dateKey) || map.isNull(dateKey)) {
            return EMPTY
        }
        val json = map.optString(dateKey, "")
        if (json.isEmpty()) {
            return EMPTY
        }
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return EMPTY
        return PrayerDayState(
            fajr = boolOf(obj, "fajr"),
            dhuhr = boolOf(obj, "dhuhr"),
            asr = boolOf(obj, "asr"),
            maghrib = boolOf(obj, "maghrib"),
            isha = boolOf(obj, "isha")
        )
    }

    /** Drop the memoized map (tests, or after an out-of-band rewrite). */
    fun invalidate() {
        cachedRaw = null
        cachedMap = null
    }

    private fun stateMap(): JSONObject? {
        val raw = PreferencesHelper.getString(ProgressHelper.PRAYER_STATE_MAP_KEY, "")
        // `SharedPreferences` hands back the same String instance it stores, so
        // identity is enough to know the value has not been rewritten.
        if (raw === cachedRaw) {
            return cachedMap
        }
        val map = if (raw.isEmpty()) {
            null
        } else {
            runCatching { JSONObject(raw) }.getOrElse { error ->
                AppLogger.warn(TAG, "prayer state map parse failed: ${error.message}")
                null
            }
        }
        cachedRaw = raw
        cachedMap = map
        return map
    }

    /** Strict boolean read: only a JSON `true` is `true` (ArkTS `=== true`). */
    private fun boolOf(obj: JSONObject, key: String): Boolean =
        obj.opt(key) as? Boolean ?: false

    private companion object {
        const val TAG = "PrayerCheckState"
        val EMPTY = PrayerDayState(
            fajr = false,
            dhuhr = false,
            asr = false,
            maghrib = false,
            isha = false
        )
    }
}

/** Today's prayer completion, the current calendar week and streaks. */
data class PrayerProgress(
    /** 0–5. */
    val todayCompleted: Int,
    /** Always 5. */
    val todayTotal: Int,
    val todayFajr: Boolean,
    val todayDhuhr: Boolean,
    val todayAsr: Boolean,
    val todayMaghrib: Boolean,
    val todayIsha: Boolean,
    val currentStreak: Int,
    val bestStreak: Int,
    /** Last seven days, oldest → today; true when that day was 5/5. */
    val weeklyGrid: List<Boolean>,
    /** Weekday label per [weeklyGrid] cell. */
    val weeklyLabels: List<String>,
    /** Sum of the last seven days' completed prayers (0–35). */
    val weekCompleted: Int,
    /** Sum of completed prayers from the 1st of this month through today. */
    val monthCompleted: Int,
    /** Sum of completed prayers over the rolling last 365 days. */
    val yearCompleted: Int
)

/**
 * One cell of the week-detail strip.
 *
 * @param dayOfWeek 0 = Sunday.
 * @param isFuture true for days after today; `completed` is 0 there because no
 *   prayers can be marked yet.
 */
data class WeekDetailCell(
    val dateKey: String,
    val dayOfWeek: Int,
    val dayOfMonth: Int,
    val isToday: Boolean,
    val isFuture: Boolean,
    /** 0–5. */
    val completed: Int
)

/** One month of the year-detail list. */
data class YearMonthRow(
    /** 0 = January. */
    val monthIndex: Int,
    val daysInMonth: Int,
    /**
     * Per-day completion count, length = [daysInMonth], index 0 = day 1.
     * A value of -1 marks a day still in the future.
     */
    val completed: List<Int>,
    /** The entire month is ahead of today. */
    val isFuture: Boolean,
    val totalCompleted: Int
)

/** Twelve months of the current Gregorian year. */
data class YearDetailSnapshot(
    val year: Int,
    val months: List<YearMonthRow>,
    val totalCompleted: Int
)

/** Aggregate tasbih figures. */
data class TasbihProgress(
    val totalTasbihs: Int,
    val totalDhikrs: Int,
    val lifetimeCount: Int,
    val completedDhikrs: Int
)

/** One cell in the monthly heatmap grid. */
data class MonthDayCell(
    /** 1–31 for real days; 0 for leading/trailing padding cells. */
    val dayOfMonth: Int,
    val isToday: Boolean,
    val isFuture: Boolean,
    val isPadding: Boolean,
    /** 0–5. */
    val completed: Int
)

/** Full month view: flat cells plus the same data chunked into weeks. */
data class MonthProgress(
    val year: Int,
    /** 0 = January. */
    val monthIndex: Int,
    /** Length is a multiple of 7. */
    val cells: List<MonthDayCell>,
    /** Chunked into 7-cell rows. */
    val weeks: List<List<MonthDayCell>>,
    val totalCompleted: Int,
    /** Days with 5/5. */
    val perfectDays: Int,
    /** Days up to and including today. */
    val daysElapsed: Int,
    val daysInMonth: Int
)

/** Per-prayer counts for one period. */
data class PerPrayerCount(
    val fajr: Int,
    val dhuhr: Int,
    val asr: Int,
    val maghrib: Int,
    val isha: Int
)

/** Everything the prayer-details screen shows. */
data class PrayerDetailsSnapshot(
    val weekPerPrayer: PerPrayerCount,
    val monthPerPrayer: PerPrayerCount,
    val yearPerPrayer: PerPrayerCount,
    val weekTotal: Int,
    val weekPossible: Int,
    val monthTotal: Int,
    val monthPossible: Int,
    val yearTotal: Int,
    val yearPossible: Int,
    val currentStreak: Int,
    val bestStreak: Int,
    val monthProgress: MonthProgress,
    val currentWeekNumber: Int,
    val weekStartDate: LocalDate,
    val weekEndDate: LocalDate
)

/** Today's dhikr completion across all tasbihs. */
data class TasbihTodayProgress(
    val dhikrsCompleted: Int,
    val dhikrsTotal: Int,
    val percent: Int,
    val totalTasbihs: Int,
    val lifetimeCount: Int
)

/**
 * Aggregation period for [ProgressHelper.getTasbihDetails].
 *
 * The ArkTS union `'week' | 'month' | 'year'` becomes an enum that keeps the raw
 * strings, so a persisted value still maps back.
 */
enum class TasbihPeriod(val value: String) {
    WEEK("week"),
    MONTH("month"),
    YEAR("year");

    companion object {
        /** Parse a persisted/JSON value; unknown values read as [WEEK]. */
        fun fromValue(value: String?): TasbihPeriod =
            entries.firstOrNull { it.value == value } ?: WEEK
    }
}

/** One dhikr's progress within a tasbih, for the selected period. */
data class TasbihDhikrProgress(
    val dhikrId: String,
    val dhikrLabel: String,
    val target: Int,
    val daysCompleted: Int,
    val daysInPeriod: Int,
    val totalCount: Int
)

/** One tasbih's progress, with a row per dhikr. */
data class TasbihProgressRow(
    val tasbihId: String,
    val tasbihName: String,
    val themePresetId: String,
    val isActive: Boolean,
    val perDhikr: List<TasbihDhikrProgress>,
    val totalDaysCompleted: Int,
    val totalDaysPossible: Int
)

/** The tasbih-progress screen's model for one period. */
data class TasbihDetailsSnapshot(
    val rows: List<TasbihProgressRow>,
    val totalDaysCompleted: Int,
    val totalDaysPossible: Int,
    val totalCountInPeriod: Int,
    val daysInPeriod: Int,
    val currentWeekNumber: Int
)

/**
 * Prayer and tasbih statistics: streaks, heatmaps, period aggregation.
 *
 * Ported 1:1 from `progress/ProgressHelper.ets`.
 *
 * ## Calendar model
 *
 * The ArkTS code used `Date` at local midnight and mutated it with `setDate`.
 * This port uses [LocalDate] — the same timezone-free calendar day — so DST can
 * never shift a day boundary, which is what the original's `Math.round(...)`
 * day-of-year arithmetic was defending against.
 *
 * ## Weeks
 *
 * A "week" is **not** a calendar week. It is a block of seven days counted from
 * January 1 (`currentWeekNumber = ceil(dayOfYear / 7)`), so week 1 is Jan 1–7,
 * week 2 is Jan 8–14, and the last week of the year may end in the next year.
 * The weekly grid on the Home card is a different thing: seven *rolling* days
 * ending today. Both definitions are preserved exactly.
 *
 * ## Streaks
 *
 * - **Current streak** — consecutive days ending today (or yesterday, when today
 *   is not yet 5/5) on which all five prayers were completed. A day that is
 *   incomplete breaks the streak; today being incomplete does not, which is what
 *   lets the streak survive until midnight.
 * - **Best streak** — the longest run of consecutive 5/5 days inside the rolling
 *   last 60 days, or the current streak when that is longer. The 60-day window is
 *   the original's; it is not a lifetime record.
 *
 * ## Localization
 *
 * No localization helper is imported. [getPrayerProgress] takes the caller's
 * `days_of_week_short` array (defaulting to [DAYS_OF_WEEK_SHORT]) because the
 * ArkTS code called `L.getArray`; [getTasbihDetails] takes a `localize` lambda
 * because the ArkTS code called `L.get(key)`.
 */
object ProgressHelper {

    /**
     * Preference key of the prayers slice's day map.
     *
     * Kept verbatim (`prayer_state_map`) even though no `StorageKeys` constant
     * exists for it yet: it is what `PrayerManager.stateMap` was persisted under,
     * and what a HarmonyOS backup carries.
     */
    const val PRAYER_STATE_MAP_KEY = "prayer_state_map"

    /**
     * Safety bound for the current-streak walk.
     *
     * The ArkTS loop had no bound because a missing date key always reads as
     * "not 5/5" and terminates it. A custom [checkStateSource] could report a
     * perfect day forever, so the walk stops after ten years — unreachable with
     * the persisted source, and strictly safer than hanging the UI.
     */
    private const val MAX_STREAK_SCAN_DAYS = 3650

    /** Installed lookup for a day's prayer state; see [PrayerCheckStateSource]. */
    @Volatile
    var checkStateSource: PrayerCheckStateSource = PersistedPrayerCheckStateSource()

    // ============================================================
    // DAY PRIMITIVES
    // ============================================================

    /** `YYYY-MM-DD`, matching `TasbihManager.todayKey()` (ASCII digits always). */
    fun getDateKey(d: LocalDate): String = String.format(
        Locale.US,
        "%04d-%02d-%02d",
        d.year,
        d.monthValue,
        d.dayOfMonth
    )

    /** Number of completed prayers in [state], 0–5. */
    fun countCompleted(state: PrayerDayState): Int {
        var n = 0
        if (state.fajr) n++
        if (state.dhuhr) n++
        if (state.asr) n++
        if (state.maghrib) n++
        if (state.isha) n++
        return n
    }

    /**
     * Read a day's prayer check state.
     *
     * Delegates to [checkStateSource] — the single source of truth. Synchronous,
     * and always reflects the latest writes made by the prayers screen.
     */
    fun readState(dateKey: String): PrayerDayState =
        checkStateSource.getCheckState(dateKey)

    // ============================================================
    // PRAYER PROGRESS — HOME CARD
    // ============================================================

    /**
     * Today's completion, the rolling seven-day grid, the month-to-date total,
     * the rolling 365-day total and both streaks.
     *
     * @param weekdayLabels localized `days_of_week_short` (Sunday first), used
     *   for [PrayerProgress.weeklyLabels]. Defaults to English.
     */
    fun getPrayerProgress(
        weekdayLabels: List<String> = DAYS_OF_WEEK_SHORT
    ): PrayerProgress {
        val today = LocalDate.now()

        val todayState = readState(getDateKey(today))
        val todayCompleted = countCompleted(todayState)

        // ---- Weekly grid (last 7 days, oldest → today) ----
        val weeklyGrid = ArrayList<Boolean>(7)
        val weeklyLabels = ArrayList<String>(7)
        var weekCompleted = 0

        for (i in 6 downTo 0) {
            val d = today.minusDays(i.toLong())
            val state = readState(getDateKey(d))
            val c = countCompleted(state)
            weeklyGrid.add(c == 5)
            val dow = d.dayOfWeek.value % 7
            weeklyLabels.add(weekdayLabel(weekdayLabels, dow))
            weekCompleted += c
        }

        // ---- Current calendar month ----
        var monthCompleted = 0
        var cursor = today.withDayOfMonth(1)
        while (!cursor.isAfter(today)) {
            val state = readState(getDateKey(cursor))
            monthCompleted += countCompleted(state)
            cursor = cursor.plusDays(1)
        }

        // ---- Current streak ----
        var streak = 0
        var streakCursor = today
        if (todayCompleted < 5) {
            streakCursor = streakCursor.minusDays(1)
        }
        var streakGuard = 0
        while (streakGuard < MAX_STREAK_SCAN_DAYS) {
            streakGuard++
            val state = readState(getDateKey(streakCursor))
            if (countCompleted(state) == 5) {
                streak++
                streakCursor = streakCursor.minusDays(1)
            } else {
                break
            }
        }

        // ---- Best streak in the last 60 days ----
        var best = 0
        var running = 0
        for (i in 59 downTo 0) {
            val d = today.minusDays(i.toLong())
            val state = readState(getDateKey(d))
            if (countCompleted(state) == 5) {
                running++
                if (running > best) {
                    best = running
                }
            } else {
                running = 0
            }
        }
        if (streak > best) {
            best = streak
        }

        // ---- Rolling 365-day total ----
        var yearTotal = 0
        for (i in 0 until 365) {
            val d = today.minusDays(i.toLong())
            val state = readState(getDateKey(d))
            yearTotal += countCompleted(state)
        }

        return PrayerProgress(
            todayCompleted = todayCompleted,
            todayTotal = 5,
            todayFajr = todayState.fajr,
            todayDhuhr = todayState.dhuhr,
            todayAsr = todayState.asr,
            todayMaghrib = todayState.maghrib,
            todayIsha = todayState.isha,
            currentStreak = streak,
            bestStreak = best,
            weeklyGrid = weeklyGrid,
            weeklyLabels = weeklyLabels,
            weekCompleted = weekCompleted,
            monthCompleted = monthCompleted,
            yearCompleted = yearTotal
        )
    }

    /** Full prayer statistics: per-prayer counts for week/month/year + streaks. */
    fun getPrayerDetails(): PrayerDetailsSnapshot {
        val today = LocalDate.now()
        val currentYear = today.year

        // ==========================================
        // 1. WEEK LOGIC (sliced from the year start)
        // ==========================================
        val yearStart = LocalDate.of(currentYear, 1, 1)
        val dayOfYear = ChronoUnit.DAYS.between(yearStart, today).toInt() + 1
        val currentWeekNumber = (dayOfYear + 6) / 7

        val weekStartDate = yearStart.plusDays(((currentWeekNumber - 1) * 7).toLong())
        val weekEndDate = weekStartDate.plusDays(6)

        val weekPerPrayer = emptyPerPrayer()
        for (i in 0 until 7) {
            val d = weekStartDate.plusDays(i.toLong())
            val st = readState(getDateKey(d))
            if (st.fajr) weekPerPrayer.fajr++
            if (st.dhuhr) weekPerPrayer.dhuhr++
            if (st.asr) weekPerPrayer.asr++
            if (st.maghrib) weekPerPrayer.maghrib++
            if (st.isha) weekPerPrayer.isha++
        }

        // ==========================================
        // 2. MONTH LOGIC (whole month)
        // ==========================================
        val monthPerPrayer = emptyPerPrayer()
        val daysInMonth = today.lengthOfMonth()
        for (d in 1..daysInMonth) {
            val date = LocalDate.of(currentYear, today.monthValue, d)
            val st = readState(getDateKey(date))
            if (st.fajr) monthPerPrayer.fajr++
            if (st.dhuhr) monthPerPrayer.dhuhr++
            if (st.asr) monthPerPrayer.asr++
            if (st.maghrib) monthPerPrayer.maghrib++
            if (st.isha) monthPerPrayer.isha++
        }

        // ==========================================
        // 3. YEAR LOGIC (whole year)
        // ==========================================
        // NOTE: no `break` on future months — every recorded day of the year is
        // counted, exactly as the original commented.
        val yearPerPrayer = emptyPerPrayer()
        for (m in 1..12) {
            val daysInM = LocalDate.of(currentYear, m, 1).lengthOfMonth()
            for (d in 1..daysInM) {
                val date = LocalDate.of(currentYear, m, d)
                val st = readState(getDateKey(date))
                if (st.fajr) yearPerPrayer.fajr++
                if (st.dhuhr) yearPerPrayer.dhuhr++
                if (st.asr) yearPerPrayer.asr++
                if (st.maghrib) yearPerPrayer.maghrib++
                if (st.isha) yearPerPrayer.isha++
            }
        }

        // ==========================================
        // TOTALS & RETURN
        // ==========================================
        val weekTotal = weekPerPrayer.total()
        val monthTotal = monthPerPrayer.total()
        val yearTotal = yearPerPrayer.total()

        val base = getPrayerProgress()

        return PrayerDetailsSnapshot(
            weekPerPrayer = weekPerPrayer.toImmutable(),
            monthPerPrayer = monthPerPrayer.toImmutable(),
            yearPerPrayer = yearPerPrayer.toImmutable(),
            weekTotal = weekTotal,
            weekPossible = 7 * 5,
            monthTotal = monthTotal,
            monthPossible = daysInMonth * 5,
            yearTotal = yearTotal,
            yearPossible = daysInYear(currentYear) * 5,
            currentStreak = base.currentStreak,
            bestStreak = base.bestStreak,
            monthProgress = getMonthProgress(),
            currentWeekNumber = currentWeekNumber,
            weekStartDate = weekStartDate,
            weekEndDate = weekEndDate
        )
    }

    // ============================================================
    // TASBIH PROGRESS
    // ============================================================

    /**
     * Today's dhikr completion across all tasbihs.
     *
     * "Complete" means the live count has reached that dhikr's target. Because
     * the store rolls the count at midnight, the daily total is always today's
     * count.
     */
    fun getTasbihTodayProgress(tasbihs: List<Tasbih>): TasbihTodayProgress {
        var completed = 0
        var total = 0
        var lifetime = 0

        for (t in tasbihs) {
            lifetime += t.lifetimeCount
            for (d in t.dhikrs) {
                total++
                val dayTotal = d.dailyTotal ?: d.count
                if (d.target > 0 && dayTotal >= d.target) {
                    completed++
                }
            }
        }

        val percent = if (total > 0) Math.round(completed.toFloat() / total * 100) else 0
        return TasbihTodayProgress(
            dhikrsCompleted = completed,
            dhikrsTotal = total,
            percent = percent,
            totalTasbihs = tasbihs.size,
            lifetimeCount = lifetime
        )
    }

    /**
     * Per-tasbih, per-dhikr progress for [period].
     *
     * Reads the rolling history log on each tasbih. A day counts as complete for a
     * dhikr when that day's logged count reached the dhikr's *current* target.
     *
     * @param localize injected translation lookup for a localization key, the
     *   ArkTS `L.get(key)`. Defaults to identity, so labels fall back to the key.
     */
    fun getTasbihDetails(
        tasbihs: List<Tasbih>,
        activeId: String,
        period: TasbihPeriod,
        localize: (String) -> String = { key -> key }
    ): TasbihDetailsSnapshot {
        val today = LocalDate.now()
        val currentYear = today.year
        val dateKeys = ArrayList<String>()
        var fullPeriodDays = 0
        var currentWeekNumber = 1

        when (period) {
            TasbihPeriod.WEEK -> {
                val yearStart = LocalDate.of(currentYear, 1, 1)
                val dayOfYear = ChronoUnit.DAYS.between(yearStart, today).toInt() + 1
                currentWeekNumber = (dayOfYear + 6) / 7
                fullPeriodDays = 7

                val weekStart =
                    yearStart.plusDays(((currentWeekNumber - 1) * 7).toLong())
                for (i in 0 until 7) {
                    dateKeys.add(getDateKey(weekStart.plusDays(i.toLong())))
                }
            }

            TasbihPeriod.MONTH -> {
                val daysInMonth = today.lengthOfMonth()
                fullPeriodDays = daysInMonth
                for (d in 1..daysInMonth) {
                    dateKeys.add(
                        getDateKey(LocalDate.of(currentYear, today.monthValue, d))
                    )
                }
            }

            TasbihPeriod.YEAR -> {
                fullPeriodDays = daysInYear(currentYear)
                for (m in 1..12) {
                    val daysInM = LocalDate.of(currentYear, m, 1).lengthOfMonth()
                    for (d in 1..daysInM) {
                        dateKeys.add(getDateKey(LocalDate.of(currentYear, m, d)))
                    }
                }
            }
        }

        val rows = ArrayList<TasbihProgressRow>(tasbihs.size)
        var totalDaysCompleted = 0
        var totalDaysPossible = 0
        var totalCount = 0

        for (t in tasbihs) {
            val perDhikr = ArrayList<TasbihDhikrProgress>(t.dhikrs.size)
            var tasbihDaysCompleted = 0

            for (d in t.dhikrs) {
                var daysCompleted = 0
                var countSum = 0

                for (key in dateKeys) {
                    val c = historyCountFor(t, key, d.id)
                    countSum += c
                    if (d.target > 0 && c >= d.target) {
                        daysCompleted++
                    }
                }

                val transliterationKey = d.transliterationKey
                val label = if (!transliterationKey.isNullOrEmpty()) {
                    localize(transliterationKey)
                } else if (d.transliteration.isNotEmpty()) {
                    d.transliteration
                } else {
                    d.arabic
                }

                perDhikr.add(
                    TasbihDhikrProgress(
                        dhikrId = d.id,
                        dhikrLabel = label,
                        target = d.target,
                        daysCompleted = daysCompleted,
                        daysInPeriod = fullPeriodDays,
                        totalCount = countSum
                    )
                )
                tasbihDaysCompleted += daysCompleted
                totalCount += countSum
            }

            val possible = t.dhikrs.size * fullPeriodDays
            val nameKey = t.nameKey
            val tasbihName = if (!nameKey.isNullOrEmpty()) localize(nameKey) else t.name

            rows.add(
                TasbihProgressRow(
                    tasbihId = t.id,
                    tasbihName = tasbihName,
                    themePresetId = t.themePresetId ?: "",
                    isActive = t.id == activeId,
                    perDhikr = perDhikr,
                    totalDaysCompleted = tasbihDaysCompleted,
                    totalDaysPossible = possible
                )
            )
            totalDaysCompleted += tasbihDaysCompleted
            totalDaysPossible += possible
        }

        return TasbihDetailsSnapshot(
            rows = rows,
            totalDaysCompleted = totalDaysCompleted,
            totalDaysPossible = totalDaysPossible,
            totalCountInPeriod = totalCount,
            daysInPeriod = fullPeriodDays,
            currentWeekNumber = currentWeekNumber
        )
    }

    // ============================================================
    // MONTHLY VIEW
    // ============================================================

    /**
     * Build the current calendar month as a padded seven-column grid.
     *
     * Each cell carries the day's completion count and whether the day is in the
     * future / is today. Future days are never queried, so they read as 0.
     */
    fun getMonthProgress(): MonthProgress {
        val today = LocalDate.now()
        val year = today.year
        val monthIndex = today.monthValue - 1

        val firstOfMonth = LocalDate.of(year, today.monthValue, 1)
        val daysInMonth = today.lengthOfMonth()
        val firstDow = firstOfMonth.dayOfWeek.value % 7 // 0 = Sunday

        val cells = ArrayList<MonthDayCell>(daysInMonth + 6)

        // Leading padding to align the first day under its weekday column.
        for (i in 0 until firstDow) {
            cells.add(
                MonthDayCell(
                    dayOfMonth = 0,
                    isToday = false,
                    isFuture = false,
                    isPadding = true,
                    completed = 0
                )
            )
        }

        var totalCompleted = 0
        var perfectDays = 0
        var daysElapsed = 0

        for (d in 1..daysInMonth) {
            val date = LocalDate.of(year, today.monthValue, d)
            val isToday = date == today
            val isFuture = date > today

            var completed = 0
            if (!isFuture) {
                val st = readState(getDateKey(date))
                completed = countCompleted(st)
                totalCompleted += completed
                if (completed == 5) {
                    perfectDays++
                }
                daysElapsed++
            }

            cells.add(
                MonthDayCell(
                    dayOfMonth = d,
                    isToday = isToday,
                    isFuture = isFuture,
                    isPadding = false,
                    completed = completed
                )
            )
        }

        // Trailing padding so the grid ends on a full week.
        while (cells.size % 7 != 0) {
            cells.add(
                MonthDayCell(
                    dayOfMonth = 0,
                    isToday = false,
                    isFuture = false,
                    isPadding = true,
                    completed = 0
                )
            )
        }

        // Chunk into weeks for rendering.
        val weeks = ArrayList<List<MonthDayCell>>(cells.size / 7)
        var current = ArrayList<MonthDayCell>(7)
        for (c in cells) {
            current.add(c)
            if (current.size == 7) {
                weeks.add(current)
                current = ArrayList(7)
            }
        }

        return MonthProgress(
            year = year,
            monthIndex = monthIndex,
            cells = cells,
            weeks = weeks,
            totalCompleted = totalCompleted,
            perfectDays = perfectDays,
            daysElapsed = daysElapsed,
            daysInMonth = daysInMonth
        )
    }

    /**
     * Format `"October 2026"` (or the localized equivalent).
     *
     * `zh` → `zh-CN`, `ar` → `ar`, anything else → `en-US`, as in the ArkTS code.
     * Falls back to English month names if the formatter cannot be built.
     */
    fun formatGregorianMonth(
        year: Int,
        monthIndex: Int,
        lang: String
    ): String {
        val locale = when (lang) {
            "zh" -> Locale.forLanguageTag("zh-CN")
            "ar" -> Locale.forLanguageTag("ar")
            else -> Locale.forLanguageTag("en-US")
        }
        return try {
            LocalDate.of(year, monthIndex + 1, 1)
                .format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
        } catch (t: Throwable) {
            "${EN_MONTHS[monthIndex]} $year"
        }
    }

    // ============================================================
    // WEEK / YEAR DETAIL
    // ============================================================

    /** Seven days of the current year-sliced week (the strip above the heatmap). */
    fun getWeekDetail(): List<WeekDetailCell> {
        val today = LocalDate.now()
        val yearStart = LocalDate.of(today.year, 1, 1)

        val dayOfYear = ChronoUnit.DAYS.between(yearStart, today).toInt() + 1
        val currentWeekNumber = (dayOfYear + 6) / 7

        val weekStart = yearStart.plusDays(((currentWeekNumber - 1) * 7).toLong())

        val out = ArrayList<WeekDetailCell>(7)
        for (i in 0 until 7) {
            val d = weekStart.plusDays(i.toLong())
            val st = readState(getDateKey(d))
            out.add(
                WeekDetailCell(
                    dateKey = getDateKey(d),
                    dayOfWeek = d.dayOfWeek.value % 7,
                    dayOfMonth = d.dayOfMonth,
                    isToday = d == today,
                    isFuture = d > today,
                    completed = countCompleted(st)
                )
            )
        }
        return out
    }

    /** Twelve months of the current year; future days are `-1`. */
    fun getYearDetail(): YearDetailSnapshot {
        val today = LocalDate.now()
        val year = today.year
        val months = ArrayList<YearMonthRow>(12)
        var totalCompleted = 0

        for (m in 1..12) {
            val firstOfMonth = LocalDate.of(year, m, 1)
            val daysInMonth = firstOfMonth.lengthOfMonth()
            val isFuture = firstOfMonth > today

            val completed = ArrayList<Int>(daysInMonth)
            var monthTotal = 0

            for (d in 1..daysInMonth) {
                val date = LocalDate.of(year, m, d)
                if (date > today) {
                    completed.add(-1)
                } else {
                    val st = readState(getDateKey(date))
                    val c = countCompleted(st)
                    completed.add(c)
                    monthTotal += c
                }
            }

            months.add(
                YearMonthRow(
                    monthIndex = m - 1,
                    daysInMonth = daysInMonth,
                    completed = completed,
                    isFuture = isFuture,
                    totalCompleted = monthTotal
                )
            )
            totalCompleted += monthTotal
        }

        return YearDetailSnapshot(
            year = year,
            months = months,
            totalCompleted = totalCompleted
        )
    }

    // ============================================================
    // INTERNAL
    // ============================================================

    private fun emptyPerPrayer(): MutablePerPrayerCount = MutablePerPrayerCount()

    /** Mutable accumulator; converted to the immutable [PerPrayerCount] on read. */
    private class MutablePerPrayerCount {
        var fajr: Int = 0
        var dhuhr: Int = 0
        var asr: Int = 0
        var maghrib: Int = 0
        var isha: Int = 0

        fun total(): Int = fajr + dhuhr + asr + maghrib + isha

        /** The snapshot the caller receives. */
        fun toImmutable(): PerPrayerCount = PerPrayerCount(
            fajr = fajr,
            dhuhr = dhuhr,
            asr = asr,
            maghrib = maghrib,
            isha = isha
        )
    }

    /** That day's logged count for one dhikr, or 0 when the day is not logged. */
    private fun historyCountFor(
        t: Tasbih,
        dateKey: String,
        dhikrId: String
    ): Int {
        for (log in t.history) {
            if (log.dateKey != dateKey) {
                continue
            }
            for (dc in log.dhikrCounts) {
                if (dc.dhikrId == dhikrId) {
                    return dc.count
                }
            }
        }
        return 0
    }

    private fun weekdayLabel(labels: List<String>, dayOfWeek: Int): String =
        labels.getOrNull(dayOfWeek) ?: DAYS_OF_WEEK_SHORT.getOrNull(dayOfWeek) ?: ""

    /** Number of calendar days in a Gregorian year. */
    private fun daysInYear(year: Int): Int = if (LocalDate.of(year, 1, 1).isLeapYear) 366 else 365

    private val EN_MONTHS: List<String> = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )
}
