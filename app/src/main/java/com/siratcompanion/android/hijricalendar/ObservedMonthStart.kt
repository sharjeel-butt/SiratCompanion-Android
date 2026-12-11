package com.siratcompanion.android.hijricalendar

import java.time.LocalDate

data class ObservedMonthStart(
    val hijriYear: Int,
    val hijriMonth: Int,
    val gregorianStart: LocalDate,
    val authority: String = "",
    val region: String = "",
    val confirmed: Boolean = true,
    val recordedAtEpochMs: Long = System.currentTimeMillis()
) {
    val key: String get() = "%04d-%02d".format(hijriYear, hijriMonth)
}


