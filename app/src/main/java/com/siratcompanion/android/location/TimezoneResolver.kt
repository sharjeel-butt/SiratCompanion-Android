package com.siratcompanion.android.location

import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/**
 * Location-timezone resolution, ported 1:1 from `location/TimezoneResolver.ets`.
 *
 * ## Why this exists (documented core behaviour)
 *
 * Prayer times are computed for the **location's** timezone, not the device's. This
 * object is the single source of that offset: it answers "what UTC offset, in hours,
 * applies at (lat, lng) on (date)?" — including the DST phase of that date.
 *
 * ## Resolution ladder (kept in this exact order)
 *
 *  1. `(0, 0)` — the "location not set" sentinel — resolves to UTC+0.
 *  2. **Nearest city within 200 km** (`OfflineCityLookup.nearestCityForTimezone`):
 *     the city's `standardOffsetMinutes` plus its per-date DST shift.
 *  3. **Country bounding box** (`CountryTimezoneLookup.zoneFor`): the country's
 *     standard offset in hours plus its per-date DST shift.
 *  4. **Longitude estimate** — `round(lng / 15)` — the last resort, applied at sea
 *     and in the handful of regions no box covers.
 *
 * A device-offset *snap* then runs on top: when the device's own offset is within
 * 15 minutes of the resolved offset, the device's exact value (DST-aware, and correct
 * at the hour granularity the OS knows about) is used instead. This preserves the
 * original's behaviour of preferring the OS's clock rule when it agrees with the
 * geographic estimate, and never overriding it when it disagrees by more than a
 * quarter hour — e.g. a user in Karachi with a phone still set to London stays on
 * Karachi time.
 *
 * ## Units
 *
 * [effectiveOffsetForLocation] returns **fractional hours** exactly like the ArkTS
 * original, so [tableOffset] and the DST rules read the same. The Android prayer-time
 * caller should normally use [effectiveOffsetMinutesForLocation], which returns whole
 * minutes (the unit `PrayerTimeCalculator` needs) after a single `round()`.
 */
object TimezoneResolver {

    private const val MS_PER_DAY = 86_400_000L

    /**
     * Effective UTC offset for a location on a given date, in fractional hours
     * (e.g. `5.75` for Nepal, `-3.5` for Newfoundland, `5.5` for India in summer).
     *
     * Ported verbatim from `TimezoneResolver.effectiveOffsetForLocation`.
     */
    fun effectiveOffsetForLocation(latitude: Double, longitude: Double, date: Date): Double {
        if (latitude == 0.0 && longitude == 0.0) {
            return 0.0
        }

        val deviceOffset = TimeZone.getDefault().getOffset(date.time) / 3_600_000.0
        val locationOffset = tableOffset(latitude, longitude, date)

        val useDevice = Math.abs(deviceOffset - locationOffset) <= 0.25
        return if (useDevice) deviceOffset else locationOffset
    }

    /**
     * Same as [effectiveOffsetForLocation] but in whole **minutes** east of UTC.
     *
     * This is the call the prayer-time code should make:
     * `effectiveOffsetMinutesForLocation(lat, lng, date) / 60.0` is the hour offset
     * handed to `PrayerTimeCalculator`. Rounding happens once, here, so a caller can
     * never accumulate a drift from repeated fractional-hour arithmetic.
     */
    fun effectiveOffsetMinutesForLocation(latitude: Double, longitude: Double, date: Date): Int =
        Math.round(effectiveOffsetForLocation(latitude, longitude, date) * 60.0).toInt()

    /** [effectiveOffsetForLocation] with a [java.time.Instant] instead of a [Date]. */
    fun effectiveOffsetForLocation(latitude: Double, longitude: Double, instant: Instant): Double =
        effectiveOffsetForLocation(latitude, longitude, Date.from(instant))

    /** [effectiveOffsetMinutesForLocation] with a [java.time.Instant] instead of a [Date]. */
    fun effectiveOffsetMinutesForLocation(latitude: Double, longitude: Double, instant: Instant): Int =
        effectiveOffsetMinutesForLocation(latitude, longitude, Date.from(instant))

    /**
     * Table-only resolution in fractional hours: nearest city → country box →
     * longitude estimate. Exposed because the original exposes it and because tests
     * need to bypass the device-offset snap.
     */
    fun tableOffset(latitude: Double, longitude: Double, date: Date): Double {
        val city = OfflineCityLookup.nearestCityForTimezone(latitude, longitude)

        if (city != null) {
            val baseHours = city.standardOffsetMinutes / 60.0
            val dstHours = getDstOffsetMinutes(city.dstRule, date) / 60.0
            return baseHours + dstHours
        }

        // Fallback to the country table (still in float hours, matching the original,
        // as the city JSON replaces this table for ~99% of cases).
        val country = CountryTimezoneLookup.zoneFor(latitude, longitude)
        if (country != null) {
            val dstHours = getDstOffsetMinutes(country.dstRule, date) / 60.0
            return country.standardOffset + dstHours
        }

        return Math.round(longitude / 15).toDouble()
    }

