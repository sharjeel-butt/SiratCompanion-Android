// app/src/main/java/com/siratcompanion/android/hijricalendar/CustomEventModels.kt

package com.siratcompanion.android.hijricalendar

/**
 * Models for user-created calendar events, ported 1:1 from
 * `hijricalendar/CustomEventModels.ets`.
 *
 * These shapes are serialized straight to preferences under `custom_events`,
 * so every field name and every enum string below is a persisted contract.
 * A backup written by the HarmonyOS build must parse here unchanged.
 *
 * ## Type mapping
 *
 * The ArkTS `inputType?: 'hijri' | 'gregorian'` literal union stays a plain
 * `String` (the value is only ever compared against those two literals and is
 * persisted verbatim), while `recurrence?: RecurrenceType` — a real enum in
 * ArkTS — becomes [RecurrenceType]. `gregorianDayOfWeek` is `number | undefined`
 * in ArkTS and therefore `Int?` here; `-1`/absent both mean "not a weekly
 * event", and only a real value is ever written.
 */

/** How a custom event repeats. Persisted as the [value] string. */
enum class RecurrenceType(val value: String) {
    NONE("none"),
    YEARLY("yearly"),
    MONTHLY("monthly"),
    WEEKLY("weekly");

    companion object {
        /** Parse a persisted/JSON value; null when absent or unknown. */
        fun fromValue(value: String?): RecurrenceType? =
            entries.firstOrNull { it.value == value }
    }
}

/**
 * One user-created event.
 *
 * @param hijriYear exact Hijri year for one-off events; `-1` for yearly
 *   repeats (the original's sentinel, also used by the load-time migration to
 *   decide between [RecurrenceType.YEARLY] and [RecurrenceType.NONE]).
 * @param inputType which calendar the user typed the date in: `hijri` or
 *   `gregorian`. Null on events created before the field existed.
 * @param recurrence how the event repeats. Null only in data written before
 *   the field existed — [CustomEventStorage.load] normalizes it.
 * @param gregorianDayOfWeek 0–6 (Sunday–Saturday) for [RecurrenceType.WEEKLY];
 *   null otherwise.
 */
data class CustomEvent(
    val id: String,
    val title: String,
    val hijriYear: Int,
    val hijriMonth: Int,
    val hijriDay: Int,
    val notificationEnabled: Boolean,
    val inputType: String? = null,
    val recurrence: RecurrenceType? = null,
    val gregorianDayOfWeek: Int? = null
)
