package com.siratcompanion.android.prayer

import java.util.Date

/**
 * Ported 1:1 from `prayer/PrayerModel.ets`.
 *
 * The ArkTS file declares two plain interfaces plus a string-literal union for
 * [PrayerModel.status]. Kotlin has no structural interfaces and no anonymous
 * unions, so the union becomes [PrayerStatus] (a persisted-value-carrying enum)
 * and the interfaces become immutable data classes. Field names, order and the
 * optional-ness of `checked` / `icon` are unchanged.
 */

/**
 * Lifecycle status of one prayer row.
 *
 * The HarmonyOS build typed this as `'next' | 'pray' | 'prayed' | 'abbreviation'`.
 * Those literals are what the widget/host code passes around, so they are kept
 * verbatim in [value]; nothing is persisted by the calculator itself, but the
 * status strings do cross the form/widget boundary.
 */
enum class PrayerStatus(val value: String) {
    NEXT("next"),
    PRAY("pray"),
    PRAYED("prayed"),
    ABBREVIATION("abbreviation");

    companion object {
        /** Parses a raw status string, falling back to [ABBREVIATION]. */
        fun fromValue(value: String?): PrayerStatus =
            entries.firstOrNull { it.value == value } ?: ABBREVIATION
    }
}

/**
 * One row of the five daily prayers.
 *
 * @param id stable identifier — `fajr`, `dhuhr`, `asr`, `maghrib` or `isha`
 *   (`PrayerManager` switches on these literals).
 * @param time formatted 12-hour time, e.g. `5:23 AM`.
 * @param checked whether the user has logged this prayer (optional in ArkTS).
 */
data class PrayerModel(
    val id: String,
    val name: String,
    val arabicName: String,
    val time: String,
    val status: PrayerStatus,
    val checked: Boolean = false
)

/**
 * One row of the extra timings list (imsak, sunrise, sunset, thirds of the night).
 *
 * @param icon drawable resource id. ArkTS typed this as a UI `Resource`; the
 *   calculator never touches it, and keeping the id as a plain `Int` avoids an
 *   `android.*` dependency in this package.
 */
data class ExtraTiming(
    val id: String,
    val name: String,
    val arabicName: String,
    val time: String,
    val status: PrayerStatus,
    val icon: Int? = null
)

/**
 * The five user-adjustable minute offsets, ported from
 * `settings/SettingsHelper.ets` (ArkTS declares `PrayerOffsets` there rather
 * than in the prayer package because the settings screen owns the pickers).
 *
 * Declared here so the prayer engine and `PrayerOffsetsHelper` stay free of the
 * settings module; the settings slice can alias or reuse this type.
 */
data class PrayerOffsets(
    val fajr: Int,
    val dhuhr: Int,
    val asr: Int,
    val maghrib: Int,
    val isha: Int
)
