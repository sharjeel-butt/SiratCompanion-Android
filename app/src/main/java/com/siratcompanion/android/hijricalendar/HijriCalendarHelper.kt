// app/src/main/java/com/siratcompanion/android/hijricalendar/HijriCalendarHelper.kt

package com.siratcompanion.android.hijricalendar

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

val HIJRI_MONTH_NAMES: List<String> = listOf(
    "Muharram",
    "Safar",
    "Rabi al-Awwal",
    "Rabi al-Thani",
    "Jumada al-Awwal",
    "Jumada al-Thani",
    "Rajab",
    "Sha'ban",
    "Ramadan",
    "Shawwal",
    "Dhu al-Qi'dah",
    "Dhu al-Hijjah"
)

val DAYS_OF_WEEK_SHORT: List<String> = listOf(
    "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"
)

/**
 * Upper bound of the user's Hijri offset, ported from the
 * `MAX_HIJRI_OFFSET` constant in the ArkTS Settings page.
 *
 * The offset is a Settings-page concern there, not part of the calendar
 * engines, so it is exposed here for the Compose settings screen, which
 * will own the same ± stepper.
 */
const val MAX_HIJRI_OFFSET = 3

/**
 * Apply one ± step to a Hijri offset, refusing to cross ±[MAX_HIJRI_OFFSET].
 *
 * 1:1 port of the ArkTS `SettingsPage.changeHijriOffset`: an out-of-range
 * step is ignored (the offset stays unchanged) rather than clamped to the
 * boundary, because the UI disables the button at the limit. Returns the
 * value the caller should persist and display.
 */
fun stepHijriOffset(current: Int, delta: Int): Int {
    val next = current + delta
    if (next < -MAX_HIJRI_OFFSET) {
        return current
    }
    if (next > MAX_HIJRI_OFFSET) {
        return current
    }
    return next
}

// Kept for parity with the ArkTS module; all date arithmetic now runs on
// LocalDate, so the constant is intentionally unused.
@Suppress("unused")
private const val MS_PER_DAY: Long = 86_400_000L

/**
 * Calendar-page and grid helpers.
 *
 * ## Localization
 *
 * This class contains no `L.get(...)` call sites. [formatGregorianSpan]
 * keeps the original `lang` parameter and uses a JVM [DateTimeFormatter]
 * (the ArkTS version used `Intl.DateTimeFormat`) to produce the localized
 * month abbreviation; the English month list [HIJRI_MONTH_NAMES] is only
 * a fallback. The UI is responsible for localizing Hijri month names and
 * event keys — this port never imports a localization helper.
 *
 * ## Port note
 *
 * `Date` is replaced by [LocalDate] (timezone-free calendar day), and
 * 31-day scans use `plusDays`, which is the exact equivalent of the
 * original `setDate(getDate() + i)` normalisation at local midnight.
 */
object HijriCalendarHelper {

    /**
     * Return the Hijri date for a given Gregorian date, after applying
     * the user's offset (in days). Positive offset moves the Hijri date
     * forward (a day later than the civil calculation).
     *
     * Conversion runs through whichever engine the user has selected
     * in Settings → Hijri Calendar (Umm al-Qura or Tabular), so the
     * calendar page matches the Home header, the Home countdown card,
     * and the Hijri offset preview.
     *
     * @param engine  Optional explicit engine. Defaults to the user's
     *                persisted selection; useful for tests/previews.
     */
    fun getHijriDate(
        date: LocalDate,
        offsetDays: Int,
        engine: HijriCalendarEngine = HijriEngineResolver.current()
    ): HijriDate {
        val adjusted = date.plusDays(offsetDays.toLong())

        val h = engine.toHijri(adjusted)
        if (h != null) {
            return h
        }

        // The engines return null only when the Gregorian Julian Day
        // Number is negative — i.e. a date before 4713 BC. Unreachable
        // for any date a user can enter through the UI. Return a
        // neutral placeholder rather than throwing so a stray call
        // from a preview or a test harness cannot crash the page.
        return HijriDate(0, 0, 0)
    }

    fun monthName(month: Int): String {
        return HIJRI_MONTH_NAMES.getOrNull(month - 1) ?: ""
    }

