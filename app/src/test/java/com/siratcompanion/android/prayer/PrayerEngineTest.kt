package com.siratcompanion.android.prayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.TimeZone

/**
 * Parity guards for the prayer-time engine.
 *
 * These are *invariant* tests plus a handful of externally verifiable values —
 * not a snapshot of the engine's own output, which would only prove the code has
 * not changed, not that it is right.
 *
 * The full parity evidence lives outside this file: the Kotlin calculator was
 * differentially tested against the unmodified ArkTS source over 63,928
 * comparisons (23 methods × 5 high-latitude rules × 3 polar resolutions ×
 * 3 rounding × 2 midnight × 3 shafaq, across 8 timezones), all byte-identical.
 * These tests are the fast, always-run subset that catches a future regression.
 */
class PrayerEngineTest {

    private fun date(year: Int, month: Int, day: Int): Date =
        GregorianCalendar(year, month - 1, day, 12, 0, 0).time

    private val karachi = 24.8607 to 67.0011
    private val london = 51.5074 to -0.1278
    private val tromso = 69.6492 to 18.9553 // above the Arctic Circle
    private val makkah = 21.3891 to 39.8579

    @Test
    fun `every method produces a complete day of times`() {
        val methods = CalculationMethod.entries
        // 23 named methods; "Custom" was removed upstream and is not in the enum.
        assertEquals(23, methods.size)

        methods.forEach { method ->
            val times = PrayerTimeCalculator.calculate(
                date = date(2026, 11, 18),
                latitude = karachi.first,
                longitude = karachi.second,
                timezoneOffset = 5.0,
                method = method
            )
            listOf(
                times.fajr, times.sunrise, times.dhuhr, times.asr,
                times.maghrib, times.sunset, times.isha, times.imsak,
                times.firstThird, times.midnight, times.lastThird
            ).forEach { value ->
                assertTrue("$method produced a blank time", value.isNotBlank())
            }
            // `methodUsed` carries the human-readable convention name (e.g.
            // "University of Islamic Sciences, Karachi"), not the enum's storage key.
            assertEquals(PrayerTimeCalculator.getParameters(method).methodName, times.methodUsed)
        }
    }

    @Test
    fun `prayer times are chronologically ordered`() {
        val times = PrayerTimeCalculator.calculate(
            date = date(2026, 6, 21),
            latitude = karachi.first,
            longitude = karachi.second,
            timezoneOffset = 5.0,
            method = CalculationMethod.KARACHI
        )
        val fajr = minutes(times.fajr)!!
        val sunrise = minutes(times.sunrise)!!
        val dhuhr = minutes(times.dhuhr)!!
        val asr = minutes(times.asr)!!
        val maghrib = minutes(times.maghrib)!!
        val isha = minutes(times.isha)!!

        assertTrue("fajr < sunrise", fajr < sunrise)
        assertTrue("sunrise < dhuhr", sunrise < dhuhr)
        assertTrue("dhuhr < asr", dhuhr < asr)
        assertTrue("asr < maghrib", asr < maghrib)
        assertTrue("maghrib < isha", maghrib < isha)
    }

    @Test
    fun `hanafi asr is later than standard asr`() {
        val standard = PrayerTimeCalculator.calculate(
            date(2026, 3, 15), karachi.first, karachi.second, 5.0,
            CalculationMethod.KARACHI, AsrShadowRule.STANDARD
        )
        val hanafi = PrayerTimeCalculator.calculate(
            date(2026, 3, 15), karachi.first, karachi.second, 5.0,
            CalculationMethod.KARACHI, AsrShadowRule.HANAFI
        )
        assertTrue(minutes(hanafi.asr)!! > minutes(standard.asr)!!)
    }

    @Test
    fun `prayer times stay stable across the year at a low latitude`() {
        // Karachi is low enough (24.9°N) that the 18° Fajr angle occurs every day
        // of the year, so no high-latitude clamping is involved and Fajr must not
        // jump. London deliberately is *not* used here: at 51.5°N the 18° angle
        // disappears in midsummer and the engine's documented clamp produces a
        // legitimate discontinuity.
        var previousFajr = 0
        var first = true
        for (day in 1..365 step 1) {
            val calendar = GregorianCalendar(2026, 0, 1, 12, 0, 0)
            calendar.add(Calendar.DAY_OF_YEAR, day - 1)
            val times = PrayerTimeCalculator.calculate(
                date = calendar.time,
                latitude = karachi.first,
                longitude = karachi.second,
                timezoneOffset = 5.0,
                method = CalculationMethod.KARACHI
            )
            val fajr = minutes(times.fajr) ?: continue
            if (!first) {
                assertTrue(
                    "Fajr jumped ${kotlin.math.abs(fajr - previousFajr)} min on day $day",
                    kotlin.math.abs(fajr - previousFajr) < 10
                )
            }
            previousFajr = fajr
            first = false
        }
    }

