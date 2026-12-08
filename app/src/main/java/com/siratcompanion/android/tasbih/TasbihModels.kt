// app/src/main/java/com/siratcompanion/android/tasbih/TasbihModels.kt

package com.siratcompanion.android.tasbih

/**
 * Models for the Tasbih (dhikr counting) tracker, ported 1:1 from
 * `tasbih/TasbihModels.ets`.
 *
 * ## Persisted contract
 *
 * Every class here is serialized to preferences as one JSON array under
 * `tasbihs_data` (see [TasbihStorage]). The field names below are therefore
 * frozen and match the ArkTS interfaces byte for byte, including the
 * optional-ness of each field:
 *
 * ```
 * Tasbih            id, name, nameKey?, dhikrs, createdAt, lifetimeCount,
 *                   theme?, themePresetId?, history, boundPrayerIds,
 *                   prayerCompletions
 * Dhikr             id, arabic, transliteration, translation,
 *                   transliterationKey?, translationKey?, target, count,
 *                   lastCountDate?, dailyTotal?, liveCounts?
 * TasbihDayLog      dateKey, dhikrCounts
 * DhikrDayCount     dhikrId, count
 * ```
 *
 * Optional fields written by the HarmonyOS build are *absent* from its JSON
 * (ArkTS `undefined`), never `null`, and this port reproduces that: a null
 * Kotlin field is omitted on write, while an explicitly empty `liveCounts`
 * map is written as `{}` (the day-rollover code relies on that distinction).
 *
 * ## Naming
 *
 * `TasbihDayLog` and `DhikrDayCount` are the ArkTS names of the history log
 * records. `Tasbih.history` always holds the rolling [HISTORY_MAX_DAYS]-day
 * window; [TasbihManager.trimHistory] is the only writer that drops entries.
 */

/** One dhikr inside a tasbih, with its live counter and per-day bookkeeping. */
data class Dhikr(
    val id: String,
    val arabic: String,
    val transliteration: String,
    val translation: String,
    /** Localization key for [transliteration]; null once the user edits it. */
    val transliterationKey: String? = null,
    /** Localization key for [translation]; null once the user edits it. */
    val translationKey: String? = null,
    val target: Int,
    /** Live counter, reset at midnight rollover and by [TasbihManager.reset]. */
    val count: Int,
    /** `YYYY-MM-DD` the live counter belongs to; null on pre-upgrade data. */
    val lastCountDate: String? = null,
    /**
     * Today's running total for this dhikr, kept separately from [count] so
     * clearing the live counter does not undo an already-logged completion.
     */
    val dailyTotal: Int? = null,
    /**
     * Per-prayer counters, `prayerId -> count`, used only when the parent
     * tasbih is bound to that prayer. Empty map = "cleared", null = absent.
     */
    val liveCounts: Map<String, Int>? = null
)

/** One tasbih (a named collection of dhikrs). */
data class Tasbih(
    val id: String,
    val name: String,
    /** Localization key for [name]; null after a rename or user creation. */
    val nameKey: String? = null,
    val dhikrs: List<Dhikr> = emptyList(),
    /** Epoch milliseconds. Defaults are seeded one apart to keep ordering. */
    val createdAt: Long,
    /** Monotonic total of every count ever made on this tasbih. */
    val lifetimeCount: Int = 0,
    /** Explicit theme written by the older single-theme builds. */
    val theme: TasbihTheme? = null,
    /** Preset id from [TASBIH_THEME_PRESETS]; preferred over [theme]. */
    val themePresetId: String? = null,
    /** Rolling per-day log, newest-or-oldest, at most [HISTORY_MAX_DAYS]. */
    val history: List<TasbihDayLog> = emptyList(),
    /** Prayer ids this tasbih is bound to (`fajr`, `dhuhr`, …). */
    val boundPrayerIds: List<String> = emptyList(),
    /** `prayerId -> YYYY-MM-DD` of the last completion, cleared each new day. */
    val prayerCompletions: Map<String, String> = emptyMap()
)

/** One dhikr's contribution to a day. */
data class DhikrDayCount(
    val dhikrId: String,
    val count: Int
)

/** A single day of a tasbih's rolling history. */
data class TasbihDayLog(
    val dateKey: String,
    val dhikrCounts: List<DhikrDayCount>
)

/** Editable fields of a dhikr (the add/edit sheet's result). */
data class DhikrFields(
    val arabic: String,
    val transliteration: String,
    val translation: String,
    val target: Int
)

/**
 * What the bead canvas should draw for the active dhikr.
 *
 * At most [MAX_TOP_BEADS] filled beads on top and [MAX_BOTTOM_BEADS] outline
 * beads on the bottom; the caps are exposed as the two `*AtCap` flags so the
 * renderer can show an overflow marker instead of counting past the row.
 */
data class BeadView(
    val topIds: List<Int>,
    val bottomIds: List<Int>,
    val isComplete: Boolean,
    val topAtCap: Boolean,
    val bottomAtCap: Boolean
)

/** Result of [TasbihManager.addTasbih]: the new list plus the new id. */
data class AddTasbihResult(
    val tasbihs: List<Tasbih>,
    val newId: String
)
