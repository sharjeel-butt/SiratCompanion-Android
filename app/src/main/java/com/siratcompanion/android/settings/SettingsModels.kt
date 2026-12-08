
// app/src/main/java/com/siratcompanion/android/settings/SettingsModels.kt
//
// Ported 1:1 from entry/src/main/ets/settings/SettingsModels.ets.
//
// The ArkTS file is four declarations: one plain interface (`PickerItem`), two
// string enums that are persisted verbatim, and one interface describing the
// manual-location triple. Kotlin has no structural interfaces, so the interfaces
// become immutable data classes — the same treatment `prayer/PrayerModel.ets`
// received in `prayer/PrayerModels.kt`.
//
// Every persisted string is preserved exactly:
//
//   CalculationSource  'Local' | 'API'      (key: calc_source)
//   LocationMode       'GPS'   | 'Manual'   (key: location_mode)
//
// Renaming either set would silently reset a user's stored choice, and the
// HarmonyOS backup format (`UserBackupService.SETTINGS_SPECS`) writes
// `calc_source: 'Local'` / `location_mode: 'GPS'` as the defaults, so the strings
// are part of the data contract.

package com.siratcompanion.android.settings

/**
 * One row of a settings picker, ported from the ArkTS `PickerItem` interface.
 *
 * Picker builders in [SettingsHelper] return these in display order. `id` is the
 * value handed back to the matching `save*` function (and, for the method /
 * ASR / hijri-calendar pickers, the same string that is persisted).
 */
data class PickerItem(
    val id: String,
    val label: String,
    val selected: Boolean
)

/**
 * Where the displayed prayer times came from.
 *
 * The ArkTS original typed this as a string enum; [value] keeps the exact
 * persisted strings. [fromValue] mirrors the ArkTS `as CalculationSource` cast
 * with the safe destination the rest of this port uses: an unknown stored value
 * resolves to [LOCAL], which is also the default the settings façade reads and
 * the value the backup schema lists as the default.
 */
enum class CalculationSource(val value: String) {
    LOCAL("Local"),
    API("API");

    companion object {
        fun fromValue(value: String?): CalculationSource =
            entries.firstOrNull { it.value == value } ?: LOCAL
    }
}

/**
 * Whether the active coordinates come from GPS or were typed in by hand.
 *
 * [fromValue] falls back to [GPS], matching
 * `SettingsHelper.getLocationMode()`: anything that is not exactly `'Manual'`
 * is treated as GPS.
 */
enum class LocationMode(val value: String) {
    GPS("GPS"),
    MANUAL("Manual");

    companion object {
        fun fromValue(value: String?): LocationMode =
            entries.firstOrNull { it.value == value } ?: GPS
    }
}

/**
 * The manually chosen coordinates, ported from the ArkTS `ManualCoords`
 * interface.
 *
 * @param lat degrees north.
 * @param lng degrees east.
 * @param refresh epoch-ms of the last manual save, `0` when never saved.
 *   ArkTS typed this as `number`; Kotlin keeps it as a `Long` because it is an
 *   epoch-ms instant. The value is still *stored* through
 *   `PreferencesHelper.setNumber` (a HarmonyOS preference is a double, an
 *   Android one a float), so a restored HarmonyOS value reads back with at most
 *   float precision — a few tens of seconds, which cannot affect the "last
 *   refreshed" display it feeds.
 * @param cityName the display name captured when the coordinates were saved, or
 *   the literal `DEFAULT LOCATION` for the placeholder fallback.
 */
data class ManualCoords(
    val lat: Double,
    val lng: Double,
    val refresh: Long,
    val cityName: String
)