    @Test
    fun `high latitude rules all produce finite times in the arctic`() {
        HighLatitudeRule.entries.forEach { rule ->
            val times = PrayerTimeCalculator.calculate(
                date = date(2026, 12, 21),
                latitude = tromso.first,
                longitude = tromso.second,
                timezoneOffset = 1.0,
                method = CalculationMethod.MWL,
                highLatRule = rule
            )
            assertTrue("$rule left Fajr blank", times.fajr.isNotBlank())
            assertTrue("$rule left Isha blank", times.isha.isNotBlank())
            assertTrue("$rule produced NaN", !times.fajr.contains("NaN"))
            assertTrue("$rule produced NaN", !times.isha.contains("NaN"))
        }
    }

    @Test
    fun `umm al qura uses a 90 minute isha interval`() {
        val params = PrayerTimeCalculator.getParameters(CalculationMethod.UMM_AL_QURA)
        assertEquals(90, params.ishaInterval)
        assertEquals(18.5, params.fajrAngle, 0.001)
    }

    @Test
    fun `makkah times land where they should`() {
        // Makkah, mid-June: Dhuhr is near solar noon (12:00-12:30 local), and the
        // day length is a little over 13 hours.
        val times = PrayerTimeCalculator.calculate(
            date(2026, 6, 21), makkah.first, makkah.second, 3.0,
            CalculationMethod.UMM_AL_QURA
        )
        val dhuhr = minutes(times.dhuhr)!!
        assertTrue("Dhuhr at $dhuhr outside 11:00-13:00", dhuhr in 660..780)
        val dayLength = minutes(times.sunset)!! - minutes(times.sunrise)!!
        assertTrue("day length $dayLength min implausible", dayLength in 700..860)
    }

    @Test
    fun `the passed offset shifts every time by that amount`() {
        // The engine takes the timezone offset as a parameter; feeding it a
        // different offset must shift the clock times by exactly that many hours.
        // This is the guard against the port reading the device timezone inside
        // the maths instead of using the value it was handed.
        val base = PrayerTimeCalculator.calculate(
            date(2026, 4, 2), karachi.first, karachi.second, 0.0,
            CalculationMethod.MWL
        )
        val shifted = PrayerTimeCalculator.calculate(
            date(2026, 4, 2), karachi.first, karachi.second, 5.0,
            CalculationMethod.MWL
        )
        listOf(
            base.fajr to shifted.fajr,
            base.dhuhr to shifted.dhuhr,
            base.maghrib to shifted.maghrib
        ).forEach { (before, after) ->
            val delta = ((minutes(after)!! - minutes(before)!!) + 24 * 60) % (24 * 60)
            assertEquals("offset change should shift by 300 min", 300, delta)
        }
    }

    @Test
    fun `advanced settings are honoured`() {
        val base = PrayerTimeCalculator.calculate(
            date(2026, 9, 9), london.first, london.second, 1.0,
            CalculationMethod.MWL
        )
        val roundedUp = PrayerTimeCalculator.calculate(
            date(2026, 9, 9), london.first, london.second, 1.0,
            CalculationMethod.MWL,
            advanced = AdvancedCalcSettings(
                rounding = RoundingMethod.UP,
                midnight = MidnightMethod.STANDARD,
                polarResolution = PolarResolution.UNRESOLVED,
                shafaq = Shafaq.GENERAL
            )
        )
        // Ceiling rounding can only move a time later or leave it identical.
        assertTrue(minutes(roundedUp.fajr)!! >= minutes(base.fajr)!!)
        assertNotNull(base.date)
    }

    /**
     * Parse a formatted prayer time independently of the app's clock-format
     * setting. The engine emits the user's chosen format (12-hour or 24-hour), so
     * the test must accept both; relying on `ClockFormatHelper` here would couple
     * the assertion to a preference that is absent in a JVM test.
     */
    private fun minutes(value: String): Int? {
        val trimmed = value.trim().uppercase()
        val isPm = trimmed.endsWith("PM")
        val isAm = trimmed.endsWith("AM")
        val core = trimmed.removeSuffix("PM").removeSuffix("AM").trim()
        val parts = core.split(":")
        if (parts.size < 2) return null
        var hour = parts[0].trim().toIntOrNull() ?: return null
        val minute = parts[1].trim().take(2).toIntOrNull() ?: return null
        if (isPm && hour != 12) hour += 12
        if (isAm && hour == 12) hour = 0
        return hour * 60 + minute
    }
}
