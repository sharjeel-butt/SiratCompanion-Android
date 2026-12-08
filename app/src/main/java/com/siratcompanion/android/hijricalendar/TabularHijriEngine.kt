// app/src/main/java/com/siratcompanion/android/hijricalendar/TabularHijriEngine.kt

package com.siratcompanion.android.hijricalendar

import java.time.LocalDate

/**
 * The arithmetical (tabular / Kuwaiti) Islamic calendar.
 *
 * Intercalary scheme II with civil (Friday) epoch, as described by
 * R.H. van Gent and used by Microsoft's HijriCalendar.
 *
 * Leap years in the 30-year cycle: 2, 5, 7, 10, 13, 16, 18, 21,
 * 24, 26, 29.
 *
 * Epoch: 1 Muharram 1 AH = Friday, 16 July 622 CE (Julian).
 * The Julian Day Number of this epoch is 1948440 (at noon).
 *
 * Port note: [Math.floorDiv] replaces `Math.floor(x / y)` so the
 * negative (pre-epoch) branches keep the original floor semantics, and
 * [LocalDate] replaces the local-midnight `Date`.
 */
class TabularHijriEngine : HijriCalendarEngine {

    override val type: HijriCalendarType = HijriCalendarType.TABULAR

    override fun isLeapYear(year: Int): Boolean {
        val mod = ((year % 30) + 30) % 30
        for (y in LEAP_YEARS_IN_CYCLE) {
            if (y == mod) {
                return true
            }
        }
        return false
    }

    override fun daysInMonth(year: Int, month: Int): Int {
        // Odd months (1, 3, 5, ...) = 30 days.
        // Even months (2, 4, 6, ...) = 29 days.
        // Month 12 gets an extra day in leap years.
        if (month < 1 || month > 12) {
            return 0
        }
        if (month == 12 && isLeapYear(year)) {
            return 30
        }
        if (month % 2 == 1) {
            return 30
        }
        return 29
    }

    // ============================================================
    // CORE CONVERSION
    // ============================================================

    override fun toHijri(gregorian: LocalDate): HijriDate? {
        val jdn = gregorianToJDN(gregorian)
        if (jdn < 0) {
            return null
        }
        return jdnToHijri(jdn)
    }

    override fun toGregorian(hijri: HijriDate): LocalDate? {
        val jdn = hijriToJDN(hijri)
        if (jdn < 0) {
            return null
        }
        return jdnToGregorian(jdn)
    }

    private fun jdnToHijri(jdn: Long): HijriDate {
        val daysSinceEpoch = jdn - EPOCH_JDN

        // 30-year cycle contains 10631 days (30 × 354 + 11).
        val cycleDays = 10631L
        val cycle = Math.floorDiv(daysSinceEpoch, cycleDays)
        var dayInCycle = daysSinceEpoch - cycle * cycleDays
        if (dayInCycle < 0) {
            // Only possible before the epoch.
            dayInCycle += cycleDays
        }

        // Walk through the 30 years of the cycle to find the year.
        var yearInCycle = 1
        while (yearInCycle <= 30) {
            val yearDays = if (isLeapYearInCycle(yearInCycle)) 355L else 354L
            if (dayInCycle < yearDays) {
                break
            }
            dayInCycle -= yearDays
            yearInCycle += 1
        }

        val year = (cycle * 30L + yearInCycle).toInt()

        // Walk through the months of the year to find the month.
        var month = 1
        while (month <= 12) {
            val mDays = daysInMonth(year, month).toLong()
            if (dayInCycle < mDays) {
                break
            }
            dayInCycle -= mDays
            month += 1
        }

        val day = (dayInCycle + 1).toInt()
        return HijriDate(year, month, day)
    }

    // ============================================================
    // JULIAN DAY NUMBER
    // ============================================================

    private fun hijriToJDN(hijri: HijriDate): Long {
        val year = hijri.year
        val cycle = Math.floorDiv((year - 1).toLong(), 30L)
        val yearInCycle = ((year - 1) % 30) + 1

        var days = cycle * 10631L

        // Add the days of previous years in this cycle.
        for (y in 1 until yearInCycle) {
            days += if (isLeapYearInCycle(y)) 355L else 354L
        }

        // Add the days of previous months in this year.
        for (m in 1 until hijri.month) {
            days += daysInMonth(year, m).toLong()
        }

        days += (hijri.day - 1).toLong()
        return EPOCH_JDN + days
    }

    private fun isLeapYearInCycle(yearInCycle: Int): Boolean {
        for (y in LEAP_YEARS_IN_CYCLE) {
            if (y == yearInCycle) {
                return true
            }
        }
        return false
    }

    private companion object {
        /** JDN of 1 Muharram 1 AH (civil epoch). */
        private const val EPOCH_JDN = 1948440L

        private val LEAP_YEARS_IN_CYCLE: IntArray = intArrayOf(
            2, 5, 7, 10, 13, 16, 18, 21, 24, 26, 29
        )

        /** Gregorian date → JDN using the Fliegel–Van Flandern formula. */
        private fun gregorianToJDN(date: LocalDate): Long {
            val year = date.year.toLong()
            val month = date.monthValue.toLong()
            val day = date.dayOfMonth.toLong()

            val a = Math.floorDiv(14L - month, 12L)
            val y = year + 4800L - a
            val m = month + 12L * a - 3L

            return day +
                Math.floorDiv(153L * m + 2L, 5L) +
                365L * y +
                Math.floorDiv(y, 4L) -
                Math.floorDiv(y, 100L) +
                Math.floorDiv(y, 400L) -
                32045L
        }

        /**
         * JDN → Gregorian date.
         *
         * The original built a local-midnight `Date`; this returns the
         * calendar date. Returns null when the computed year falls outside
         * [LocalDate]'s range (unreachable from any UI path — the original
         * would have produced an Invalid Date).
         */
        private fun jdnToGregorian(jdn: Long): LocalDate? {
            val a = jdn + 32044L
            val b = Math.floorDiv(4L * a + 3L, 146097L)
            val c = a - Math.floorDiv(146097L * b, 4L)
            val d = Math.floorDiv(4L * c + 3L, 1461L)
            val e = c - Math.floorDiv(1461L * d, 4L)
            val m = Math.floorDiv(5L * e + 2L, 153L)

            val day = (e - Math.floorDiv(153L * m + 2L, 5L) + 1L).toInt()
            val month = (m + 3L - 12L * Math.floorDiv(m, 10L)).toInt()
            val year = 100L * b + d - 4800L + Math.floorDiv(m, 10L)

            if (year < LocalDate.MIN.year.toLong() || year > LocalDate.MAX.year.toLong()) {
                return null
            }
            return runCatching {
                LocalDate.of(year.toInt(), month, day)
            }.getOrNull()
        }
    }
}