    /** Add or subtract months, rolling the year over as needed. */
    fun shiftMonth(year: Int, month: Int, delta: Int): HijriDate {
        var m = month + delta
        var y = year
        while (m < 1) {
            m += 12
            y -= 1
        }
        while (m > 12) {
            m -= 12
            y += 1
        }
        return HijriDate(y, m, 1)
    }

    /**
     * Find the Gregorian date matching a Hijri (year, month, day),
     * searching ±`range` days from the anchor. A null/omitted range
     * computes the safe search range from the anchor's Hijri date;
     * the default estimate includes 60 days, enough for month navigation.
     */
    fun findGregorianForHijri(
        year: Int,
        month: Int,
        day: Int,
        offsetDays: Int,
        anchor: LocalDate,
        range: Int? = null,
        engine: HijriCalendarEngine = HijriEngineResolver.current()
    ): LocalDate? {
        val effectiveRange = range
            ?: safeSearchRange(year, month, day, offsetDays, anchor, engine)

        for (i in -effectiveRange..effectiveRange) {
            val candidate = anchor.plusDays(i.toLong())
            val h = getHijriDate(candidate, offsetDays, engine)
            if (h.year == year && h.month == month && h.day == day) {
                return candidate
            }
        }
        return null
    }

    /**
     * Build the ordered list of days for a Hijri month. Length is 29 or 30.
     * Empty list if the anchor can't resolve the month.
     */
    fun buildMonthDays(
        year: Int,
        month: Int,
        offsetDays: Int,
        anchor: LocalDate,
        perspective: String = "universal",
        engine: HijriCalendarEngine = HijriEngineResolver.current()
    ): List<CalendarDay> {
        val firstGreg = findGregorianForHijri(
            year, month, 1, offsetDays, anchor, null, engine
        ) ?: return emptyList()

        val todayMidnight = LocalDate.now()

        val out = ArrayList<CalendarDay>(31)
        for (i in 0 until 31) {
            val g = firstGreg.plusDays(i.toLong())
            val h = getHijriDate(g, offsetDays, engine)
            if (h.year != year || h.month != month) {
                break
            }

            val events = eventsFor(h.month, h.day, g, perspective)
            out.add(
                CalendarDay(
                    gregorianDate = g,
                    hijri = h,
                    isToday = g == todayMidnight,
                    isFriday = g.dayOfWeek == DayOfWeek.FRIDAY,
                    events = events
                )
            )
        }
        return out
    }

    /**
     * Event keys that fall on a given Hijri month/day.
     *
     * Returns the stable `IslamicEvent.key` (e.g. 'ashura', 'eid_fitr'),
     * not the English display name. Callers that need a localized label
     * resolve the key through their own i18n layer — this port
     * deliberately has no `L.get` dependency.
     *
     * @param hijriMonth  Hijri month of the cell.
     * @param hijriDay    Hijri day of the cell.
     * @param gregorianDate  Gregorian date of the cell, used to resolve
     *                    rule-based events like FIRST_THURSDAY_NIGHT
     *                    that depend on the day of the week.
     */
    fun eventsFor(
        hijriMonth: Int,
        hijriDay: Int,
        gregorianDate: LocalDate? = null,
        perspective: String = "universal"
    ): List<String> {
        val out = ArrayList<String>()
        val allEvents = IslamicEventService.getEvents(perspective)
        for (e in allEvents) {
            if (e.recurrence == EventRecurrence.FIRST_THURSDAY_NIGHT) {
                // Thursday. The event fires on the Thursday whose
                // next day (Friday) is within the first seven days of
                // the target Hijri month. Since the Thursday precedes
                // that Friday by one day, its Hijri day must be 0–6.
                // Day 0 is impossible, so 1–6 is the range.
                //
                // The earlier check used 1–7, which could match the
                // Thursday before the SECOND Friday of the month
                // (Hijri day 8) while missing the actual first Friday
                // when the month happened to start mid-week.
                if (gregorianDate != null &&
                    e.month == hijriMonth &&
                    gregorianDate.dayOfWeek == DayOfWeek.THURSDAY &&
                    hijriDay in 1..6
                ) {
                    out.add(e.key)
                }
                continue
            }
            if (e.month == hijriMonth && e.day == hijriDay) {
                out.add(e.key)
            }
        }
        return out
    }

