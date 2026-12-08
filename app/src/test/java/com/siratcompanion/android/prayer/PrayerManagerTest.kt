package com.siratcompanion.android.prayer

import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class PrayerManagerTest {
    @Test fun `offset wraps across midnight in both directions`() {
        assertEquals("12:10 AM", PrayerManager.offsetTime("11:50 PM", 20))
        assertEquals("11:50 PM", PrayerManager.offsetTime("12:10 AM", -20))
    }

    @Test fun `Friday renames only Dhuhr to Jummah`() {
        val friday = Calendar.getInstance().apply { clear(); set(2026, Calendar.JUNE, 19, 12, 0) }.time
        val result = PrayerManager.applyDayNames(HomeController.DEFAULT_PRAYER_TEMPLATE, friday)
        assertEquals("Jummah", result.first { it.id == "dhuhr" }.name)
        assertEquals("Fajr", result.first { it.id == "fajr" }.name)
    }

    @Test fun `future unchecked prayer is not checkable but checked prayer can be unchecked`() {
        val future = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }.time
        val base = HomeController.DEFAULT_PRAYER_TEMPLATE.first().copy(time = "12:00 AM")
        assertFalse(PrayerManager.isPrayerCheckable(base, future, 0.0))
        assertTrue(PrayerManager.isPrayerCheckable(base.copy(checked = true), future, 0.0))
    }

    @Test fun `past prayer is checkable for catch up logging`() {
        val past = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }.time
        val prayer = HomeController.DEFAULT_PRAYER_TEMPLATE.first().copy(time = "11:59 PM")
        assertTrue(PrayerManager.isPrayerCheckable(prayer, past, 0.0))
    }

    @Test fun `date key is stable and zero padded`() {
        val date = Calendar.getInstance().apply { clear(); set(2026, Calendar.JANUARY, 2, 12, 0) }.time
        assertEquals("2026-01-02", PrayerManager.getDateKeyForDate(date))
    }
}
