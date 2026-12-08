// app/src/main/java/com/siratcompanion/android/hijricalendar/DateUtils.kt

package com.siratcompanion.android.hijricalendar

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Hijri month names in English, matching the names shown elsewhere
 * in the app. Kept local rather than imported so this module has no
 * dependency on the calendar-page helper.
 */
private val HIJRI_MONTHS_EN: List<String> = listOf(
    "Muharram", "Safar", "Rabi al-Awwal", "Rabi al-Thani",
    "Jumada al-Awwal", "Jumada al-Thani", "Rajab", "Sha'ban",
    "Ramadan", "Shawwal", "Dhu al-Qi'dah", "Dhu al-Hijjah"
)

/**
 * Upcoming-event and Hijri-date formatting helpers.
 *
 * ## Localization
 *
 * The ArkTS class called `L.current()` and `L.getArray('hijri_months',
 * lang)` inside [getUpcomingImportantDates] and
 * [getFormattedHijriDateFor]. This port has no localization helper: both
 * methods take the localized month-name list from the caller via
 * `monthNames`, defaulting to the English list above. The caller (the
 * Compose screen) feeds its own i18n array, exactly as the ArkTS screen
 * fed `L.getArray('hijri_months', lang)`. Event names are left in their
 * raw/English form; the UI localizes them through
 * [IslamicEventService.getEventName] or its own `event_<key>` lookup.
 *
 * ## Port note
 *
 * `Date` became [LocalDate]; day differences use [ChronoUnit.DAYS],
 * which is exact for calendar dates and therefore equals the original
 * `Math.round((end - start) / 86_400_000)` on two local midnights.
 */
object DateHelper {

    /**
     * Find the next Gregorian date whose app-visible Hijri date matches
     * `targetMonth / targetDay`.
     *
     * The app's "visible Hijri date" for a given Gregorian day D is
     * hijri(D + offsetDays), because the user's Hijri offset shifts
     * their entire Hijri calendar. So we look for the first Gregorian
     * day G such that hijri(G + offsetDays) == target.
     *
     * Scans up to 366 days from `startDate`. Conversion runs through
     * the engine selected by the user's calendar-type setting, so the
     * result reflects Umm al-Qura or Tabular as configured.
     */
    fun findGregorianDateForHijri(
        targetMonth: Int,
        targetDay: Int,
        startDate: LocalDate,
        offsetDays: Int,
        engine: HijriCalendarEngine = HijriEngineResolver.current()
    ): LocalDate? {
        for (i in 0 until 366) {
            val testDate = startDate.plusDays(i.toLong())
            val shifted = testDate.plusDays(offsetDays.toLong())

            val h = engine.toHijri(shifted)
            if (h != null && h.month == targetMonth && h.day == targetDay) {
                return testDate
            }
        }
        return null
    }

    /**
     * Next 3 upcoming events with a `daysUntil` countdown, honouring
     * the user's Hijri calendar offset and calendar-type setting.
     *
     * @param offsetDays  The Hijri offset from Settings (+3 … −3).
     * @param perspective Event perspective ('universal' | 'sunni' | 'shia'
     *                    | 'all').
     * @param monthNames  Localized Hijri month names supplied by the
     *                    caller, `hijri_months` in the ArkTS build.
     *                    Defaults to English.
     */
    fun getUpcomingImportantDates(
        offsetDays: Int,
        perspective: String = "universal",
        monthNames: List<String> = HIJRI_MONTHS_EN,
        engine: HijriCalendarEngine = HijriEngineResolver.current()
    ): List<UpcomingImportantDate> {
        val now = LocalDate.now()

        val found = ArrayList<UpcomingImportantDate>()
        val seenKeys = HashSet<String>()

        val events = IslamicEventService.getEvents(perspective)

        for (event in events) {
            // 1. Skip if we already processed this event key.
            if (seenKeys.contains(event.key)) {
                continue
            }

            val gregorianDate = findNextGregorianForEvent(
                event, now, offsetDays, engine
            ) ?: continue

            if (gregorianDate < now) {
                continue
            }

            val daysUntil = ChronoUnit.DAYS.between(now, gregorianDate).toInt()

            val shiftedForDisplay = gregorianDate.plusDays(offsetDays.toLong())

            val h = engine.toHijri(shiftedForDisplay)
            var hijriString = ""
            if (h != null) {
                val monthName = monthNames.getOrNull(h.month - 1)?.takeIf { it.isNotEmpty() }
                    ?: HIJRI_MONTHS_EN.getOrNull(h.month - 1)
                    ?: ""
                hijriString = "${h.day} $monthName ${h.year}"
            }

            found.add(
                UpcomingImportantDate(
                    key = event.key,
                    name = event.name,
                    hijriDate = hijriString,
                    gregorianDate = gregorianDate,
                    daysUntil = daysUntil
                )
            )
            seenKeys.add(event.key) // Mark as processed.
        }

        found.sortBy { it.gregorianDate.toEpochDay() }
        return found.take(3)
    }

    /**
     * Islamic (Hijri) date for any given date.
     * Example: "19 Rabi al-Awwal 1448"
     *
     * Callers that need the offset applied should shift the date
     * themselves before calling (see HomePage.refreshHijriDate).
     *
     * @param monthNames Localized Hijri month names supplied by the
     *                   caller (`hijri_months` in the ArkTS build).
     *                   Defaults to English.
     */
    fun getFormattedHijriDateFor(
        date: LocalDate,
        monthNames: List<String> = HIJRI_MONTHS_EN,
        engine: HijriCalendarEngine = HijriEngineResolver.current()
    ): String {
        val h = engine.toHijri(date)
        if (h == null) {
            return ""
        }

        val monthName = monthNames.getOrNull(h.month - 1) ?: ""

        return "${h.day} $monthName ${h.year}"
    }

    /**
     * Find the next Gregorian date on which an event occurs, honouring
     * the user's Hijri offset and calendar-type setting.
     *
     * FIXED events scan for a specific Hijri (month, day).
     *
     * FIRST_THURSDAY_NIGHT events scan for the first Gregorian
     * Thursday whose visible Hijri date falls within the first seven
     * days of the target Hijri month.
     */
    private fun findNextGregorianForEvent(
        event: IslamicEvent,
        startDate: LocalDate,
        offsetDays: Int,
        engine: HijriCalendarEngine
    ): LocalDate? {
        if (event.recurrence == EventRecurrence.FIXED) {
            return findGregorianDateForHijri(
                event.month, event.day, startDate, offsetDays, engine
            )
        }

        for (i in 0 until 366) {
            val testDate = startDate.plusDays(i.toLong())
            if (testDate.dayOfWeek != DayOfWeek.THURSDAY) {
                continue
            }

            val shifted = testDate.plusDays(offsetDays.toLong())

            val h = engine.toHijri(shifted)
            if (h != null && h.month == event.month && h.day in 1..6) {
                return testDate
            }
        }
        return null
    }
}
