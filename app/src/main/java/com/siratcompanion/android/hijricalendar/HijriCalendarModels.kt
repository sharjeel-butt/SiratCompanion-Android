// app/src/main/java/com/siratcompanion/android/hijricalendar/HijriCalendarModels.kt

package com.siratcompanion.android.hijricalendar

import java.time.LocalDate

/** A Hijri calendar date. [month] is 1–12 and [day] is 1–30. */
data class HijriDate(
    val year: Int,
    val month: Int,
    val day: Int
)

/**
 * One cell of the calendar grid.
 *
 * Localization: [events] holds the stable `IslamicEvent.key` values
 * (`ashura`, `eid_fitr`, …), never display text. The ArkTS model told
 * callers to resolve them through `L.get('event_' + key)`; this port has
 * no localization helper, so the UI resolves each key with its own
 * i18n layer. [isFriday] and [gregorianDate] let the UI apply its own
 * weekend rules and number formatting.
 */
data class CalendarDay(
    val gregorianDate: LocalDate,
    val hijri: HijriDate,
    val isToday: Boolean,
    val isFriday: Boolean,
    /** Stable event keys for events on this Hijri day; empty when none match. */
    val events: List<String>
)
