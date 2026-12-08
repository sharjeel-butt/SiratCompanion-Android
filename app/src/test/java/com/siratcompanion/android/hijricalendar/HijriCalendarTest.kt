package com.siratcompanion.android.hijricalendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Parity guards for both Hijri conversion engines.
 *
 * The reference dates below were verified against the ArkTS sources directly:
 * the Umm al-Qura table is the KACST month-length bitmask table, and the tabular
 * engine reproduces the arithmetical (Kuwaiti) rule. Each assertion is a fact
 * about the calendar, not a snapshot of this implementation.
 */
class HijriCalendarTest {

    private val ummAlQura = UmmAlQuraEngine()
    private val tabular = TabularHijriEngine()

    @Test
    fun `umm al qura known conversions`() {
        // First day the KACST table covers.
        assertEquals(HijriDate(1318, 1, 1), ummAlQura.toHijri(LocalDate.of(1900, 4, 30)))
        // A modern date.
        assertEquals(HijriDate(1448, 6, 8), ummAlQura.toHijri(LocalDate.of(2026, 11, 18)))
        // Round trip an Islamic new year.
        assertEquals(LocalDate.of(2025, 6, 26), ummAlQura.toGregorian(HijriDate(1447, 1, 1)))
        assertEquals(LocalDate.of(2026, 8, 25), ummAlQura.toGregorian(HijriDate(1448, 3, 12)))
    }

    @Test
    fun `umm al qura month lengths for a known year`() {
        val expected = listOf(29, 30, 29, 30, 30, 29, 30, 30, 29, 30, 29, 30)
        val actual = (1..12).map { ummAlQura.daysInMonth(1448, it) }
        assertEquals(expected, actual)
    }

    @Test
    fun `tabular epoch is the Hijri epoch`() {
        // 1 Muharram 1 AH = 19 July 622 CE (Julian), 16 July in the proleptic
        // Gregorian used by java.time.
        val epoch = tabular.toGregorian(HijriDate(1, 1, 1))
        assertNotNull(epoch)
        assertEquals(LocalDate.of(622, 7, 19), epoch)
    }

    @Test
    fun `both engines round trip over two centuries`() {
        listOf(ummAlQura, tabular).forEach { engine ->
            var date = LocalDate.of(1900, 1, 1)
            val end = LocalDate.of(2099, 12, 31)
            var checked = 0
            while (date.isBefore(end)) {
                val hijri = engine.toHijri(date)
                assertNotNull("${engine.type} returned null for $date", hijri)
                if (hijri != null) {
                    val back = engine.toGregorian(hijri)
                    assertEquals("${engine.type} round trip failed at $date", date, back)
                }
                date = date.plusDays(17)
                checked++
            }
            assertTrue("only $checked samples checked", checked > 4_000)
        }
    }

    @Test
    fun `tabular is deterministic for month lengths`() {
        // The arithmetical rule alternates 30/29, with a leap day in month 12 of
        // the leap years of the 30-year cycle.
        val leapYears = (1400..1430).filter { tabular.isLeapYear(it) }
        assertTrue("should find ~11 leap years in 31", leapYears.size in 9..12)

        val month12 = tabular.daysInMonth(1447, 12)
        assertEquals(if (tabular.isLeapYear(1447)) 30 else 29, month12)
    }

    @Test
    fun `month grid has leading and trailing padding`() {
        val days = HijriCalendarHelper.buildMonthDays(
            year = 1448,
            month = 6,
            offsetDays = 0,
            anchor = LocalDate.of(2026, 11, 18),
            engine = ummAlQura
        )
        assertEquals(29, days.size)
        assertEquals(LocalDate.of(2026, 11, 11), days.first().gregorianDate)
        assertEquals(LocalDate.of(2026, 12, 9), days.last().gregorianDate)

        val weeks = HijriCalendarHelper.buildPaddedWeeks(days)
        assertTrue("grid must be whole weeks", weeks.all { it.size == 7 })
        assertEquals(29, weeks.sumOf { week -> week.count { it != null } })
    }

    @Test
    fun `offset shifts the conversion by whole days`() {
        val baseDate = LocalDate.of(2026, 11, 18)
        val base = HijriCalendarHelper.getHijriDate(baseDate, 0, ummAlQura)
        // A positive offset means "treat today as one day later in the Hijri calendar".
        assertEquals(
            HijriCalendarHelper.getHijriDate(baseDate.plusDays(1), 0, ummAlQura),
            HijriCalendarHelper.getHijriDate(baseDate, 1, ummAlQura)
        )
        assertEquals(
            HijriCalendarHelper.getHijriDate(baseDate.minusDays(1), 0, ummAlQura),
            HijriCalendarHelper.getHijriDate(baseDate, -1, ummAlQura)
        )
        assertEquals(1448, base.year)
        assertEquals(6, base.month)
    }

    @Test
    fun `offset stepping is clamped to three days`() {
        assertEquals(3, stepHijriOffset(2, 1))
        assertEquals(3, stepHijriOffset(3, 1))
        assertEquals(-3, stepHijriOffset(-2, -1))
        assertEquals(0, stepHijriOffset(0, 0))
        assertEquals(MAX_HIJRI_OFFSET, 3)
    }

    @Test
    fun `month names cover all twelve months`() {
        assertEquals(12, HIJRI_MONTH_NAMES.size)
        assertEquals("Muharram", HIJRI_MONTH_NAMES[0])
        assertEquals("Ramadan", HIJRI_MONTH_NAMES[8])
        assertEquals("Dhu al-Hijjah", HIJRI_MONTH_NAMES[11])
        assertEquals(12, (1..12).map { HijriCalendarHelper.monthName(it) }.distinct().size)
    }

    @Test
    fun `month shifting rolls over years in both directions`() {
        assertEquals(HijriDate(1449, 1, 1), HijriCalendarHelper.shiftMonth(1448, 12, 1))
        assertEquals(HijriDate(1447, 12, 1), HijriCalendarHelper.shiftMonth(1448, 1, -1))
    }

    @Test
    fun `dates before the table fall back rather than failing silently`() {
        // The Umm al-Qura table starts in 1900; the engine is documented to fall
        // back to the arithmetical rule instead of returning null, so the contract
        // is "a plausible Hijri date", not "null".
        val ancient = ummAlQura.toHijri(LocalDate.of(1850, 1, 1))
        assertNotNull(ancient)
        assertTrue("year ${ancient?.year}", ancient!!.year in 1260..1280)
    }
}