    /** All events in a Hijri month, in calendar order. */
    fun eventsInMonth(
        hijriMonth: Int,
        perspective: String = "universal"
    ): List<IslamicEvent> {
        val out = ArrayList<IslamicEvent>()
        val allEvents = IslamicEventService.getEvents(perspective)
        for (e in allEvents) {
            if (e.month == hijriMonth) {
                out.add(e)
            }
        }
        out.sortBy { it.day }
        return out
    }

    /**
     * "Sep 15 – Oct 14, 2026" style string for the Gregorian span.
     *
     * @param lang  The app's current UI language ('en' | 'ar' | 'zh').
     *              Localizes month abbreviations via [DateTimeFormatter].
     *              Falls back to English when the locale cannot be built.
     */
    fun formatGregorianSpan(
        days: List<CalendarDay>,
        lang: String = "en"
    ): String {
        if (days.isEmpty()) {
            return ""
        }
        val first = days[0].gregorianDate
        val last = days[days.size - 1].gregorianDate

        val localeTag = when (lang) {
            "zh" -> "zh-CN"
            "ar" -> "ar"
            else -> "en-US"
        }

        val monthShort = { d: LocalDate ->
            runCatching {
                d.format(
                    DateTimeFormatter.ofPattern("MMM", Locale.forLanguageTag(localeTag))
                )
            }.getOrElse {
                d.format(
                    DateTimeFormatter.ofPattern("MMM", Locale.forLanguageTag("en-US"))
                )
            }
        }
        val year = last.year

        if (first.monthValue == last.monthValue && first.year == last.year) {
            return "${monthShort(first)} ${first.dayOfMonth} – ${last.dayOfMonth}, $year"
        }
        return "${monthShort(first)} ${first.dayOfMonth} – " +
            "${monthShort(last)} ${last.dayOfMonth}, $year"
    }

    /**
     * Split a Hijri month's days into Sunday-first weeks for the month
     * grid, padding the first week with leading blanks and the last week
     * with trailing blanks so every row has seven cells.
     *
     * 1:1 port of `HijriCalendarPage.buildPaddedWeeks`. The page's ArkUI
     * grid is rebuilt in Compose, and this is the only piece of its
     * layout maths that is calendar logic rather than UI state, so it
     * lives here with the other grid helpers. A null cell is a blank.
     *
     * The week starts on Sunday unconditionally (the original rows are
     * `Direction.Ltr` and the weekday header is always Sun…Sat, even in
     * RTL locales), which is why the leading count is the Gregorian
     * day-of-week with Sunday mapped to 0.
     */
    fun buildPaddedWeeks(days: List<CalendarDay>): List<List<CalendarDay?>> {
        if (days.isEmpty()) {
            return emptyList()
        }

        val weeks = ArrayList<List<CalendarDay?>>()
        var current = ArrayList<CalendarDay?>()

        val firstDow = days[0].gregorianDate.dayOfWeek.value % 7
        for (i in 0 until firstDow) {
            current.add(null)
        }

        for (d in days) {
            current.add(d)
            if (current.size == 7) {
                weeks.add(current)
                current = ArrayList()
            }
        }
        if (current.isNotEmpty()) {
            while (current.size < 7) {
                current.add(null)
            }
            weeks.add(current)
        }
        return weeks
    }

    /**
     * Estimate the maximum number of days between the anchor and the
     * target Hijri date, with 60 days of slack for offset drift.
     */
    private fun safeSearchRange(
        year: Int,
        month: Int,
        day: Int,
        offsetDays: Int,
        anchor: LocalDate,
        engine: HijriCalendarEngine
    ): Int {
        return try {
            val anchorShifted = anchor.plusDays(offsetDays.toLong())
            val anchorH = engine.toHijri(anchorShifted)
            if (anchorH == null) {
                60
            } else {
                val yearDiff = abs(year - anchorH.year)
                val monthDiff = abs(month - anchorH.month)
                val estimated = yearDiff * 355 + monthDiff * 30 + 60
                max(60, estimated)
            }
        } catch (err: RuntimeException) {
            60
        }
    }
}


