// app/src/main/java/com/siratcompanion/android/hijricalendar/HijriCalendarEngine.kt

package com.siratcompanion.android.hijricalendar

import java.time.LocalDate

/**
 * A Hijri calendar engine converts between Gregorian dates and
 * Hijri (year, month, day) triples. Implementations must be pure
 * — no state, no side effects, safe to call from any thread.
 *
 * Port note: the ArkTS `Date` values are represented by
 * [java.time.LocalDate]. Every conversion in the original read only
 * `getFullYear()` / `getMonth()` / `getDate()` and returned a date at
 * local midnight, so a timezone-free calendar date is an exact
 * replacement — and it keeps this module JVM-testable.
 */
interface HijriCalendarEngine {
    /** Engine identifier. */
    val type: HijriCalendarType

    /**
     * Convert a Gregorian date to a Hijri date.
     * Returns null if the date is outside the engine's valid range.
     */
    fun toHijri(gregorian: LocalDate): HijriDate?

    /**
     * Convert a Hijri date to a Gregorian date.
     * Returns null if the date is outside the engine's valid range.
     */
    fun toGregorian(hijri: HijriDate): LocalDate?

    /** Number of days in a Hijri month. */
    fun daysInMonth(year: Int, month: Int): Int

    /** True when the Hijri year is a leap year (has 355 days). */
    fun isLeapYear(year: Int): Boolean
}


