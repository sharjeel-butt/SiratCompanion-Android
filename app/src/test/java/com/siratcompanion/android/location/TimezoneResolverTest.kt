package com.siratcompanion.android.location

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.util.Date

class TimezoneResolverTest {
    private val winter = Date.from(Instant.parse("2026-01-15T12:00:00Z"))
    private val summer = Date.from(Instant.parse("2026-07-15T12:00:00Z"))

    @Test fun `zero coordinates resolve to UTC`() {
        assertEquals(0.0, TimezoneResolver.effectiveOffsetForLocation(0.0, 0.0, winter), 0.0)
        assertEquals(0, TimezoneResolver.effectiveOffsetMinutesForLocation(0.0, 0.0, winter))
    }

    @Test fun `Karachi table offset is UTC plus five year round`() {
        assertEquals(5.0, TimezoneResolver.tableOffset(24.8607, 67.0011, winter), 0.001)
        assertEquals(5.0, TimezoneResolver.tableOffset(24.8607, 67.0011, summer), 0.001)
    }

    @Test fun `New York table applies northern DST`() {
        val winterOffset = TimezoneResolver.tableOffset(40.7128, -74.0060, winter)
        val summerOffset = TimezoneResolver.tableOffset(40.7128, -74.0060, summer)
        assertEquals(-5.0, winterOffset, 0.001)
        assertEquals(-4.0, summerOffset, 0.001)
    }

    @Test fun `fractional hour offsets convert to whole minutes`() {
        val hours = TimezoneResolver.tableOffset(27.7172, 85.3240, winter)
        assertEquals(5.75, hours, 0.001)
        assertEquals(345, Math.round(hours * 60.0).toInt())
    }
}
