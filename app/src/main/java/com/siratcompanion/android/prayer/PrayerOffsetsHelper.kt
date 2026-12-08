package com.siratcompanion.android.prayer

import kotlin.math.abs

/**
 * Ported 1:1 from `prayer/PrayerOffsetsHelper.ets`.
 *
 * The ArkTS file declares `type OffsetKey = 'fajr' | 'dhuhr' | 'asr' |
 * 'maghrib' | 'isha'`; that union becomes [OffsetKey] with the same literals in
 * [OffsetKey.value].
 *
 * Pure Kotlin: no `android.*` imports, so the offset maths can be unit-tested
 * on the JVM.
 */
enum class OffsetKey(val value: String) {
    FAJR("fajr"),
    DHUHR("dhuhr"),
    ASR("asr"),
    MAGHRIB("maghrib"),
    ISHA("isha");

    companion object {
        /** Parses a raw key string, or `null` when it is not one of the five. */
        fun fromValue(value: String?): OffsetKey? =
            entries.firstOrNull { it.value == value }
    }
}

object PrayerOffsetsHelper {

    val ZERO = PrayerOffsets(
        fajr = 0,
        dhuhr = 0,
        asr = 0,
        maghrib = 0,
        isha = 0
    )

    fun get(offsets: PrayerOffsets, key: OffsetKey): Int = when (key) {
        OffsetKey.FAJR -> offsets.fajr
        OffsetKey.DHUHR -> offsets.dhuhr
        OffsetKey.ASR -> offsets.asr
        OffsetKey.MAGHRIB -> offsets.maghrib
        OffsetKey.ISHA -> offsets.isha
    }

    /** Returns a copy of [offsets] with a single key replaced. */
    fun set(offsets: PrayerOffsets, key: OffsetKey, value: Int): PrayerOffsets = PrayerOffsets(
        fajr = if (key == OffsetKey.FAJR) value else offsets.fajr,
        dhuhr = if (key == OffsetKey.DHUHR) value else offsets.dhuhr,
        asr = if (key == OffsetKey.ASR) value else offsets.asr,
        maghrib = if (key == OffsetKey.MAGHRIB) value else offsets.maghrib,
        isha = if (key == OffsetKey.ISHA) value else offsets.isha
    )

    fun clamp(value: Int): Int {
        if (value > 60) {
            return 60
        }
        if (value < -60) {
            return -60
        }
        return value
    }

    fun format(value: Int): String {
        // Always show a sign, including for zero, so the pill reads like
        // a signed delta rather than a plain number. Uses the Unicode
        // minus sign (U+2212) so it looks balanced next to the plus.
        if (value == 0) {
            return "+0"
        }
        if (value > 0) {
            return "+$value"
        }
        return "\u2212${abs(value)}"
    }
}
