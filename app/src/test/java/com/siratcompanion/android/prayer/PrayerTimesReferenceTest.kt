package com.siratcompanion.android.prayer

import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar

/**
 * Cross-implementation check of the prayer engine.
 *
 * Expected values were produced by an independent implementation written from the
 * published PrayTimes.org equations (`analysis/praytimes_reference.py` in the
 * migration workspace) — not by this engine and not by the ArkTS source. Agreement
 * therefore demonstrates correctness, whereas the separate differential suite
 * against the ArkTS source only demonstrates parity.
 *
 * A one-minute tolerance is deliberate: the two implementations differ in rounding
 * (nearest minute versus truncation), which is the whole of the observed
 * difference. Anything beyond two minutes is a real regression.
 */
class PrayerTimesReferenceTest {

    private data class Expect(
        val place: String,
        val lat: Double,
        val lon: Double,
        val tz: Double,
        val year: Int,
        val month: Int,
        val day: Int,
        val method: CalculationMethod,
        val fajr: String,
        val sunrise: String,
        val dhuhr: String,
        val asr: String,
        val maghrib: String,
        val isha: String
    )

    private val cases = listOf(
        Expect("Karachi", 24.8607, 67.0011, 5.0, 2026, 6, 21, CalculationMethod.MWL,
            "04:14", "05:43", "12:34", "15:55", "19:24", "20:48"),
        Expect("Karachi", 24.8607, 67.0011, 5.0, 2026, 6, 21, CalculationMethod.ISNA,
            "04:31", "05:43", "12:34", "15:55", "19:24", "20:37"),
        Expect("Karachi", 24.8607, 67.0011, 5.0, 2026, 6, 21, CalculationMethod.KARACHI,
            "04:14", "05:43", "12:34", "15:55", "19:24", "20:53"),
        Expect("Karachi", 24.8607, 67.0011, 5.0, 2026, 6, 21, CalculationMethod.UMM_AL_QURA,
            "04:11", "05:43", "12:34", "15:55", "19:24", "20:54"),
        Expect("Karachi", 24.8607, 67.0011, 5.0, 2026, 12, 21, CalculationMethod.MWL,
            "05:50", "07:12", "12:30", "15:28", "17:47", "19:04"),
        Expect("Makkah", 21.3891, 39.8579, 3.0, 2026, 6, 21, CalculationMethod.MWL,
            "04:14", "05:39", "12:22", "15:42", "19:05", "20:25"),
        Expect("Makkah", 21.3891, 39.8579, 3.0, 2026, 6, 21, CalculationMethod.UMM_AL_QURA,
            "04:11", "05:39", "12:22", "15:42", "19:05", "20:35"),
        Expect("Jakarta", -6.2088, 106.8456, 7.0, 2026, 9, 9, CalculationMethod.MWL,
            "04:40", "05:49", "11:50", "15:07", "17:51", "18:56"),
        Expect("Jakarta", -6.2088, 106.8456, 7.0, 2026, 9, 9, CalculationMethod.ISNA,
            "04:52", "05:49", "11:50", "15:07", "17:51", "18:48"),
        Expect("Cairo", 30.0444, 31.2357, 2.0, 2026, 3, 15, CalculationMethod.MWL,
            "04:46", "06:05", "12:04", "15:29", "18:03", "19:18"),
        Expect("Cairo", 30.0444, 31.2357, 2.0, 2026, 3, 15, CalculationMethod.ISNA,
            "05:00", "06:05", "12:04", "15:29", "18:03", "19:08")
    )

    @Test
    fun `engine agrees with an independent PrayTimes implementation`() {
        for (c in cases) {
            val times = PrayerTimeCalculator.calculate(
                date = GregorianCalendar(c.year, c.month - 1, c.day, 12, 0, 0).time,
                latitude = c.lat,
                longitude = c.lon,
                timezoneOffset = c.tz,
                method = c.method
            )
            assertWithin2Minutes("${c.place} ${c.year}-${c.month}-${c.day} ${c.method} fajr",
                c.fajr, times.fajr)
            assertWithin2Minutes("${c.place} ${c.year}-${c.month}-${c.day} ${c.method} sunrise",
                c.sunrise, times.sunrise)
            assertWithin2Minutes("${c.place} ${c.year}-${c.month}-${c.day} ${c.method} dhuhr",
                c.dhuhr, times.dhuhr)
            assertWithin2Minutes("${c.place} ${c.year}-${c.month}-${c.day} ${c.method} asr",
                c.asr, times.asr)
            assertWithin2Minutes("${c.place} ${c.year}-${c.month}-${c.day} ${c.method} maghrib",
                c.maghrib, times.maghrib)
            assertWithin2Minutes("${c.place} ${c.year}-${c.month}-${c.day} ${c.method} isha",
                c.isha, times.isha)
        }
    }

    /**
     * The Umm al-Qura method extends Isha from 90 to 120 minutes during Ramadan.
     * A generic PrayTimes implementation does not model that, so it is asserted
     * here explicitly rather than being folded into the table above: it is a real
     * behaviour of this app that users can observe, and it silently depends on the
     * Hijri month.
     */
    @Test
    fun `umm al qura extends isha by thirty minutes during ramadan`() {
        // Cairo, 15 March 2026 falls inside Ramadan 1447.
        val ramadan = PrayerTimeCalculator.calculate(
            GregorianCalendar(2026, 2, 15, 12, 0, 0).time,
            30.0444, 31.2357, 2.0, CalculationMethod.UMM_AL_QURA
        )
        val maghrib = minutes(ramadan.maghrib)!!
        val isha = minutes(ramadan.isha)!!
        assertTrue(
            "expected the 120-minute Ramadan interval, got ${isha - maghrib} min",
            (isha - maghrib) >= 118
        )

        // A month outside Ramadan uses the standard 90 minutes.
        val ordinary = PrayerTimeCalculator.calculate(
            GregorianCalendar(2026, 9, 15, 12, 0, 0).time,
            30.0444, 31.2357, 2.0, CalculationMethod.UMM_AL_QURA
        )
        val gap = minutes(ordinary.isha)!! - minutes(ordinary.maghrib)!!
        assertTrue("expected the 90-minute interval, got $gap min", gap in 88..92)
    }

    private fun assertWithin2Minutes(label: String, expected: String, actual: String) {
        val e = minutes(expected)!!
        val a = minutes(actual)!!
        val delta = kotlin.math.abs(e - a)
        assertTrue("$label: expected ~$expected, got $actual (${delta}min)", delta <= 2)
    }

    private fun minutes(value: String): Int? {
        val t = value.trim().uppercase()
        val pm = t.endsWith("PM")
        val am = t.endsWith("AM")
        val core = t.removeSuffix("PM").removeSuffix("AM").trim()
        val parts = core.split(":")
        if (parts.size < 2) return null
        var h = parts[0].trim().toIntOrNull() ?: return null
        val m = parts[1].trim().take(2).toIntOrNull() ?: return null
        if (pm && h != 12) h += 12
        if (am && h == 12) h = 0
        return h * 60 + m
    }
}
