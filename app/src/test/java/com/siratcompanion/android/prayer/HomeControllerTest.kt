package com.siratcompanion.android.prayer

import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class HomeControllerTest {
    private fun utc(y: Int, m: Int, d: Int, hour: Int) = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear(); set(y, m - 1, d, hour, 0, 0)
    }.time

    @Test fun `unset location returns no prayer snapshot`() {
        assertNull(HomeController.buildPrayersForDate(utc(2026, 6, 15, 12), 0.0, 0.0, CalculationMethod.KARACHI, AsrShadowRule.STANDARD, HighLatitudeRule.NONE, PrayerOffsetsHelper.ZERO, HomeController.DEFAULT_PRAYER_TEMPLATE))
    }

    @Test fun `prayer snapshot contains five ordered prayer ids`() {
        val snapshot = HomeController.buildPrayersForDate(utc(2026, 6, 15, 12), 24.8607, 67.0011, CalculationMethod.KARACHI, AsrShadowRule.STANDARD, HighLatitudeRule.NONE, PrayerOffsetsHelper.ZERO, HomeController.DEFAULT_PRAYER_TEMPLATE)
        assertNotNull(snapshot)
        assertEquals(listOf("fajr", "dhuhr", "asr", "maghrib", "isha"), snapshot!!.prayers.map { it.id })
        assertTrue(snapshot.prayers.all { it.time != "--:--" })
    }

    @Test fun `extra timing snapshot preserves canonical ids`() {
        val extras = HomeController.buildExtraTimings(utc(2026, 6, 15, 12), 24.8607, 67.0011, CalculationMethod.KARACHI, AsrShadowRule.STANDARD, HighLatitudeRule.NONE, PrayerOffsetsHelper.ZERO, HomeController.DEFAULT_EXTRA_TIMINGS)
        assertEquals(listOf("imsak", "sunrise", "sunset", "firstThird", "midnight", "lastThird"), extras.map { it.id })
        assertTrue(extras.all { it.time != "--:--" })
    }

    @Test fun `next event is produced for a valid location`() {
        val next = HomeController.computeNextEvent(utc(2026, 6, 15, 0), 24.8607, 67.0011, CalculationMethod.KARACHI, AsrShadowRule.STANDARD, HighLatitudeRule.NONE, PrayerOffsetsHelper.ZERO)
        assertNotNull(next)
        assertTrue(next!!.name.isNotBlank())
        assertTrue(next.time.contains(":"))
    }
}
