// app/src/main/java/com/siratcompanion/android/ramadan/RamadanHelper.kt

package com.siratcompanion.android.ramadan

import com.siratcompanion.android.hijricalendar.DateHelper
import com.siratcompanion.android.hijricalendar.HijriCalendarHelper
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** One of the three ten-day periods (ashras) of Ramadan. */
data class RamadanAshra(
    /** 1, 2 or 3. */
    val number: Int,
    /** 1, 11 or 21. */
    val startHijriDay: Int,
    /** 10, 20 or the last day of Ramadan. */
    val endHijriDay: Int,
    val startDate: LocalDate,
    val endDate: LocalDate,
    /** `ramadan_first_ashra`, `ramadan_second_ashra`, `ramadan_third_ashra`. */
    val nameKey: String,
    /** `<nameKey>_significance`. */
    val significanceKey: String
)

/** One candidate night for Laylat al-Qadr (odd nights of the last ashra). */
data class LaylatAlQadrNight(
    /** 21, 23, 25, 27 or 29. */
    val hijriDay: Int,
    val gregorianDate: LocalDate,
    val isToday: Boolean,
    val isPast: Boolean
)

/** Everything the Ramadan card and details screen need for one Ramadan. */
data class RamadanInfo(
    val hijriYear: Int,
    /** 1 Ramadan. */
    val fastingStart: LocalDate,
    /** Last day of Ramadan. */
    val fastingEnd: LocalDate,
    val ashras: List<RamadanAshra>,
    val laylatAlQadrNights: List<LaylatAlQadrNight>,
    /** Last Friday within Ramadan; null when the month has no Friday. */
    val jummahTulWidah: LocalDate?,
    /** 1..30 when today is in Ramadan, else 0. */
    val currentDayNumber: Int,
    /** 29 or 30. */
    val totalDays: Int,
    val isRamadanNow: Boolean,
    /** 0 while Ramadan is running. */
    val daysUntilStart: Int
)

/**
 * Ramadan date maths and Eid detection.
 *
 * Ported 1:1 from `ramadan/RamadanHelper.ets`. The ArkTS code used `Date`
 * objects at local midnight and mutated them with `setDate`/`setHours`; this
 * port uses [LocalDate], which is the same timezone-free calendar day and makes
 * the arithmetic exact across DST. Every conversion honours the user's Hijri
 * offset and the engine selected in Settings → Hijri Calendar, via
 * [HijriCalendarHelper] and [DateHelper].
 *
 * ## Localization
 *
 * No localization helper is imported. [formatShort] and [formatLong] take the
 * caller's `lang`, exactly like the original, and use a [DateTimeFormatter]
 * where the ArkTS code used `Intl.DateTimeFormat`. The keys in
 * [RamadanAshra.nameKey] / [RamadanAshra.significanceKey] are stable ids for the
 * UI to translate.
 */
object RamadanHelper {

    /**
     * Compute the full Ramadan information for the current or upcoming Ramadan,
     * honouring the user's Hijri offset.
     *
     * Returns null only if the Hijri calendar cannot resolve the date.
     */
    fun getRamadanInfo(offsetDays: Int): RamadanInfo? {
        val now = LocalDate.now()
        val todayHijri = HijriCalendarHelper.getHijriDate(now, offsetDays)
        val isInRamadan = todayHijri.month == 9

        // ---- Locate Ramadan 1st ----
        var ramadanStart: LocalDate? = null
        var hijriYear = todayHijri.year

        if (isInRamadan) {
            // Walk backwards until the Hijri month changes or day === 1.
            for (i in 0..30) {
                val test = now.minusDays(i.toLong())
                val h = HijriCalendarHelper.getHijriDate(test, offsetDays)
                if (h.month != 9) {
                    break
                }
                ramadanStart = test
                if (h.day == 1) {
                    break
                }
            }
        } else {
            val found = DateHelper.findGregorianDateForHijri(9, 1, now, offsetDays)
            if (found != null) {
                ramadanStart = found
                hijriYear = HijriCalendarHelper.getHijriDate(found, offsetDays).year
            }
        }

        val start = ramadanStart ?: return null

        // ---- Locate the last day of Ramadan ----
        var fastingEnd = start
        for (i in 1..30) {
            val test = start.plusDays(i.toLong())
            val h = HijriCalendarHelper.getHijriDate(test, offsetDays)
            if (h.month != 9) {
                break
            }
            fastingEnd = test
        }

        val totalDays = ChronoUnit.DAYS.between(start, fastingEnd).toInt() + 1

        // ---- Ashras ----
        val ashras = listOf(
            RamadanAshra(
                number = 1,
                startHijriDay = 1,
                endHijriDay = 10,
                startDate = start,
                endDate = start.plusDays(9),
                nameKey = "ramadan_first_ashra",
                significanceKey = "ramadan_first_ashra_significance"
            ),
            RamadanAshra(
                number = 2,
                startHijriDay = 11,
                endHijriDay = 20,
                startDate = start.plusDays(10),
                endDate = start.plusDays(19),
                nameKey = "ramadan_second_ashra",
                significanceKey = "ramadan_second_ashra_significance"
            ),
            RamadanAshra(
                number = 3,
                startHijriDay = 21,
                endHijriDay = totalDays,
                startDate = start.plusDays(20),
                endDate = fastingEnd,
                nameKey = "ramadan_third_ashra",
                significanceKey = "ramadan_third_ashra_significance"
            )
        )

        // ---- Laylat al-Qadr candidate nights (odd days from 21) ----
        val laylatAlQadrNights = ArrayList<LaylatAlQadrNight>(5)
        for (d in intArrayOf(21, 23, 25, 27, 29)) {
            if (d > totalDays) {
                continue
            }
            val g = start.plusDays((d - 1).toLong())
            laylatAlQadrNights.add(
                LaylatAlQadrNight(
                    hijriDay = d,
                    gregorianDate = g,
                    isToday = g == now,
                    isPast = g < now
                )
            )
        }

        // ---- Jummah tul Widah: the last Friday within Ramadan ----
        var jummahTulWidah: LocalDate? = null
        for (i in totalDays - 1 downTo 0) {
            val g = start.plusDays(i.toLong())
            if (g.dayOfWeek == DayOfWeek.FRIDAY) {
                jummahTulWidah = g
                break
            }
        }

        // ---- Current day number & days until start ----
        val currentDayNumber = if (isInRamadan) todayHijri.day else 0
        val daysUntilStart = if (isInRamadan) {
            0
        } else {
            ChronoUnit.DAYS.between(now, start).toInt()
        }

        return RamadanInfo(
            hijriYear = hijriYear,
            fastingStart = start,
            fastingEnd = fastingEnd,
            ashras = ashras,
            laylatAlQadrNights = laylatAlQadrNights,
            jummahTulWidah = jummahTulWidah,
            currentDayNumber = currentDayNumber,
            totalDays = totalDays,
            isRamadanNow = isInRamadan,
            daysUntilStart = daysUntilStart
        )
    }