    // ============================================================
    // DST DISPATCH
    // ============================================================

    private fun getDstOffsetMinutes(rule: DstRule, date: Date): Int {
        val year = utcYear(date)
        return when (rule) {
            DstRule.US, DstRule.EU -> if (isNorthernDst(date, year)) 60 else 0
            DstRule.CHILE -> if (isSouthernDst(DstRule.CHILE, date, year)) 60 else 0
            // Note: CHILE is southern hemisphere, see isSouthernDst below.
            DstRule.AU, DstRule.NZ -> if (isSouthernDst(rule, date, year)) 60 else 0
            DstRule.EGYPT -> if (isEgyptDst(date, year)) 60 else 0
            DstRule.PALESTINE -> if (isPalestineDst(date, year)) 60 else 0
            DstRule.MOROCCO -> if (isMoroccoRamadan(date)) -60 else 0 // Negative DST shift
            DstRule.LORD_HOWE -> if (isSouthernDst(DstRule.AU, date, year)) 30 else 0 // 30 min shift
            DstRule.NONE -> 0
        }
    }

    // ============================================================
    // DST LOGIC IMPLEMENTATIONS
    // ============================================================

    /** US and EU: 2nd Sunday of March → 1st Sunday of November, evaluated in UTC. */
    private fun isNorthernDst(date: Date, year: Int): Boolean {
        val start = nthSunday(year, 3, 2) // 2nd Sun March
        val end = nthSunday(year, 11, 1) // 1st Sun Nov
        val t = date.time
        return t >= start && t < end
    }

    /**
     * DST detection for Southern Hemisphere regions.
     *
     * Hemisphere summer runs roughly September → April, with the exact DST boundaries
     * varying by country:
     *
     *   NZ          : last Sunday of September → first Sunday of April
     *   AU / Lord H.: first Sunday of October → first Sunday of April
     *   Chile       : first Sunday of September → first Sunday of April
     *                 (approximation; Chile's real rule tracks a Saturday-night
     *                 transition, but the ±1-day difference is immaterial for prayer
     *                 times.)
     *
     * `monthValue` is 1-indexed, matching the original's `monthNum`, whose comment
     * records the bug that a 0-indexed comparison silently skipped the start month.
     */
    private fun isSouthernDst(rule: DstRule, date: Date, year: Int): Boolean {
        val monthNum = utcMonth(date) + 1 // 1-indexed, matching startMonth below
        val t = date.time

        // Jan / Feb / Mar — always DST in the Southern Hemisphere.
        if (monthNum in 1..3) {
            return true
        }

        // April — DST ends on the first Sunday of April.
        if (monthNum == 4) {
            val end = nthSunday(year, 4, 1)
            return t < end
        }

        // May / Jun / Jul / Aug — never DST in the Southern Hemisphere.
        if (monthNum in 5..8) {
            return false
        }

        // Sep / Oct / Nov / Dec — DST from the region's start date.
        val start = when (rule) {
            DstRule.NZ -> lastWeekdayOfMonth(year, 9, 0) // last Sunday of Sept
            DstRule.CHILE -> nthSunday(year, 9, 1) // first Sunday of Sept (approx.)
            else -> nthSunday(year, 10, 1) // Australia, Lord Howe: first Sunday of Oct
        }
        return t >= start
    }

    /** Egypt: last Friday of April → (last Thursday of October + 1 day). */
    private fun isEgyptDst(date: Date, year: Int): Boolean {
        val start = lastWeekdayOfMonth(year, 4, 5)
        val lastThu = lastWeekdayOfMonth(year, 10, 4)
        val end = lastThu + MS_PER_DAY
        val t = date.time
        return t >= start && t < end
    }

    /**
     * Palestine: approximation, last Friday of March → last Friday of October.
     * (Official dates vary annually; this matches ~95% of years.)
     */
    private fun isPalestineDst(date: Date, year: Int): Boolean {
        val start = lastWeekdayOfMonth(year, 3, 5)
        val end = lastWeekdayOfMonth(year, 10, 5)
        val t = date.time
        return t >= start && t < end
    }

    /**
     * Morocco: standard is UTC+1, but it drops to UTC+0 during Ramadan.
     *
     * The original asks the app's Hijri engine for the month of the (Hijri-offset
     * adjusted) date and tests for month 9. The Hijri slice is ported separately, so
     * this object instead runs the same **tabular (Kuwaiti) arithmetic** the app uses as
     * its `TabularHijriEngine` — same epoch (JDN 1948440), same 30-year leap cycle, same
     * 10631-day cycle — over the same locally-shifted date. Any failure yields `false`,
     * matching the original's `catch` arm.
     */
    private fun isMoroccoRamadan(date: Date): Boolean {
        return try {
            var offsetDays = 0
            val stored = PreferencesHelper.getNumber(StorageKeys.HIJRI_OFFSET, Float.NaN)
            if (!stored.isNaN()) {
                offsetDays = stored.toInt()
            }
            val shifted = Calendar.getInstance()
            shifted.timeInMillis = date.time
            shifted.add(Calendar.DAY_OF_MONTH, offsetDays)
            val month = tabularHijriMonth(shifted.timeInMillis)
            month == 9
        } catch (e: Exception) {
            false
        }
    }

