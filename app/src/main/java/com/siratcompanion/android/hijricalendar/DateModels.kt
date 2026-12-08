// app/src/main/java/com/siratcompanion/android/hijricalendar/DateModels.kt

package com.siratcompanion.android.hijricalendar

import java.time.LocalDate

/**
 * How an Islamic event recurs within the Hijri calendar.
 *
 * FIXED — the event falls on the same Hijri month and day every year.
 * FIRST_THURSDAY_NIGHT — the event falls on the Thursday night that
 *   precedes the first Friday of a Hijri month. The night technically
 *   belongs to the following Gregorian day, but the app displays the
 *   event against the Thursday's Gregorian date so it appears before
 *   the Friday in the calendar.
 *
 * The [value] strings match the `recurrence` field in
 * `events/islamic_events.json` and must not be renamed.
 */
enum class EventRecurrence(val value: String) {
    FIXED("fixed"),
    FIRST_THURSDAY_NIGHT("firstThursdayNight");

    companion object {
        /** Parse a JSON/persisted value; null when absent or unknown. */
        fun fromValue(value: String?): EventRecurrence? =
            entries.firstOrNull { it.value == value }
    }
}

/**
 * Which tradition an event belongs to. The [value] strings match the
 * `sect` field in `events/islamic_events.json`.
 */
enum class EventSect(val value: String) {
    UNIVERSAL("universal"),
    SUNNI("sunni"),
    SHIA("shia");

    companion object {
        /** Parse a JSON/persisted value; null when absent or unknown. */
        fun fromValue(value: String?): EventSect? =
            entries.firstOrNull { it.value == value }
    }
}

/**
 * A citation backing an Islamic event.
 *
 * [type] is `'hadith' | 'quran' | 'external'` and [role] is
 * `'primary' | 'supporting'`; they stay as strings because the UI
 * switches on the raw JSON values.
 */
data class IslamicEventSource(
    val type: String,
    val id: String? = null,
    val surah: Int? = null,
    val ayah: Int? = null,
    val display: String? = null,
    val role: String
)

data class IslamicEvent(
    val key: String,
    val name: String,
    val month: Int,
    val day: Int,
    val recurrence: EventRecurrence,
    val sect: EventSect,
    // v4.1.0 additions (optional for backward compat)
    val sources: List<IslamicEventSource> = emptyList(),
    val duas: List<String> = emptyList(),
    val recitations: List<String> = emptyList(),
    val migrationStatus: String = ""
)

data class UpcomingImportantDate(
    /** Stable identifier used for localisation — e.g. 'ashura' → event_ashura */
    val key: String,
    val name: String,
    val hijriDate: String,
    val gregorianDate: LocalDate,
    /** Calendar days from today. 0 = today, 1 = tomorrow, etc. */
    val daysUntil: Int
)
