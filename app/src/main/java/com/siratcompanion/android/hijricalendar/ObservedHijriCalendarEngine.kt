package com.siratcompanion.android.hijricalendar

import java.time.LocalDate
import java.time.temporal.ChronoUnit

class ObservedHijriCalendarEngine(
    private val base: HijriCalendarEngine,
    observations: List<ObservedMonthStart>
) : HijriCalendarEngine {
    override val type: HijriCalendarType get() = base.type
    private val starts = observations.filter { it.confirmed }.sortedBy { it.gregorianStart }

    override fun toHijri(gregorian: LocalDate): HijriDate? {
        if (starts.isEmpty()) return base.toHijri(gregorian)

        val active = starts.lastOrNull { !it.gregorianStart.isAfter(gregorian) }
        if (active != null) return forwardFrom(active, gregorian)

        // Dates just before the earliest observed boundary must remain in the
        // preceding month when an official start is delayed by one day.
        val first = starts.first()
        val predicted = base.toGregorian(HijriDate(first.hijriYear, first.hijriMonth, 1))
        if (predicted != null && !gregorian.isBefore(predicted.minusDays(2))) {
            return backwardFrom(first, gregorian)
        }
        return base.toHijri(gregorian)
    }

    override fun toGregorian(hijri: HijriDate): LocalDate? {
        starts.firstOrNull { it.hijriYear == hijri.year && it.hijriMonth == hijri.month }
            ?.let { return it.gregorianStart.plusDays((hijri.day - 1).toLong()) }

        val estimated = base.toGregorian(hijri) ?: return null
        for (delta in -3L..3L) {
            val candidate = estimated.plusDays(delta)
            if (toHijri(candidate) == hijri) return candidate
        }
        return null
    }

    override fun daysInMonth(year: Int, month: Int): Int {
        val start = starts.firstOrNull { it.hijriYear == year && it.hijriMonth == month }
        if (start != null) {
            val next = nextMonth(year, month)
            starts.firstOrNull { it.hijriYear == next.first && it.hijriMonth == next.second }
                ?.let { return ChronoUnit.DAYS.between(start.gregorianStart, it.gregorianStart).toInt() }
        }

        val nextObserved = starts.firstOrNull {
            val previous = previousMonth(it.hijriYear, it.hijriMonth)
            previous.first == year && previous.second == month
        }
        if (nextObserved != null) {
            val predicted = base.toGregorian(HijriDate(nextObserved.hijriYear, nextObserved.hijriMonth, 1))
            if (predicted != null) {
                val delta = ChronoUnit.DAYS.between(predicted, nextObserved.gregorianStart).toInt()
                return (base.daysInMonth(year, month) + delta).coerceIn(29, 30)
            }
        }
        return base.daysInMonth(year, month)
    }

    override fun isLeapYear(year: Int): Boolean = (1..12).sumOf { daysInMonth(year, it) } == 355

    private fun forwardFrom(start: ObservedMonthStart, date: LocalDate): HijriDate {
        var year = start.hijriYear
        var month = start.hijriMonth
        var remaining = ChronoUnit.DAYS.between(start.gregorianStart, date).toInt()
        while (true) {
            val explicitNext = starts.firstOrNull {
                val next = nextMonth(year, month)
                it.hijriYear == next.first && it.hijriMonth == next.second
            }
            val length = explicitNext?.let {
                ChronoUnit.DAYS.between(
                    starts.firstOrNull { s -> s.hijriYear == year && s.hijriMonth == month }?.gregorianStart
                        ?: date.minusDays(remaining.toLong()),
                    it.gregorianStart
                ).toInt()
            } ?: daysInMonth(year, month)
            if (remaining < length) return HijriDate(year, month, remaining + 1)
            remaining -= length
            val next = nextMonth(year, month)
            year = next.first
            month = next.second
        }
    }

    private fun backwardFrom(start: ObservedMonthStart, date: LocalDate): HijriDate {
        var year = start.hijriYear
        var month = start.hijriMonth
        var remaining = ChronoUnit.DAYS.between(date, start.gregorianStart).toInt()
        while (remaining > 0) {
            val previous = previousMonth(year, month)
            year = previous.first
            month = previous.second
            val length = daysInMonth(year, month)
            if (remaining <= length) return HijriDate(year, month, length - remaining + 1)
            remaining -= length
        }
        return HijriDate(year, month, 1)
    }

    private fun nextMonth(year: Int, month: Int): Pair<Int, Int> =
        if (month == 12) year + 1 to 1 else year to month + 1

    private fun previousMonth(year: Int, month: Int): Pair<Int, Int> =
        if (month == 1) year - 1 to 12 else year to month - 1
}


