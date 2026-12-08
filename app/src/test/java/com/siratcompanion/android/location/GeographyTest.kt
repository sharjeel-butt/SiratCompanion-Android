package com.siratcompanion.android.location

import com.siratcompanion.android.qibla.QiblaCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar
import java.util.TimeZone

/**
 * Parity guards for the geography layer: Qibla geometry, magnetic declination and
 * — most importantly — the location-timezone resolution that prayer times depend
 * on.
 */
class GeographyTest {

    private val karachi = 24.8607 to 67.0011
    private val london = 51.5074 to -0.1278
    private val newYork = 40.7128 to -74.0060
    private val sydney = -33.8688 to 151.2093

    private fun date(year: Int, month: Int, day: Int): java.util.Date =
        GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month - 1, day, 12, 0, 0)
        }.time

    // ============================================================
    // QIBLA
    // ============================================================

    @Test
    fun `qibla bearing from known cities is in the right quadrant`() {
        // Independently verifiable: from Pakistan the Qibla is roughly WSW, from
        // London roughly SE, from New York roughly NE, from Sydney roughly WNW.
        val fromKarachi = QiblaCalculator.calculateBearing(karachi.first, karachi.second)
        val fromLondon = QiblaCalculator.calculateBearing(london.first, london.second)
        val fromNewYork = QiblaCalculator.calculateBearing(newYork.first, newYork.second)
        val fromSydney = QiblaCalculator.calculateBearing(sydney.first, sydney.second)

        assertTrue("Karachi $fromKarachi", fromKarachi in 262.0..272.0)  // ~268°, WSW
        assertTrue("London $fromLondon", fromLondon in 115.0..125.0)      // ~119°
        assertTrue("New York $fromNewYork", fromNewYork in 55.0..62.0)    // ~58°
        assertTrue("Sydney $fromSydney", fromSydney in 274.0..282.0)      // ~278°
    }

    @Test
    fun `qibla distance to Makkah is plausible`() {
        val fromKarachi = QiblaCalculator.calculateDistance(karachi.first, karachi.second)
        val fromLondon = QiblaCalculator.calculateDistance(london.first, london.second)

        // Published great-circle distances: ~2,880 km and ~4,790 km.
        assertTrue("Karachi $fromKarachi km", fromKarachi in 2_800.0..2_960.0)
        assertTrue("London $fromLondon km", fromLondon in 4_700.0..4_880.0)
    }

    @Test
    fun `bearing from Makkah itself is degenerate but finite`() {
        // 21.3891 N, 39.8579 E is the Kaaba; the bearing is undefined, so the
        // contract is "finite", not "correct".
        val bearing = QiblaCalculator.calculateBearing(21.3891, 39.8579)
        assertTrue(!bearing.isNaN() && !bearing.isInfinite())
    }

    // ============================================================
    // MAGNETIC DECLINATION
    // ============================================================
    //
    // Declination is no longer computed in app code: `Declination.degreesAt()` uses
    // Android's framework `GeomagneticField`, which is a correct WMM implementation.
    // It cannot be unit-tested on the JVM (the framework class is stubbed in unit
    // tests), so it is verified on-device.
    //
    // The app's previous WMM port (`location/WmmCalculator.kt`) is retained only for
    // parity with the HarmonyOS source and is marked @Deprecated. It is wrong by
    // 12° at London, 20° at New York and 140° at Cape Town; measurements and the
    // two defects behind them are in docs/04-PORT-STATUS.md §7.1. Nothing in the app
    // calls it any more.

    // ============================================================
    // LOCATION TIMEZONE — the correctness-critical path
    // ============================================================

    @Test
    fun `standard offsets resolve correctly`() {
        // Karachi is UTC+5 year round (no DST).
        assertEquals(5.0, TimezoneResolver.tableOffset(karachi.first, karachi.second, date(2026, 1, 15)), 0.51)
        assertEquals(5.0, TimezoneResolver.tableOffset(karachi.first, karachi.second, date(2026, 7, 15)), 0.51)
    }

    @Test
    fun `dst is applied by date for US and EU zones`() {
        // New York: EST (-5) in January, EDT (-4) in July.
        val january = TimezoneResolver.tableOffset(newYork.first, newYork.second, date(2026, 1, 15))
        val july = TimezoneResolver.tableOffset(newYork.first, newYork.second, date(2026, 7, 15))
        assertEquals(-5.0, january, 0.51)
        assertEquals(-4.0, july, 0.51)

        // London: GMT (0) in January, BST (+1) in July.
        val londonJanuary = TimezoneResolver.tableOffset(london.first, london.second, date(2026, 1, 15))
        val londonJuly = TimezoneResolver.tableOffset(london.first, london.second, date(2026, 7, 15))
        assertEquals(0.0, londonJanuary, 0.51)
        assertEquals(1.0, londonJuly, 0.51)
    }

    @Test
    fun `southern hemisphere dst is inverted`() {
        // Sydney: AEDT (+11) in January, AEST (+10) in July.
        val january = TimezoneResolver.tableOffset(sydney.first, sydney.second, date(2026, 1, 15))
        val july = TimezoneResolver.tableOffset(sydney.first, sydney.second, date(2026, 7, 15))
        assertEquals(11.0, january, 0.51)
        assertEquals(10.0, july, 0.51)
    }

    @Test
    fun `open ocean falls back to a longitude estimate`() {
        // Mid-Pacific, thousands of km from any table entry.
        val offset = TimezoneResolver.tableOffset(0.0, -140.0, date(2026, 6, 1))
        // -140° / 15 ≈ -9.33 → -9 or -10 depending on rounding.
        assertTrue("offset $offset", offset in -11.0..-8.0)
    }

    @Test
    fun `location offset does not equal the device offset for a traveller`() {
        // This is the regression guard for the port's most dangerous shortcut:
        // using the device timezone instead of the location's. The device is
        // pinned to Karachi; the location is London.
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Karachi"))
            val resolved = TimezoneResolver.tableOffset(london.first, london.second, date(2026, 1, 15))
            val device = TimeZone.getDefault().getOffset(date(2026, 1, 15).time) / 3_600_000.0
            assertEquals(0.0, resolved, 0.51)
            assertEquals(5.0, device, 0.01)
            assertTrue("resolver must not return the device offset", kotlin.math.abs(resolved - device) > 1.0)
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun `country table covers the major Muslim populations`() {
        val expected = listOf(
            30.0 to 70.0,    // Pakistan
            39.0 to 45.0,    // Turkey (approx)
            21.0 to 39.0,    // Saudi Arabia
            23.0 to 90.0,    // Bangladesh
            -6.0 to 106.0    // Indonesia
        )
        expected.forEach { (lat, lng) ->
            val zone = CountryTimezoneLookup.zoneFor(lat, lng)
            assertTrue("no country zone for $lat,$lng", zone != null)
        }
    }
}
