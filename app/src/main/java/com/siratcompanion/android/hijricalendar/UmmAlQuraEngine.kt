// app/src/main/java/com/siratcompanion/android/hijricalendar/UmmAlQuraEngine.kt

package com.siratcompanion.android.hijricalendar

import java.time.LocalDate

/**
 * The Umm al-Qura calendar of Saudi Arabia.
 *
 * Uses a pre-computed table of month lengths covering Hijri years
 * 1318–1500 AH (Gregorian 1900-04-30 through 2077-11-16 CE).
 *
 * ## Data source
 *
 * The table below is the month-length bitmask series from the .NET
 * `UmAlQuraCalendar` reference implementation, which is licensed
 * under the MIT License and is in turn derived from the official
 * KACST tables published by the Government of Saudi Arabia.
 *
 *   https://github.com/dotnet/runtime/blob/main/src/libraries/
 *     System.Private.CoreLib/src/System/Globalization/
 *     UmAlQuraCalendar.cs
 *
 * ## Bit layout
 *
 * Each 12-bit value encodes one Hijri year's month lengths:
 *
 *   bit 0  → Muharram (month 1)
 *   bit 1  → Safar    (month 2)
 *   ...
 *   bit 11 → Dhu al-Hijjah (month 12)
 *
 * A set bit means 30 days; a clear bit means 29 days.
 *
 * ## Epoch
 *
 * 1 Muharram 1318 AH = 30 April 1900 CE (Gregorian).
 * Julian Day Number: 2415140.
 *
 * ## Fallback
 *
 * Dates outside 1318–1500 AH delegate to the tabular (arithmetical)
 * engine so that conversion remains computable everywhere.
 *
 * ## Port note
 *
 * JDN arithmetic uses `Long` and [Math.floorDiv] so the original
 * `Math.floor(x / y)` expressions keep floor semantics (including
 * negative operands), and Gregorian dates are timezone-free
 * [LocalDate] values instead of local-midnight `Date` objects.
 */
class UmmAlQuraEngine : HijriCalendarEngine {

    override val type: HijriCalendarType = HijriCalendarType.UMM_AL_QURA

    // ============================================================
    // PUBLIC API
    // ============================================================

    override fun isLeapYear(year: Int): Boolean {
        if (year < MIN_YEAR || year > MAX_YEAR) {
            return fallback.isLeapYear(year)
        }
        var total = 0
        for (m in 1..12) {
            total += staticDaysInMonth(year, m)
        }
        return total == 355
    }

    override fun daysInMonth(year: Int, month: Int): Int {
        if (month < 1 || month > 12) {
            return 0
        }
        if (year < MIN_YEAR || year > MAX_YEAR) {
            return fallback.daysInMonth(year, month)
        }
        return staticDaysInMonth(year, month)
    }

    // ============================================================
    // JULIAN DAY NUMBER (integer, noon-based)
    // ============================================================

    override fun toHijri(gregorian: LocalDate): HijriDate? {
        val jdn = gregorianToJDN(gregorian)
        if (jdn < 0) {
            return null
        }

        val minJdn = EPOCH_JDN
        val maxJdn = YEAR_START_JDN[YEAR_START_JDN.size - 1]

        if (jdn < minJdn || jdn >= maxJdn) {
            return fallback.toHijri(gregorian)
        }

        // Find the year by binary-searching the pre-computed year-start JDNs.
        val yearIdx = findYearIndexForJdn(jdn)
        val year = MIN_YEAR + yearIdx

        var remaining = jdn - YEAR_START_JDN[year - MIN_YEAR]

        var month = 12
        for (m in 1..12) {
            val mDays = staticDaysInMonth(year, m).toLong()
            if (remaining < mDays) {
                month = m
                break
            }
            remaining -= mDays
        }

        val day = (remaining + 1).toInt()
        return HijriDate(year, month, day)
    }

    override fun toGregorian(hijri: HijriDate): LocalDate? {
        if (hijri.year < MIN_YEAR || hijri.year > MAX_YEAR) {
            return fallback.toGregorian(hijri)
        }
        if (hijri.month < 1 || hijri.month > 12) {
            return null
        }

        // Validate day against this month's actual length.
        val monthDays = staticDaysInMonth(hijri.year, hijri.month)
        if (hijri.day < 1 || hijri.day > monthDays) {
            return null
        }

        var jdn = YEAR_START_JDN[hijri.year - MIN_YEAR]
        for (m in 1 until hijri.month) {
            jdn += staticDaysInMonth(hijri.year, m).toLong()
        }
        jdn += (hijri.day - 1).toLong()

        return jdnToGregorian(jdn)
    }

