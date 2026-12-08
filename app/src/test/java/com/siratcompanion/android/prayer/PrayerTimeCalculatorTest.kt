package com.siratcompanion.android.prayer

import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class PrayerTimeCalculatorTest {
    private fun dateUtc(y: Int, m: Int, d: Int) = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear(); set(y, m - 1, d, 12, 0, 0)
    }.time

    @Test fun `window fields map to their governing boundaries`() {
        val times = PrayerTimeCalculator.calculate(dateUtc(2026, 6, 15), 24.8607, 67.0011, 5.0, CalculationMethod.KARACHI)
        assertEquals(times.sunrise, times.fajrPreferredUntil)
        assertEquals(times.asr, times.dhuhrPreferredUntil)
        assertEquals(times.maghrib, times.asrPreferredUntil)
        assertEquals(times.isha, times.maghribPreferredUntil)
        assertEquals(times.midnight, times.ishaPreferredUntil)
        assertEquals(times.sunrise, times.fajrValidUntil)
        assertEquals(times.maghrib, times.dhuhrValidUntil)
        assertEquals(times.maghrib, times.asrValidUntil)
        assertEquals(times.isha, times.maghribValidUntil)
        assertEquals(times.midnight, times.ishaValidUntilMidnight)
    }

    @Test fun `preferred and valid helper aliases include Jummah`() {
        val times = PrayerTimeCalculator.calculate(dateUtc(2026, 6, 19), 24.8607, 67.0011, 5.0, CalculationMethod.KARACHI)
        assertEquals(times.dhuhrPreferredUntil, PrayerTimeCalculator.getPreferredPrayerWindowEnd("Jummah", times))
        assertEquals(times.dhuhrValidUntil, PrayerTimeCalculator.getPrayerWindowEnd("jumuah", times))
        assertEquals(times.ishaValidUntilFajr, PrayerTimeCalculator.getPrayerWindowEnd("Isha", times, PrayerValidityPolicy.EXTENDED_TO_FAJR))
    }

    @Test fun `standard and Jafari midnight produce ordered night divisions`() {
        val base = dateUtc(2026, 6, 15)
        val standard = PrayerTimeCalculator.calculate(base, 24.8607, 67.0011, 5.0, CalculationMethod.KARACHI)
        val jafari = PrayerTimeCalculator.calculate(base, 24.8607, 67.0011, 5.0, CalculationMethod.JAFARI)
        for (times in listOf(standard, jafari)) {
            val maghrib = PrayerTimeCalculator.timeToMinutes(times.maghrib)
            fun afterMaghrib(value: String): Int {
                val m = PrayerTimeCalculator.timeToMinutes(value)
                return if (m < maghrib) m + 1440 else m
            }
            assertTrue(afterMaghrib(times.firstThird) > maghrib)
            assertTrue(afterMaghrib(times.midnight) > afterMaghrib(times.firstThird))
            assertTrue(afterMaghrib(times.lastThird) > afterMaghrib(times.midnight))
        }
        assertNotEquals(standard.midnight, jafari.midnight)
    }

    @Test fun `time parsing handles noon midnight and 24 hour values`() {
        assertEquals(0, PrayerTimeCalculator.timeToMinutes("12:00 AM"))
        assertEquals(720, PrayerTimeCalculator.timeToMinutes("12:00 PM"))
        assertEquals(1439, PrayerTimeCalculator.timeToMinutes("23:59"))
        assertEquals(0, PrayerTimeCalculator.timeToMinutes("--:--"))
    }
}
