package com.siratcompanion.android.prayer

/**
 * Ported 1:1 from `prayer/AdvancedCalcModels.ets`.
 *
 * Every enum in the ArkTS original is a *string* enum whose member value is the
 * exact string written to preferences (`PreferencesHelper.setString`). Those
 * strings are already sitting in users' preference files, so each Kotlin enum
 * carries it in [value] and exposes a [fromValue] parser that mirrors the
 * defaults used by `SettingsHelper.getAdvancedCalcSettings()`.
 */

/** How displayed times are rounded. */
enum class RoundingMethod(val value: String) {
    NEAREST("Nearest"),
    UP("Up"),
    NONE("None");

    companion object {
        fun fromValue(value: String?): RoundingMethod =
            entries.firstOrNull { it.value == value } ?: NEAREST
    }
}

/** Which night boundary defines Islamic midnight. */
enum class MidnightMethod(val value: String) {
    /** Sunset → next sunrise. Common default. */
    STANDARD("Standard"),

    /** Sunset → next Fajr. Jafari / Shia convention. */
    JAFARI("Jafari");

    companion object {
        fun fromValue(value: String?): MidnightMethod =
            entries.firstOrNull { it.value == value } ?: STANDARD
    }
}

/** Twilight colour used by the Moonsighting Committee method. */
enum class Shafaq(val value: String) {
    GENERAL("General"),
    AHMER("Ahmer"),
    ABYAD("Abyad");

    companion object {
        fun fromValue(value: String?): Shafaq =
            entries.firstOrNull { it.value == value } ?: GENERAL
    }
}

/** What to do at extreme latitudes when an angle can't be reached. */
enum class PolarResolution(val value: String) {
    UNRESOLVED("Unresolved"),
    AQRAB_BALAD("AqrabBalad"),
    AQRAB_YAUM("AqrabYaum");

    companion object {
        fun fromValue(value: String?): PolarResolution =
            entries.firstOrNull { it.value == value } ?: UNRESOLVED
    }
}

/** Everything the Advanced Calculation Settings screen persists. */
data class AdvancedCalcSettings(
    val rounding: RoundingMethod,
    val midnight: MidnightMethod,
    val polarResolution: PolarResolution,
    val shafaq: Shafaq
)

val DEFAULT_ADVANCED_CALC = AdvancedCalcSettings(
    rounding = RoundingMethod.NEAREST,
    midnight = MidnightMethod.STANDARD,
    polarResolution = PolarResolution.UNRESOLVED,
    shafaq = Shafaq.GENERAL
)