    private companion object {
        private const val MIN_YEAR = 1318
        private const val MAX_YEAR = 1500

        /** JDN of 1 Muharram 1318 AH (30 April 1900 CE). */
        private const val EPOCH_JDN = 2415140L

        private val fallback: TabularHijriEngine = TabularHijriEngine()

        /**
         * Month-length bitmasks for Hijri years 1318–1500.
         *
         * Index 0 → year 1318 AH.
         * Index 182 → year 1500 AH.
         *
         * Values are the flags column from the .NET `UmAlQuraCalendar`
         * `rawData` table (every fourth short value, starting at index 0).
         */
        private val MONTH_LENGTH_FLAGS: IntArray = intArrayOf(
            0x02EA, 0x06E9, 0x0ED2, 0x0EA4, 0x0D4A, 0x0A96, 0x0536, 0x0AB5,
            0x0DAA, 0x0BA4, 0x0B49, 0x0A93, 0x052B, 0x0A57, 0x04B6, 0x0AB5,
            0x05AA, 0x0D55, 0x0D2A, 0x0A56, 0x04AE, 0x095D, 0x02EC, 0x06D5,
            0x06AA, 0x0555, 0x04AB, 0x095B, 0x02BA, 0x0575, 0x0BB2, 0x0764,
            0x0749, 0x0655, 0x02AB, 0x055B, 0x0ADA, 0x06D4, 0x0EC9, 0x0D92,
            0x0D25, 0x0A4D, 0x02AD, 0x056D, 0x0B6A, 0x0B52, 0x0AA5, 0x0A4B,
            0x0497, 0x0937, 0x02B6, 0x0575, 0x0D6A, 0x0D52, 0x0A96, 0x092D,
            0x025D, 0x04DD, 0x0ADA, 0x05D4, 0x0DA9, 0x0D52, 0x0AAA, 0x04D6,
            0x09B6, 0x0374, 0x0769, 0x0752, 0x06A5, 0x054B, 0x0AAB, 0x055A,
            0x0AD5, 0x0DD2, 0x0DA4, 0x0D49, 0x0A95, 0x052D, 0x0A5D, 0x055A,
            0x0AD5, 0x06AA, 0x0695, 0x052B, 0x0A57, 0x04AE, 0x0976, 0x056C,
            0x0B55, 0x0AAA, 0x0A55, 0x04AD, 0x095D, 0x02DA, 0x05D9, 0x0DB2,
            0x0BA4, 0x0B4A, 0x0A55, 0x02B5, 0x0575, 0x0B6A, 0x0BD2, 0x0BC4,
            0x0B89, 0x0A95, 0x052D, 0x05AD, 0x0B6A, 0x06D4, 0x0DC9, 0x0D92,
            0x0AA6, 0x0956, 0x02AE, 0x056D, 0x036A, 0x0B55, 0x0AAA, 0x094D,
            0x049D, 0x095D, 0x02BA, 0x05B5, 0x05AA, 0x0D55, 0x0A9A, 0x092E,
            0x026E, 0x055D, 0x0ADA, 0x06D4, 0x06A5, 0x054B, 0x0A97, 0x054E,
            0x0AAE, 0x05AC, 0x0BA9, 0x0D92, 0x0B25, 0x064B, 0x0CAB, 0x055A,
            0x0B55, 0x06D2, 0x0EA5, 0x0E4A, 0x0A95, 0x052D, 0x0AAD, 0x036C,
            0x0759, 0x06D2, 0x0695, 0x052D, 0x0A5B, 0x04BA, 0x09BA, 0x03B4,
            0x0B69, 0x0B52, 0x0AA6, 0x04B6, 0x096D, 0x02EC, 0x06D9, 0x0EB2,
            0x0D54, 0x0D2A, 0x0A56, 0x04AE, 0x096D, 0x0D6A, 0x0B54, 0x0B29,
            0x0A93, 0x052B, 0x0A57, 0x0536, 0x0AB5, 0x06AA, 0x0E93
        )

        /**
         * Pre-computed JDN for the first day of each Hijri year in range,
         * plus one extra entry for the day after the last year ends.
         * `YEAR_START_JDN[y - MIN_YEAR]` = JDN of 1 Muharram of year y.
         */
        private val YEAR_START_JDN: LongArray = initYearStarts()

        /**
         * Binary-search `YEAR_START_JDN` for the year index whose start
         * is <= jdn and whose *next* year's start is > jdn. Returns the
         * 0-based index; caller adds `MIN_YEAR`.
         */
        private fun findYearIndexForJdn(jdn: Long): Int {
            val arr = YEAR_START_JDN
            var lo = 0
            var hi = arr.size - 2 // last valid year index
            while (lo <= hi) {
                val mid = (lo + hi) / 2
                if (arr[mid] <= jdn) {
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            return hi
        }

        private fun staticDaysInMonth(year: Int, month: Int): Int {
            val flags = MONTH_LENGTH_FLAGS[year - MIN_YEAR]
            val bitIndex = month - 1
            val isThirty = ((flags ushr bitIndex) and 1) == 1
            return if (isThirty) 30 else 29
        }

        private fun initYearStarts(): LongArray {
            val out = LongArray(MAX_YEAR - MIN_YEAR + 2)
            var jdn = EPOCH_JDN
            out[0] = jdn
            var index = 1
            for (y in MIN_YEAR..MAX_YEAR) {
                var yearDays = 0
                for (m in 1..12) {
                    yearDays += staticDaysInMonth(y, m)
                }
                jdn += yearDays.toLong()
                out[index] = jdn
                index++
            }
            return out
        }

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