    /**
     * Short date like `"Mar 15"`, using the caller's language.
     *
     * `zh` → `zh-CN`, `ar` → `ar`, anything else → `en-US`, matching the ArkTS
     * locale mapping. A formatter failure falls back to the English month list.
     */
    fun formatShort(date: LocalDate, lang: String): String {
        val locale = localeFor(lang)
        return try {
            date.format(DateTimeFormatter.ofPattern("MMM d", locale))
        } catch (t: Throwable) {
            "${EN_MONTHS[date.monthValue - 1]} ${date.dayOfMonth}"
        }
    }

    /** Long date like `"March 15, 2026"`. */
    fun formatLong(date: LocalDate, lang: String): String {
        val locale = localeFor(lang)
        return try {
            date.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", locale))
        } catch (t: Throwable) {
            "${EN_MONTHS_LONG[date.monthValue - 1]} ${date.dayOfMonth}, ${date.year}"
        }
    }

    /**
     * Detect the Eid al-Fitr period (Shawwal days 1–3).
     *
     * Returns null outside that window, so callers can treat the presence of a
     * non-null value as "show the Eid card" without any additional date maths.
     *
     * Mirrors [getRamadanInfo]'s approach: converts today to Hijri (honouring the
     * user offset), gates on Shawwal days 1–3, and resolves the Gregorian date of
     * 1 Shawwal for display — so the card can show "Eid al-Fitr 1447" with the
     * correct year even on day 2 or 3.
     *
     * Per the [EidInfo] contract: `isEidPeriod` is always true when the object is
     * returned, `eidDay` is 1, 2 or 3, and `eidDate` is the calendar date of
     * Shawwal 1.
     */
    fun getEidInfo(offsetDays: Int): EidInfo? {
        val now = LocalDate.now()
        val todayHijri = HijriCalendarHelper.getHijriDate(now, offsetDays)

        // Shawwal is month 10. Days 1-3 are the Eid period.
        if (todayHijri.month != 10 ||
            todayHijri.day < 1 ||
            todayHijri.day > 3
        ) {
            return null
        }

        // Resolve 1 Shawwal in Gregorian for the same Hijri year. The default
        // search range (±60 days plus year/month drift) covers the 0-2 day gap
        // between Shawwal 1 and today.
        val eidDate = HijriCalendarHelper.findGregorianForHijri(
            todayHijri.year, 10, 1, offsetDays, now
        ) ?: return null

        return EidInfo(
            isEidPeriod = true,
            eidDay = todayHijri.day,
            hijriYear = todayHijri.year,
            eidDate = eidDate
        )
    }

    private fun localeFor(lang: String): Locale = when (lang) {
        "zh" -> Locale.forLanguageTag("zh-CN")
        "ar" -> Locale.forLanguageTag("ar")
        else -> Locale.forLanguageTag("en-US")
    }

    private val EN_MONTHS: List<String> = listOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    private val EN_MONTHS_LONG: List<String> = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )
}
