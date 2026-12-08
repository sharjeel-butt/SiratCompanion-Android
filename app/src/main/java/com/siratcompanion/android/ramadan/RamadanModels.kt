// app/src/main/java/com/siratcompanion/android/ramadan/RamadanModels.kt

package com.siratcompanion.android.ramadan

import java.time.LocalDate

/**
 * Persisted data model for the Ramadan tracker, ported 1:1 from
 * `ramadan/RamadanModels.ets`.
 *
 * Everything in this file that appears in [RamadanLogStore] is serialized to
 * JSON and stored under `ramadan_log`. Every field must therefore be one of
 * `string | number | boolean | enum-string | array | object` — no dates, no
 * sets, no nested optionals.
 *
 * ## Field-by-field JSON contract
 *
 * ```
 * RamadanLogStore  { "years": [ RamadanYearData, … ] }
 * RamadanYearData  { "hijriYear": Int, "totalDays": Int,
 *                    "days": [ FastingDay × totalDays ],
 *                    "taraweehNights": [ Bool × totalDays ],
 *                    "qadaMadeUp": Int }
 * FastingDay       { "status": "unmarked"|"fasted"|"missed",
 *                    "reason"?: "travel"|"illness"|"menstruation"|
 *                               "pregnancy_nursing"|"forgetfulness"|"other",
 *                    "customReason"?: String,
 *                    "madeUp": Bool,
 *                    "madeUpAt"?: epochMillis }
 * ```
 *
 * `reason`, `customReason` and `madeUpAt` are *absent* when unset (ArkTS
 * `undefined`), never `null`. `madeUp` is always written, even when false.
 */

/**
 * Fasting status of a single Ramadan day.
 *
 * [UNMARKED] is the default for a freshly created year; [MISSED] is the only
 * status that requires a reason and that can be made up later.
 */
enum class FastingStatus(val value: String) {
    UNMARKED("unmarked"),
    FASTED("fasted"),
    MISSED("missed");

    companion object {
        /** Parse a persisted/JSON value; unknown values read as [UNMARKED]. */
        fun fromValue(value: String?): FastingStatus =
            entries.firstOrNull { it.value == value } ?: UNMARKED
    }
}

/**
 * Canonical reason codes for a missed fast.
 *
 * Codes (not freeform text) so translations and export stay consistent across
 * locales, and so statistics can group by reason without string matching.
 * [OTHER] pairs with the freeform [FastingDay.customReason] field when a
 * predefined code does not fit.
 */
enum class MissedReason(val value: String) {
    TRAVEL("travel"),
    ILLNESS("illness"),
    MENSTRUATION("menstruation"),
    PREGNANCY_NURSING("pregnancy_nursing"),
    FORGETFULNESS("forgetfulness"),
    OTHER("other");

    companion object {
        /** Parse a persisted/JSON value; null when absent or unknown. */
        fun fromValue(value: String?): MissedReason? =
            entries.firstOrNull { it.value == value }
    }
}

/**
 * One day's tracking entry.
 *
 * @param reason only meaningful when [status] is [FastingStatus.MISSED].
 * @param customReason only meaningful when [reason] is [MissedReason.OTHER].
 * @param madeUp whether the missed day has been made up. Always serialized.
 * @param madeUpAt epoch milliseconds the make-up was recorded, if any.
 */
data class FastingDay(
    val status: FastingStatus,
    val reason: MissedReason? = null,
    val customReason: String? = null,
    val madeUp: Boolean = false,
    val madeUpAt: Long? = null
)

/**
 * One Ramadan's full tracking data.
 *
 * Keyed by [hijriYear] — the year number, not a Gregorian date. A Hijri offset
 * change or calendar-type switch does not invalidate this data because the year
 * itself is stable; only [totalDays] may be re-derived (29 or 30).
 *
 * @param days length always equals [totalDays]; index 0 = Ramadan day 1.
 * @param taraweehNights length always equals [totalDays]; index 0 = night 1.
 * @param qadaMadeUp legacy make-up counter. Data written before the per-day
 *   `madeUp` flags existed carried only this number; it is migrated to flags on
 *   load and reset to 0. Kept in the model so the persisted shape and migration
 *   are byte-compatible.
 */
data class RamadanYearData(
    val hijriYear: Int,
    val totalDays: Int,
    val days: List<FastingDay>,
    val taraweehNights: List<Boolean>,
    val qadaMadeUp: Int = 0
)

/** Root of the persisted store (`ramadan_log`). */
data class RamadanLogStore(
    val years: List<RamadanYearData> = emptyList()
)

/** One row in the Qada "by year" breakdown. */
data class QadaYearRow(
    val hijriYear: Int,
    val fasted: Int,
    val missed: Int,
    /** Number of missed days that have been made up. Subset of [missed]. */
    val madeUp: Int,
    val unmarked: Int,
    /** `missed - madeUp`, floored at 0. The actionable number. */
    val outstanding: Int
)

/**
 * Derived Qada summary. Never persisted — computed on demand by
 * [RamadanStorage.computeQadaSummary].
 */
data class QadaSummary(
    val totalFasted: Int,
    val totalMissed: Int,
    val totalMadeUp: Int,
    val totalUnmarked: Int,
    /** `totalMissed - totalMadeUp`, floored at 0. */
    val remaining: Int,
    /** Same as [remaining] — alias for callers that prefer the clearer name. */
    val totalOutstanding: Int,
    val perYear: List<QadaYearRow>
)

/**
 * Derived Eid state. Never persisted — computed on demand by
 * [RamadanHelper.getEidInfo].
 *
 * @param isEidPeriod always true when the object exists at all.
 * @param eidDay 1, 2 or 3 (Shawwal day).
 * @param eidDate Gregorian date of 1 Shawwal (midnight, i.e. a calendar date).
 */
data class EidInfo(
    val isEidPeriod: Boolean,
    val eidDay: Int,
    val hijriYear: Int,
    val eidDate: LocalDate
)