    // ============================================================
    // CALENDAR ARITHMETIC
    // ============================================================

    /** Last occurrence of `weekday` (JS `getUTCDay()` numbering: 0 = Sunday) in a month. */
    private fun lastWeekdayOfMonth(year: Int, month: Int, weekday: Int): Long {
        val last = LocalDate.of(year, month, 1).plusMonths(1).minusDays(1)
        val lastDow = last.dayOfWeek.value % 7 // Monday=1 … Sunday=7 → Sunday=0
        var delta = lastDow - weekday
        if (delta < 0) {
            delta += 7
        }
        return utcMillis(last.minusDays(delta.toLong()))
    }

    /** The `n`-th Sunday of a 1-indexed month, evaluated at UTC midnight. */
    private fun nthSunday(year: Int, month: Int, n: Int): Long {
        val first = LocalDate.of(year, month, 1)
        val dow = first.dayOfWeek.value % 7 // JS getUTCDay(): Sunday = 0
        val day = 1 + (7 - dow) % 7 + (n - 1) * 7
        return utcMillis(LocalDate.of(year, month, day))
    }

    private fun utcMillis(date: LocalDate): Long =
        date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private fun utcYear(date: Date): Int =
        Instant.ofEpochMilli(date.time).atZone(ZoneOffset.UTC).year

    /** 0-indexed UTC month (January = 0), mirroring `getUTCMonth()`. */
    private fun utcMonth(date: Date): Int =
        Instant.ofEpochMilli(date.time).atZone(ZoneOffset.UTC).monthValue - 1

    // ---- Tabular Hijri (Kuwaiti, civil epoch) — see isMoroccoRamadan ----

    private const val HIJRI_EPOCH_JDN = 1948440
    private const val HIJRI_CYCLE_DAYS = 10631

    private val HIJRI_LEAP_YEARS_IN_CYCLE = intArrayOf(
        2, 5, 7, 10, 13, 16, 18, 21, 24, 26, 29
    )

    /** Hijri month (1–12) of a local-time instant, using the tabular calendar. */
    private fun tabularHijriMonth(millis: Long): Int {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        val jdn = gregorianToJdn(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )

        val daysSinceEpoch = jdn - HIJRI_EPOCH_JDN
        val cycle = Math.floorDiv(daysSinceEpoch, HIJRI_CYCLE_DAYS)
        var dayInCycle = daysSinceEpoch - cycle * HIJRI_CYCLE_DAYS
        if (dayInCycle < 0) {
            // Only possible before the epoch.
            dayInCycle += HIJRI_CYCLE_DAYS
        }

        // Walk the 30 years of the cycle to find the year.
        var yearInCycle = 1
        while (yearInCycle <= 30) {
            val yearDays = if (isHijriLeapYearInCycle(yearInCycle)) 355 else 354
            if (dayInCycle < yearDays) {
                break
            }
            dayInCycle -= yearDays
            yearInCycle += 1
        }

        val year = cycle * 30 + yearInCycle

        // Walk the months of the year to find the month.
        var month = 1
        while (month <= 12) {
            val monthDays = hijriDaysInMonth(year, month)
            if (dayInCycle < monthDays) {
                break
            }
            dayInCycle -= monthDays
            month += 1
        }
        return month
    }

    /** Gregorian → JDN (Fliegel–Van Flandern), identical to the ArkTS engine. */
    private fun gregorianToJdn(year: Int, month: Int, day: Int): Int {
        val a = (14 - month) / 12
        val y = year + 4800 - a
        val m = month + 12 * a - 3
        return day +
            (153 * m + 2) / 5 +
            365 * y +
            y / 4 -
            y / 100 +
            y / 400 -
            32045
    }

    private fun isHijriLeapYearInCycle(yearInCycle: Int): Boolean =
        HIJRI_LEAP_YEARS_IN_CYCLE.contains(yearInCycle)

    private fun isHijriLeapYear(year: Int): Boolean {
        val mod = ((year % 30) + 30) % 30
        return HIJRI_LEAP_YEARS_IN_CYCLE.contains(mod)
    }

    private fun hijriDaysInMonth(year: Int, month: Int): Int {
        // Odd months (1, 3, 5, …) = 30 days; even months = 29; month 12 gains a day
        // in leap years.
        if (month < 1 || month > 12) return 0
        if (month == 12 && isHijriLeapYear(year)) return 30
        return if (month % 2 == 1) 30 else 29
    }
}
