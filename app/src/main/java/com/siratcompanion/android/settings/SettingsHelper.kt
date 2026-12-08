
// app/src/main/java/com/siratcompanion/android/settings/SettingsHelper.kt
//
// Ported 1:1 from entry/src/main/ets/settings/SettingsHelper.ets.
//
// ============================================================================
// PERSISTED KEYS — READ THIS BEFORE CHANGING ANY LITERAL
// ============================================================================
//
// The shipping HarmonyOS build does **not** use `StorageKeys.STORAGE_KEY_CALC_METHOD`
// (`prayer_calc_method`) for the calculation convention. `SettingsHelper.ets`
// declares three file-local key constants and every read/write in the app goes
// through them:
//
//     KEY_METHOD   = 'calc_method'
//     KEY_ASR      = 'asr_rule'
//     KEY_SOURCE   = 'calc_source'
//
// `UserBackupService.SETTINGS_SPECS` and `EntryBackupAbility.SETTINGS_SPECS` list
// exactly those three names (with defaults `'Karachi'`, `1`, `'Local'`), which is
// independent confirmation that `prayer_calc_method` / `prayer_asr_rule` /
// `prayer_calc_source` are dead constants in the ArkTS tree. This port therefore
// keeps the *live* literals: a database restored from a HarmonyOS install must
// map field for field. (The Kotlin `StorageKeys.CALC_METHOD` / `ASR_RULE` /
// `CALC_SOURCE` constants still hold the old values; they are deliberately not
// used here.)
//
// Every other key is the shared `StorageKeys` constant, whose string is
// byte-identical to the ArkTS `StorageKeys.ets` value.
//
// ============================================================================
// LOCALIZATION
// ============================================================================
//
// The ArkTS original calls `L.get('key')` / `L.get('key', lang)` from the
// localization helper for every user-visible label. Per the port brief this file
// imports no localization helper: every label/picker function takes
//
//     localize: (String) -> String = { it }
//
// The parameter receives the **resource key** (`"method_karachi"`,
// `"asr_standard"`, ...) and returns the localized string. The default returns
// the key itself, which is the documented "no catalogue" fallback (it is also
// what `L.get` returns for a missing key), so a screen that has not wired the
// catalogue still shows a stable, language-neutral token instead of crashing.
// A Compose screen passes `{ key -> L.get(key) }`; the ArkTS `lang` override
// parameter is dropped because the caller's `localize` closure already carries
// the language.
//
// `saveLanguage()` is the one place that needs more than a label: the ArkTS
// original calls `L.resolveOverride()` and `L.applySystemLanguage()`. Those
// become two parameters (see that function), so this object stays free of the
// i18n module and of Android resources.
//
// ============================================================================
// OTHER ANDROID-SIDE SUBSTITUTIONS (all documented at their use site)
// ============================================================================
//
//  * `AppStorage` mirror writes. ArkUI's global `AppStorage` has a typed Android
//    counterpart in `core/AppState`, but only for a subset of keys (theme, app
//    theme, language, time format, hijri offset, wizard flag). For keys AppState
//    does not mirror (the show-* toggles, sound/haptics, tasbih, event
//    perspective, hijri calendar type, content-translation languages) the
//    preference itself is the source of truth: every writer persists
//    synchronously, `PreferencesHelper.revision` changes on every write (that is
//    the port's replacement for `@StorageLink @Watch`), and every getter below is
//    synchronous on the already-loaded store. This is a *shape* difference, not a
//    value difference: after a write both builds read back the same thing.
//  * The string enums `ThemeMode` / `ThemePreset` live in
//    `ui/theme/Theme.kt` on Android — a Compose-UI file. To keep this façade free
//    of Compose imports, their persisted strings are mirrored here as private
//    constants (`THEME_MODE_*`, `THEME_PRESET_*`). They are storage identifiers
//    shared with `Theme.kt` and must stay in sync with it.
//  * `SoundOptions.DEFAULT_ID` and `TasbihThemes.DEFAULT_PRESET_ID` are read from
//    the ported tasbih module. Both are `const val`s, so the compiler inlines
//    them: this file keeps no runtime dependency on that module.
//  * `EventPerspectiveNotifier.notify()` has no Kotlin counterpart: the version
//    counter bump (`AppState.bump`) *is* the notification mechanism on Android —
//    it both persists and invalidates every Compose reader, which is precisely
//    the job the notifier was bolted on to do in ArkTS.
//  * The ArkTS version counters were written to `AppStorage` only (process
//    lifetime). `AppState.bump` persists them as well; `AppState.reload` already
//    seeds them from preferences, so the persisted form is the one the Android
//    mirror documents.
//  * `Promise<T>` → `suspend fun` exactly where the ArkTS original is `async`
//    (every one of those awaits `PreferencesHelper`). Purely in-memory reads stay
//    synchronous, as in the original.
//  * `number` offsets: the already-ported `PrayerOffsets` carries `Int` minutes.
//    A stored fractional minute is rounded on read (`Math.round`) instead of
//    being truncated; the offset UI clamps to whole minutes in both builds, so
//    this only differs for a hand-edited preference.

package com.siratcompanion.android.settings

import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.ClockFormat
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.hijricalendar.HijriCalendarType
import com.siratcompanion.android.prayer.AdvancedCalcSettings
import com.siratcompanion.android.prayer.AsrShadowRule
import com.siratcompanion.android.prayer.CalculationMethod
import com.siratcompanion.android.prayer.HighLatitudeRule
import com.siratcompanion.android.prayer.MidnightMethod
import com.siratcompanion.android.prayer.PolarResolution
import com.siratcompanion.android.prayer.RoundingMethod
import com.siratcompanion.android.prayer.Shafaq
import com.siratcompanion.android.tasbih.SoundOptions
import com.siratcompanion.android.tasbih.TasbihThemes

/**
 * The five user-adjustable minute offsets.
 *
 * ArkTS declares `PrayerOffsets` in `settings/SettingsHelper.ets` and the prayer
 * package imports it from there. The Android port declared the single type in
 * `prayer/PrayerModels.kt` (so the engine never depends on settings); this alias
 * restores the ArkTS import path — `com.siratcompanion.android.settings.PrayerOffsets`
 * and `com.siratcompanion.android.prayer.PrayerOffsets` are the same class.
 */
typealias PrayerOffsets = com.siratcompanion.android.prayer.PrayerOffsets

/**
 * The preference key of each offset, ported from the ArkTS `OffsetKeys`
 * interface. Exposed as [SettingsHelper.OFFSET_KEYS]; `SettingsPage` used it to
 * turn an `OffsetKey` into the key passed to `saveOffset`.
 */
data class OffsetKeys(
    val fajr: String,
    val dhuhr: String,
    val asr: String,
    val maghrib: String,
    val isha: String
)

/**
 * Everything `SettingsPage`, `WizardPage`, `HomePage` and the widgets load in one
 * shot from [SettingsHelper.loadAll], ported from the ArkTS `LoadedSettings`
 * interface.
 */
data class LoadedSettings(
    val method: CalculationMethod,
    val asr: AsrShadowRule,
    val source: CalculationSource,
    val showImsakList: Boolean,
    val showFirstThirdList: Boolean,
    val showMidnightList: Boolean,
    val showLastThirdList: Boolean,
    val showImsakSunpath: Boolean,
    val showFirstThirdSunpath: Boolean,
    val showMidnightSunpath: Boolean,
    val showLastThirdSunpath: Boolean,
    val showIslamicEvents: Boolean,
    val autoShowRamadanView: Boolean
)

/**
 * Reminder settings, ported from the ArkTS `NotificationsSettings` interface.
 *
 * `beforeMinutes` is whole minutes (the ArkTS `number` is a slider value).
 */
data class NotificationsSettings(
    val masterEnabled: Boolean,
    val beforeMinutes: Int,
    val fajrEnabled: Boolean,
    val dhuhrEnabled: Boolean,
    val asrEnabled: Boolean,
    val maghribEnabled: Boolean,
    val ishaEnabled: Boolean
)

/**
 * The typed settings façade every screen reads and writes.
 *
 * ArkTS `class SettingsHelper { static ... }` → Kotlin `object SettingsHelper`,
 * exactly as the port brief requires. Every member below keeps its ArkTS name,
 * default value and clamp/validation behaviour.
 */
object SettingsHelper {

    // ============================================================
    // PERSISTED KEY LITERALS
    // ============================================================
    //
    // These mirror the file-local constants in SettingsHelper.ets. See the file
    // header for why they are not the `StorageKeys.STORAGE_KEY_CALC_*` strings.

    private const val KEY_METHOD = "calc_method"
    private const val KEY_ASR = "asr_rule"
    private const val KEY_SOURCE = "calc_source"

    private const val KEY_LOCATION_MODE = "location_mode"
    private const val KEY_MANUAL_LAT = "manual_lat"
    private const val KEY_MANUAL_LNG = "manual_lng"
    private const val KEY_MANUAL_REFRESH = "manual_refresh"
    private const val KEY_MANUAL_CITY = "manual_city"

    private const val KEY_SHOW_EXTRA_TIMINGS = "show_extra_timings"
    private const val KEY_SHOW_ISLAMIC_EVENTS = "show_islamic_events"

    private const val KEY_OFFSET_FAJR = "offset_fajr"
    private const val KEY_OFFSET_DHUHR = "offset_dhuhr"
    private const val KEY_OFFSET_ASR = "offset_asr"
    private const val KEY_OFFSET_MAGHRIB = "offset_maghrib"
    private const val KEY_OFFSET_ISHA = "offset_isha"

    // ============================================================
    // DEFAULTS AND MIRRORED IDENTIFIERS
    // ============================================================

    /** `SoundOptions.DEFAULT_ID` in `tasbih/SoundOptions.ets`. */
    private const val DEFAULT_TASBIH_SOUND = SoundOptions.DEFAULT_ID

    /** `TasbihThemes.DEFAULT_PRESET_ID` in `tasbih/TasbihThemes.ets`. */
    private const val DEFAULT_TASBIH_PRESET = TasbihThemes.DEFAULT_PRESET_ID

    /** Persisted values of `ThemeMode` (see `ui/theme/Theme.kt`). */
    private const val THEME_MODE_LIGHT = "Light"
    private const val THEME_MODE_DARK = "Dark"
    private const val THEME_MODE_SYSTEM = "System"

    /** Persisted values of `ThemePreset` (see `ui/theme/Theme.kt`). */
    private const val THEME_PRESET_SIRAT = "Sirat"
    private const val THEME_PRESET_CURRENT = "Current"
    private const val THEME_PRESET_HARMONY_7 = "Harmony7"
    private const val THEME_PRESET_HARMONY_6 = "Harmony6"
    private const val THEME_PRESET_HARMONY_5 = "Harmony5"

    /** `AppLanguage.SYSTEM.code`; the raw language pick that means "follow the device". */
    private const val LANGUAGE_SYSTEM = "system"

    /** `AppLanguage.ENGLISH.code`; `app_language` default. */
    private const val LANGUAGE_DEFAULT = "en"

    /** Content-translation sentinel meaning "follow the current UI language". */
    private const val CONTENT_LANGUAGE_DEFAULT = "default"

    private const val DEFAULT_TASBIH_RENDER_STYLE = "premium"

    // ============================================================
    // CONSTANTS
    // ============================================================

    /**
     * The preference key of each offset, verbatim from the ArkTS
     * `SettingsHelper.OFFSET_KEYS`.
     */
    val OFFSET_KEYS: OffsetKeys = OffsetKeys(
        fajr = KEY_OFFSET_FAJR,
        dhuhr = KEY_OFFSET_DHUHR,
        asr = KEY_OFFSET_ASR,
        maghrib = KEY_OFFSET_MAGHRIB,
        isha = KEY_OFFSET_ISHA
    )

    const val EVENT_PERSPECTIVE_UNIVERSAL: String = "universal"
    const val EVENT_PERSPECTIVE_SUNNI: String = "sunni"
    const val EVENT_PERSPECTIVE_SHIA: String = "shia"
    const val EVENT_PERSPECTIVE_ALL: String = "all"

    // ============================================================
    // LOAD ALL
    // ============================================================

    /**
     * Read every setting a calculation screen needs in one pass, ported from
     * `SettingsHelper.loadAll`.
     *
     * ArkTS additionally mirrors the ten visibility flags into `AppStorage`;
     * see the file header for why that has no Kotlin step.
     */
    suspend fun loadAll(): LoadedSettings {
        val methodStr = PreferencesHelper.getString(KEY_METHOD, CalculationMethod.KARACHI.value)
        val asrNum = PreferencesHelper.getNumber(KEY_ASR, AsrShadowRule.STANDARD.value.toFloat())
        val sourceStr = PreferencesHelper.getString(KEY_SOURCE, CalculationSource.LOCAL.value)

        val showImsakList = PreferencesHelper.getBoolean(StorageKeys.SHOW_IMSAK_LIST, true)
        val showFirstThirdList = PreferencesHelper.getBoolean(StorageKeys.SHOW_FIRST_THIRD_LIST, true)
        val showMidnightList = PreferencesHelper.getBoolean(StorageKeys.SHOW_MIDNIGHT_LIST, true)
        val showLastThirdList = PreferencesHelper.getBoolean(StorageKeys.SHOW_LAST_THIRD_LIST, true)
        val showImsakSunpath = PreferencesHelper.getBoolean(StorageKeys.SHOW_IMSAK_SUNPATH, true)
        val showFirstThirdSunpath = PreferencesHelper.getBoolean(StorageKeys.SHOW_FIRST_THIRD_SUNPATH, true)
        val showMidnightSunpath = PreferencesHelper.getBoolean(StorageKeys.SHOW_MIDNIGHT_SUNPATH, true)
        val showLastThirdSunpath = PreferencesHelper.getBoolean(StorageKeys.SHOW_LAST_THIRD_SUNPATH, true)
        val showIslamicEvents = PreferencesHelper.getBoolean(KEY_SHOW_ISLAMIC_EVENTS, true)
        val autoShowRamadanView = PreferencesHelper.getBoolean(StorageKeys.AUTO_SHOW_RAMADAN_VIEW, true)

        return LoadedSettings(
            method = CalculationMethod.fromValue(methodStr),
            asr = AsrShadowRule.fromValue(Math.round(asrNum)),
            source = CalculationSource.fromValue(sourceStr),
            showImsakList = showImsakList,
            showFirstThirdList = showFirstThirdList,
            showMidnightList = showMidnightList,
            showLastThirdList = showLastThirdList,
            showImsakSunpath = showImsakSunpath,
            showFirstThirdSunpath = showFirstThirdSunpath,
            showMidnightSunpath = showMidnightSunpath,
            showLastThirdSunpath = showLastThirdSunpath,
            showIslamicEvents = showIslamicEvents,
            autoShowRamadanView = autoShowRamadanView
        )
    }

    fun saveAutoShowRamadanView(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.AUTO_SHOW_RAMADAN_VIEW, value)
        AppState.tickTabRefresh()
    }

    // ============================================================
    // HIGH-LATITUDE RULE
    // ============================================================

    /**
     * Read the high-latitude rule.
     *
     * The ArkTS `switch` accepts exactly four values and maps everything else —
     * including a stored `ProportionalDepression` — to [HighLatitudeRule.NONE].
     * That is deliberate in the original (it is offered for display in
     * `getHighLatRuleLabel` but never selectable), so the same switch is kept
     * here instead of delegating to `HighLatitudeRule.fromValue`.
     */
    suspend fun getHighLatRule(): HighLatitudeRule {
        val stored = PreferencesHelper.getString(StorageKeys.HIGH_LAT_RULE, HighLatitudeRule.NONE.value)
        return when (stored) {
            HighLatitudeRule.MIDDLE_OF_NIGHT.value -> HighLatitudeRule.MIDDLE_OF_NIGHT
            HighLatitudeRule.ONE_SEVENTH.value -> HighLatitudeRule.ONE_SEVENTH
            HighLatitudeRule.ANGLE_BASED.value -> HighLatitudeRule.ANGLE_BASED
            else -> HighLatitudeRule.NONE
        }
    }

    fun saveHighLatRule(rule: HighLatitudeRule) {
        PreferencesHelper.setString(StorageKeys.HIGH_LAT_RULE, rule.value)
        bumpCalcSettingsVersion()
    }

    // ============================================================
    // TIME FORMAT
    // ============================================================

    /** Cached clock preference, or the `System` sentinel — as `getClockFormat` did. */
    fun getClockFormat(): String {
        val cached = AppState.timeFormat
        return if (cached.isNotEmpty()) cached else ClockFormat.SYSTEM.value
    }

    /**
     * Persist the clock preference.
     *
     * `AppState.setTimeFormat` is the single write path for this key (state +
     * preference). It also bumps `calc_settings_version`, which the ArkTS
     * `saveClockFormat` did not: the counter only drives re-reads, and a clock
     * format change does change every displayed time, so the extra bump can only
     * refresh the UI, never alter a stored value.
     */
    fun saveClockFormat(format: String) {
        AppState.setTimeFormat(format)
    }

    fun buildClockFormatPickerItems(
        current: String,
        localize: (String) -> String = { it }
    ): List<PickerItem> = listOf(
        PickerItem(
            id = ClockFormat.SYSTEM.value,
            label = localize("time_format_system"),
            selected = current == ClockFormat.SYSTEM.value
        ),
        PickerItem(
            id = ClockFormat.TWELVE_HOUR.value,
            label = localize("time_format_12h"),
            selected = current == ClockFormat.TWELVE_HOUR.value
        ),
        PickerItem(
            id = ClockFormat.TWENTY_FOUR_HOUR.value,
            label = localize("time_format_24h"),
            selected = current == ClockFormat.TWENTY_FOUR_HOUR.value
        )
    )

    fun getHighLatRuleLabel(
        rule: HighLatitudeRule,
        localize: (String) -> String = { it }
    ): String = when (rule) {
        HighLatitudeRule.NONE -> localize("highlat_none")
        HighLatitudeRule.MIDDLE_OF_NIGHT -> localize("highlat_middle")
        HighLatitudeRule.ONE_SEVENTH -> localize("highlat_one_seventh")
        HighLatitudeRule.ANGLE_BASED -> localize("highlat_angle")
        HighLatitudeRule.PROPORTIONAL_DEPRESSION -> localize("highlat_proportional")
    }

    // ============================================================
    // APP THEME PRESET
    // ============================================================

    /**
     * Read the colour preset.
     *
     * ArkTS reads the `AppStorage` cache first and only then the preference. The
     * Android mirror (`AppState.appTheme`) is seeded by `AppState.reload()` at
     * startup, so this reads the preference — the value the mirror is seeded
     * from — and re-seeds the mirror when it has drifted (e.g. after a restore
     * wrote preferences without reloading state).
     */
    suspend fun getAppTheme(): String {
        val stored = PreferencesHelper.getString(StorageKeys.APP_THEME, THEME_PRESET_SIRAT)
        val resolved = if (stored.isNotEmpty()) stored else THEME_PRESET_SIRAT
        if (resolved != AppState.appTheme) {
            AppState.setAppTheme(resolved)
        }
        return resolved
    }

    fun saveAppTheme(preset: String) {
        AppState.setAppTheme(preset)
    }

    fun getAppThemeLabel(
        preset: String,
        localize: (String) -> String = { it }
    ): String = when (preset) {
        THEME_PRESET_HARMONY_7 -> localize("theme_preset_harmony7")
        THEME_PRESET_HARMONY_6 -> localize("theme_preset_harmony6")
        THEME_PRESET_HARMONY_5 -> localize("theme_preset_harmony5")
        THEME_PRESET_CURRENT -> localize("theme_preset_current")
        else -> localize("theme_preset_sirat")
    }

    fun buildAppThemePickerItems(
        current: String,
        localize: (String) -> String = { it }
    ): List<PickerItem> = listOf(
        THEME_PRESET_SIRAT,
        THEME_PRESET_CURRENT,
        THEME_PRESET_HARMONY_7,
        THEME_PRESET_HARMONY_6,
        THEME_PRESET_HARMONY_5
    ).map { preset ->
        PickerItem(
            id = preset,
            label = getAppThemeLabel(preset, localize),
            selected = preset == current
        )
    }

    fun buildHighLatPickerItems(
        current: HighLatitudeRule,
        localize: (String) -> String = { it }
    ): List<PickerItem> = listOf(
        HighLatitudeRule.NONE,
        HighLatitudeRule.MIDDLE_OF_NIGHT,
        HighLatitudeRule.ONE_SEVENTH,
        HighLatitudeRule.ANGLE_BASED
    ).map { rule ->
        PickerItem(
            id = rule.value,
            label = getHighLatRuleLabel(rule, localize),
            selected = rule == current
        )
    }

    // ============================================================
    // NOTIFICATIONS
    // ============================================================

    suspend fun getNotificationSettings(): NotificationsSettings = NotificationsSettings(
        masterEnabled = PreferencesHelper.getBoolean(StorageKeys.NOTIF_MASTER, false),
        beforeMinutes = Math.round(PreferencesHelper.getNumber(StorageKeys.NOTIF_BEFORE_MINUTES, 10f)),
        fajrEnabled = PreferencesHelper.getBoolean(StorageKeys.NOTIF_FAJR, true),
        dhuhrEnabled = PreferencesHelper.getBoolean(StorageKeys.NOTIF_DHUHR, true),
        asrEnabled = PreferencesHelper.getBoolean(StorageKeys.NOTIF_ASR, true),
        maghribEnabled = PreferencesHelper.getBoolean(StorageKeys.NOTIF_MAGHRIB, true),
        ishaEnabled = PreferencesHelper.getBoolean(StorageKeys.NOTIF_ISHA, true)
    )

    suspend fun saveNotifMaster(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.NOTIF_MASTER, value)
    }

    suspend fun saveNotifBeforeMinutes(minutes: Int) {
        PreferencesHelper.setNumber(StorageKeys.NOTIF_BEFORE_MINUTES, minutes.toFloat())
    }

    /** Persist one prayer's reminder toggle. Unknown ids are ignored, as in ArkTS. */
    suspend fun saveNotifPrayer(prayerId: String, value: Boolean) {
        when (prayerId) {
            "fajr" -> PreferencesHelper.setBoolean(StorageKeys.NOTIF_FAJR, value)
            "dhuhr" -> PreferencesHelper.setBoolean(StorageKeys.NOTIF_DHUHR, value)
            "asr" -> PreferencesHelper.setBoolean(StorageKeys.NOTIF_ASR, value)
            "maghrib" -> PreferencesHelper.setBoolean(StorageKeys.NOTIF_MAGHRIB, value)
            "isha" -> PreferencesHelper.setBoolean(StorageKeys.NOTIF_ISHA, value)
        }
    }

    // ============================================================
    // CALCULATION SETTINGS
    // ============================================================

    fun saveMethod(method: CalculationMethod) {
        PreferencesHelper.setString(KEY_METHOD, method.value)
        bumpCalcSettingsVersion()
    }

    fun saveAsrRule(rule: AsrShadowRule) {
        PreferencesHelper.setNumber(KEY_ASR, rule.value.toFloat())
        bumpCalcSettingsVersion()
    }

    fun saveSource(source: CalculationSource) {
        PreferencesHelper.setString(KEY_SOURCE, source.value)
        bumpCalcSettingsVersion()
    }

    // ============================================================
    // PER-TIMING VISIBILITY
    // ============================================================
    //
    // The legacy group toggles are still written (and still read by a restored
    // HarmonyOS preference file); the per-timing keys below supersede them for
    // display decisions.

    fun saveShowExtraTimingsList(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.SHOW_EXTRA_TIMINGS_LIST, value)
        AppState.tickTabRefresh()
    }

    fun saveShowExtraTimingsSunpath(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.SHOW_EXTRA_TIMINGS_SUNPATH, value)
        AppState.tickTabRefresh()
    }

    fun saveShowIslamicEvents(value: Boolean) {
        PreferencesHelper.setBoolean(KEY_SHOW_ISLAMIC_EVENTS, value)
        AppState.tickTabRefresh()
    }

    fun saveShowImsakList(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.SHOW_IMSAK_LIST, value)
        AppState.tickTabRefresh()
    }

    fun saveShowFirstThirdList(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.SHOW_FIRST_THIRD_LIST, value)
        AppState.tickTabRefresh()
    }

    fun saveShowMidnightList(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.SHOW_MIDNIGHT_LIST, value)
        AppState.tickTabRefresh()
    }

    fun saveShowLastThirdList(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.SHOW_LAST_THIRD_LIST, value)
        AppState.tickTabRefresh()
    }

    fun saveShowImsakSunpath(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.SHOW_IMSAK_SUNPATH, value)
        AppState.tickTabRefresh()
    }

    fun saveShowFirstThirdSunpath(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.SHOW_FIRST_THIRD_SUNPATH, value)
        AppState.tickTabRefresh()
    }

    fun saveShowMidnightSunpath(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.SHOW_MIDNIGHT_SUNPATH, value)
        AppState.tickTabRefresh()
    }

    fun saveShowLastThirdSunpath(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.SHOW_LAST_THIRD_SUNPATH, value)
        AppState.tickTabRefresh()
    }

    // ============================================================
    // PRAYER OFFSETS
    // ============================================================

    suspend fun getPrayerOffsets(): PrayerOffsets = PrayerOffsets(
        fajr = Math.round(PreferencesHelper.getNumber(KEY_OFFSET_FAJR, 0f)),
        dhuhr = Math.round(PreferencesHelper.getNumber(KEY_OFFSET_DHUHR, 0f)),
        asr = Math.round(PreferencesHelper.getNumber(KEY_OFFSET_ASR, 0f)),
        maghrib = Math.round(PreferencesHelper.getNumber(KEY_OFFSET_MAGHRIB, 0f)),
        isha = Math.round(PreferencesHelper.getNumber(KEY_OFFSET_ISHA, 0f))
    )

    /**
     * Persist one offset. [key] is one of [OFFSET_KEYS]; the caller has already
     * clamped it through `PrayerOffsetsHelper.clamp`.
     */
    fun saveOffset(key: String, minutes: Int) {
        PreferencesHelper.setNumber(key, minutes.toFloat())
        bumpCalcSettingsVersion()
    }

    suspend fun saveAllOffsets(offsets: PrayerOffsets) {
        PreferencesHelper.setNumber(KEY_OFFSET_FAJR, offsets.fajr.toFloat())
        PreferencesHelper.setNumber(KEY_OFFSET_DHUHR, offsets.dhuhr.toFloat())
        PreferencesHelper.setNumber(KEY_OFFSET_ASR, offsets.asr.toFloat())
        PreferencesHelper.setNumber(KEY_OFFSET_MAGHRIB, offsets.maghrib.toFloat())
        PreferencesHelper.setNumber(KEY_OFFSET_ISHA, offsets.isha.toFloat())
        bumpCalcSettingsVersion()
    }

    // ============================================================
    // LOCATION SETTINGS
    // ============================================================

    /** Only an exact `'Manual'` selects manual mode; anything else is GPS. */
    suspend fun getLocationMode(): LocationMode {
        val stored = PreferencesHelper.getString(KEY_LOCATION_MODE, LocationMode.GPS.value)
        return if (stored == LocationMode.MANUAL.value) LocationMode.MANUAL else LocationMode.GPS
    }

    fun saveLocationMode(mode: LocationMode) {
        PreferencesHelper.setString(KEY_LOCATION_MODE, mode.value)
        bumpLocationVersion()
    }

    suspend fun getManualCoords(): ManualCoords = ManualCoords(
        lat = PreferencesHelper.getNumber(KEY_MANUAL_LAT, 0f).toDouble(),
        lng = PreferencesHelper.getNumber(KEY_MANUAL_LNG, 0f).toDouble(),
        refresh = PreferencesHelper.getLong(KEY_MANUAL_REFRESH, 0L),
        cityName = PreferencesHelper.getString(KEY_MANUAL_CITY, "")
    )

    /**
     * Store manual coordinates and stamp them with `now`, exactly like the ArkTS
     * `saveManualCoords` (which used `Date.now()`), then bump the location
     * version so every prayer screen recomputes.
     */
    suspend fun saveManualCoords(lat: Double, lng: Double, cityName: String): ManualCoords {
        val refresh = System.currentTimeMillis()

        PreferencesHelper.setNumber(KEY_MANUAL_LAT, lat.toFloat())
        PreferencesHelper.setNumber(KEY_MANUAL_LNG, lng.toFloat())
        PreferencesHelper.setLong(KEY_MANUAL_REFRESH, refresh)
        PreferencesHelper.setString(KEY_MANUAL_CITY, cityName)

        bumpLocationVersion()
        return ManualCoords(lat = lat, lng = lng, refresh = refresh, cityName = cityName)
    }

    // ============================================================
    // LABELS
    // ============================================================

    fun getCalcMethodLabel(
        method: CalculationMethod,
        localize: (String) -> String = { it }
    ): String = when (method) {
        CalculationMethod.KARACHI -> localize("method_karachi")
        CalculationMethod.JAFARI -> localize("method_jafari")
        CalculationMethod.ISNA -> localize("method_isna")
        CalculationMethod.MWL -> localize("method_mwl")
        CalculationMethod.UMM_AL_QURA -> localize("method_umm_al_qura")
        CalculationMethod.EGYPTIAN -> localize("method_egyptian")
        CalculationMethod.SUNNI_IRAQ -> localize("method_sunni_iraq")
        CalculationMethod.QATAR -> localize("method_qatar")
        CalculationMethod.SINGAPORE -> localize("method_singapore")
        CalculationMethod.FRANCE -> localize("method_france")
        CalculationMethod.TURKEY -> localize("method_turkey")
        CalculationMethod.RUSSIA -> localize("method_russia")
        CalculationMethod.UAE -> localize("method_uae")
        CalculationMethod.MOONSIGHTING_COMMITTEE -> localize("method_moonsighting")
        CalculationMethod.DUBAI -> localize("method_dubai")
        CalculationMethod.KUWAIT -> localize("method_kuwait")
        CalculationMethod.FRANCE_15 -> localize("method_france_15")
        CalculationMethod.FRANCE_18 -> localize("method_france_18")
        CalculationMethod.TURKEY_EUROPE -> localize("method_turkey_europe")
        CalculationMethod.TEHRAN -> localize("method_tehran")
        CalculationMethod.INDONESIA -> localize("method_indonesia")
        CalculationMethod.ALGERIA -> localize("method_algeria")
        CalculationMethod.BRUNEI -> localize("method_brunei")
    }

    fun getAsrRuleLabel(
        rule: AsrShadowRule,
        localize: (String) -> String = { it }
    ): String = when (rule) {
        AsrShadowRule.STANDARD -> localize("asr_standard")
        AsrShadowRule.HANAFI -> localize("asr_hanafi")
    }

    fun getCalcSourceLabel(
        source: CalculationSource,
        localize: (String) -> String = { it }
    ): String = when (source) {
        CalculationSource.LOCAL -> localize("source_local")
        CalculationSource.API -> localize("source_api")
    }

    fun getThemeModeLabel(
        mode: String,
        localize: (String) -> String = { it }
    ): String = when (mode) {
        THEME_MODE_LIGHT -> localize("theme_light")
        THEME_MODE_DARK -> localize("theme_dark")
        THEME_MODE_SYSTEM -> localize("theme_system")
        else -> localize("theme_system")
    }

    fun getLocationModeLabel(
        mode: LocationMode,
        localize: (String) -> String = { it }
    ): String = when (mode) {
        LocationMode.GPS -> localize("gps")
        LocationMode.MANUAL -> localize("manual_location")
    }

    fun getCalcMethodShortLabel(
        method: CalculationMethod,
        localize: (String) -> String = { it }
    ): String = when (method) {
        CalculationMethod.KARACHI -> localize("method_short_karachi")
        CalculationMethod.JAFARI -> localize("method_short_jafari")
        CalculationMethod.ISNA -> localize("method_short_isna")
        CalculationMethod.MWL -> localize("method_short_mwl")
        CalculationMethod.UMM_AL_QURA -> localize("method_short_umm_al_qura")
        CalculationMethod.EGYPTIAN -> localize("method_short_egyptian")
        CalculationMethod.SUNNI_IRAQ -> localize("method_short_sunni_iraq")
        CalculationMethod.QATAR -> localize("method_short_qatar")
        CalculationMethod.SINGAPORE -> localize("method_short_singapore")
        CalculationMethod.FRANCE -> localize("method_short_france")
        CalculationMethod.TURKEY -> localize("method_short_turkey")
        CalculationMethod.RUSSIA -> localize("method_short_russia")
        CalculationMethod.UAE -> localize("method_short_uae")
        CalculationMethod.MOONSIGHTING_COMMITTEE -> localize("method_short_moonsighting")
        CalculationMethod.DUBAI -> localize("method_short_dubai")
        CalculationMethod.KUWAIT -> localize("method_short_kuwait")
        CalculationMethod.FRANCE_15 -> localize("method_short_france_15")
        CalculationMethod.FRANCE_18 -> localize("method_short_france_18")
        CalculationMethod.TURKEY_EUROPE -> localize("method_short_turkey_europe")
        CalculationMethod.TEHRAN -> localize("method_short_tehran")
        CalculationMethod.INDONESIA -> localize("method_short_indonesia")
        CalculationMethod.ALGERIA -> localize("method_short_algeria")
        CalculationMethod.BRUNEI -> localize("method_short_brunei")
    }

    fun getAsrRuleShortLabel(
        rule: AsrShadowRule,
        localize: (String) -> String = { it }
    ): String = if (rule == AsrShadowRule.HANAFI) {
        localize("asr_short_hanafi")
    } else {
        localize("asr_short_standard")
    }

    fun getCalcSourceShortLabel(
        source: CalculationSource,
        localize: (String) -> String = { it }
    ): String = if (source == CalculationSource.API) {
        localize("source_short_online")
    } else {
        localize("source_short_local")
    }

    // ============================================================
    // PICKER ITEM BUILDERS
    // ============================================================

    fun buildMethodPickerItems(
        current: CalculationMethod,
        localize: (String) -> String = { it }
    ): List<PickerItem> = listOf(
        CalculationMethod.KARACHI,
        CalculationMethod.JAFARI,
        CalculationMethod.ISNA,
        CalculationMethod.MWL,
        CalculationMethod.UMM_AL_QURA,
        CalculationMethod.EGYPTIAN,
        CalculationMethod.SUNNI_IRAQ,
        CalculationMethod.QATAR,
        CalculationMethod.SINGAPORE,
        CalculationMethod.FRANCE,
        CalculationMethod.TURKEY,
        CalculationMethod.RUSSIA,
        CalculationMethod.UAE,
        CalculationMethod.MOONSIGHTING_COMMITTEE,
        CalculationMethod.DUBAI,
        CalculationMethod.KUWAIT,
        CalculationMethod.FRANCE_15,
        CalculationMethod.FRANCE_18,
        CalculationMethod.TURKEY_EUROPE,
        CalculationMethod.TEHRAN,
        CalculationMethod.INDONESIA,
        CalculationMethod.ALGERIA,
        CalculationMethod.BRUNEI
    ).map { method ->
        PickerItem(
            id = method.value,
            label = getCalcMethodLabel(method, localize),
            selected = method == current
        )
    }

    /**
     * ASR picker. The ArkTS builder used `r.toString()` as the id (string enum
     * members would otherwise be the label); the numeric persisted value is kept
     * so `saveAsrRule(id.toInt())` round-trips through the same key.
     */
    fun buildAsrPickerItems(
        current: AsrShadowRule,
        localize: (String) -> String = { it }
    ): List<PickerItem> = listOf(
        AsrShadowRule.STANDARD,
        AsrShadowRule.HANAFI
    ).map { rule ->
        PickerItem(
            id = rule.value.toString(),
            label = getAsrRuleLabel(rule, localize),
            selected = rule == current
        )
    }

    fun buildSourcePickerItems(
        current: CalculationSource,
        localize: (String) -> String = { it }
    ): List<PickerItem> = listOf(
        CalculationSource.LOCAL,
        CalculationSource.API
    ).map { source ->
        PickerItem(
            id = source.value,
            label = getCalcSourceLabel(source, localize),
            selected = source == current
        )
    }

    // ============================================================
    // THEME MODE
    // ============================================================

    /**
     * Persist the light/dark/system choice.
     *
     * ArkTS wrote the same value to both `theme_mode_override` and `theme_mode`
     * (two `@StorageLink`s read different keys). `AppState.setThemeMode` owns
     * `theme_mode` and the Compose invalidation; the override key is written
     * directly here, which is the only ArkTS-visible difference in ordering — the
     * persisted outcome is identical.
     */
    fun saveThemeMode(mode: String) {
        PreferencesHelper.setString(StorageKeys.THEME_OVERRIDE, mode)
        AppState.setThemeMode(mode)
    }

    fun buildThemePickerItems(
        current: String,
        localize: (String) -> String = { it }
    ): List<PickerItem> = listOf(
        THEME_MODE_SYSTEM,
        THEME_MODE_LIGHT,
        THEME_MODE_DARK
    ).map { mode ->
        PickerItem(
            id = mode,
            label = getThemeModeLabel(mode, localize),
            selected = mode == current
        )
    }

    // ============================================================
    // HIJRI OFFSET
    // ============================================================

    /**
     * Hijri offset in whole days.
     *
     * `AppState.setHijriOffset` clamps to ±3 and bumps `hijri_calendar_version`;
     * the ArkTS setter did neither (the Settings page clamped before calling and
     * the calendar pages bumped the counter themselves). The clamp matches the
     * UI's own bound, so a value that reached this call would already be in
     * range.
     */
    suspend fun getHijriOffset(): Int {
        val loaded = PreferencesHelper.getInt(StorageKeys.HIJRI_OFFSET, 0)
        if (loaded != AppState.hijriOffset) {
            AppState.setHijriOffset(loaded)
        }
        return loaded
    }

    fun saveHijriOffset(days: Int) {
        AppState.setHijriOffset(days)
    }

    // ============================================================
    // LANGUAGE
    // ============================================================

    suspend fun getLanguage(): String {
        val loaded = PreferencesHelper.getString(StorageKeys.LANGUAGE, LANGUAGE_DEFAULT)
        if (loaded.isNotEmpty() && loaded != AppState.language) {
            AppState.setLanguage(loaded)
        }
        return loaded
    }

    /**
     * The user's raw language pick (`'system' | 'en' | 'zh' | 'ar' | ...`),
     * distinct from [getLanguage], which returns the resolved concrete code.
     */
    suspend fun getLanguageOverride(): String {
        val stored = PreferencesHelper.getString(StorageKeys.LANGUAGE_OVERRIDE, LANGUAGE_SYSTEM)
        return if (stored.isNotEmpty()) stored else LANGUAGE_SYSTEM
    }

    /**
     * Persist the raw language pick, ported from `SettingsHelper.saveLanguage`.
     *
     * The ArkTS original resolved the pick through `L.resolveOverride()` and then
     * applied it to the system context through `L.applySystemLanguage()`. This
     * façade must not import the i18n module (see the file header), so both steps
     * are injected:
     *
     * ```
     * SettingsHelper.saveLanguage(
     *     lang = picked,
     *     resolveOverride = L::resolveOverride,
     *     applySystemLanguage = L::applySystemLanguage
     * )
     * ```
     *
     * Order is preserved from the original: raw pick → resolved value → flush →
     * apply to the process locale.
     *
     * @param lang the raw override value, exactly as the picker produced it.
     * @param resolveOverride maps the raw pick to a concrete language code.
     * @param applySystemLanguage applies the raw pick to the process locale.
     */
    fun saveLanguage(
        lang: String,
        resolveOverride: (String) -> String,
        applySystemLanguage: (String) -> Unit
    ) {
        // Raw pick.
        PreferencesHelper.setString(StorageKeys.LANGUAGE_OVERRIDE, lang)

        // Resolved value used by every translation lookup.
        val resolved = resolveOverride(lang)
        AppState.setLanguage(resolved)

        // Durability before the system locale switch can restart the process.
        PreferencesHelper.flushNow()

        // Tell the system context to adopt this language.
        applySystemLanguage(lang)
    }

    // ============================================================
    // WIZARD
    // ============================================================

    suspend fun isWizardCompleted(): Boolean =
        PreferencesHelper.getBoolean(StorageKeys.WIZARD_COMPLETED, false)

    fun markWizardCompleted() {
        AppState.setWizardCompleted(true)
    }

    fun resetWizard() {
        AppState.setWizardCompleted(false)
    }

    // ============================================================
    // SOUND
    // ============================================================

    fun getSoundEnabled(): Boolean =
        PreferencesHelper.getBoolean(StorageKeys.SOUND_ENABLED, true)

    fun saveSoundEnabled(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.SOUND_ENABLED, value)
        AppState.tickTabRefresh()
    }

    // ============================================================
    // TASBIH SOUND SELECTION
    // ============================================================

    /** Selected tasbih click id, or `SoundOptions.DEFAULT_ID` when unset/blank. */
    fun getTasbihSound(): String {
        val stored = PreferencesHelper.getString(StorageKeys.TASBIH_SOUND, DEFAULT_TASBIH_SOUND)
        return if (stored.isNotEmpty()) stored else DEFAULT_TASBIH_SOUND
    }

    fun saveTasbihSound(id: String) {
        PreferencesHelper.setString(StorageKeys.TASBIH_SOUND, id)
        AppState.tickTabRefresh()
    }

    // ============================================================
    // VIBRATION
    // ============================================================

    fun getVibrationEnabled(): Boolean =
        PreferencesHelper.getBoolean(StorageKeys.VIBRATION_ENABLED, true)

    fun saveVibrationEnabled(value: Boolean) {
        PreferencesHelper.setBoolean(StorageKeys.VIBRATION_ENABLED, value)
        AppState.tickTabRefresh()
    }

    // ============================================================
    // TASBIH RENDER STYLE (premium / classic)
    // ============================================================

    suspend fun getTasbihRenderStyle(): String =
        PreferencesHelper.getString(StorageKeys.TASBIH_RENDER_STYLE, DEFAULT_TASBIH_RENDER_STYLE)

    fun saveTasbihRenderStyle(style: String) {
        PreferencesHelper.setString(StorageKeys.TASBIH_RENDER_STYLE, style)
        AppState.tickTabRefresh()
    }

    // ============================================================
    // TASBIH THEME PRESET (global default)
    // ============================================================

    suspend fun getTasbihThemePreset(): String =
        PreferencesHelper.getString(StorageKeys.TASBIH_THEME_PRESET, DEFAULT_TASBIH_PRESET)

    fun saveTasbihThemePreset(presetId: String) {
        PreferencesHelper.setString(StorageKeys.TASBIH_THEME_PRESET, presetId)
        AppState.tickTabRefresh()
    }

    // ============================================================
    // ADVANCED CALCULATION SETTINGS
    // ============================================================
    //
    // The CustomAngles block (`calc_custom_fajr`, `calc_custom_isha`,
    // `calc_custom_isha_interval`) is retained for forward compatibility with
    // existing stored data. The Custom method itself has been removed from
    // `CalculationMethod`, so no current code path writes these values — they are
    // always the defaults. `AdvancedCalcSettings` has no fields for them, exactly
    // as in ArkTS.

    suspend fun getAdvancedCalcSettings(): AdvancedCalcSettings = AdvancedCalcSettings(
        rounding = RoundingMethod.fromValue(
            PreferencesHelper.getString(StorageKeys.ROUNDING_METHOD, RoundingMethod.NEAREST.value)
        ),
        midnight = MidnightMethod.fromValue(
            PreferencesHelper.getString(StorageKeys.MIDNIGHT_METHOD, MidnightMethod.STANDARD.value)
        ),
        polarResolution = PolarResolution.fromValue(
            PreferencesHelper.getString(StorageKeys.POLAR_RESOLUTION, PolarResolution.UNRESOLVED.value)
        ),
        shafaq = Shafaq.fromValue(
            PreferencesHelper.getString(StorageKeys.SHAFAQ, Shafaq.GENERAL.value)
        )
    )

    fun saveRounding(r: RoundingMethod) {
        PreferencesHelper.setString(StorageKeys.ROUNDING_METHOD, r.value)
        bumpCalcSettingsVersion()
    }

    fun saveMidnight(m: MidnightMethod) {
        PreferencesHelper.setString(StorageKeys.MIDNIGHT_METHOD, m.value)
        bumpCalcSettingsVersion()
    }

    fun savePolarResolution(p: PolarResolution) {
        PreferencesHelper.setString(StorageKeys.POLAR_RESOLUTION, p.value)
        bumpCalcSettingsVersion()
    }

    fun saveShafaq(s: Shafaq) {
        PreferencesHelper.setString(StorageKeys.SHAFAQ, s.value)
        bumpCalcSettingsVersion()
    }

    // ============================================================
    // HIJRI CALENDAR TYPE
    // ============================================================

    fun getHijriCalendarType(): String {
        val stored = PreferencesHelper.getString(
            StorageKeys.HIJRI_CALENDAR_TYPE,
            HijriCalendarType.UMM_AL_QURA.value
        )
        return if (stored.isNotEmpty()) stored else HijriCalendarType.UMM_AL_QURA.value
    }

    fun saveHijriCalendarType(type: String) {
        PreferencesHelper.setString(StorageKeys.HIJRI_CALENDAR_TYPE, type)
        AppState.bump(StorageKeys.HIJRI_CALENDAR_VERSION)
    }

    fun getHijriCalendarTypeLabel(
        type: String,
        localize: (String) -> String = { it }
    ): String = if (type == HijriCalendarType.TABULAR.value) {
        localize("hijri_calendar_tabular")
    } else {
        localize("hijri_calendar_umm_al_qura")
    }

    fun buildHijriCalendarTypePickerItems(
        current: String,
        localize: (String) -> String = { it }
    ): List<PickerItem> = listOf(
        PickerItem(
            id = HijriCalendarType.UMM_AL_QURA.value,
            label = localize("hijri_calendar_umm_al_qura"),
            selected = current == HijriCalendarType.UMM_AL_QURA.value
        ),
        PickerItem(
            id = HijriCalendarType.TABULAR.value,
            label = localize("hijri_calendar_tabular"),
            selected = current == HijriCalendarType.TABULAR.value
        )
    )

    // ============================================================
    // EVENT PERSPECTIVE
    // ============================================================

    fun getEventPerspective(): String {
        val stored = PreferencesHelper.getString(
            StorageKeys.EVENT_PERSPECTIVE,
            EVENT_PERSPECTIVE_UNIVERSAL
        )
        return if (stored.isNotEmpty()) stored else EVENT_PERSPECTIVE_UNIVERSAL
    }

    /**
     * Persist the sect perspective and bump `event_settings_version`.
     *
     * ArkTS additionally called `EventPerspectiveNotifier.notify()`, a JS-side
     * listener fan-out. On Android the version bump *is* the fan-out: `AppState`
     * is a Compose snapshot map, so writing the counter invalidates every
     * composable that read it — the same consumers the notifier used to wake.
     */
    fun saveEventPerspective(value: String) {
        PreferencesHelper.setString(StorageKeys.EVENT_PERSPECTIVE, value)
        AppState.bump(StorageKeys.EVENT_SETTINGS_VERSION)
    }

    fun getEventPerspectiveLabel(
        value: String,
        localize: (String) -> String = { it }
    ): String = when (value) {
        EVENT_PERSPECTIVE_SUNNI -> localize("event_perspective_sunni")
        EVENT_PERSPECTIVE_SHIA -> localize("event_perspective_shia")
        EVENT_PERSPECTIVE_ALL -> localize("event_perspective_all")
        else -> localize("event_perspective_universal")
    }

    fun buildEventPerspectivePickerItems(
        current: String,
        localize: (String) -> String = { it }
    ): List<PickerItem> = listOf(
        EVENT_PERSPECTIVE_UNIVERSAL,
        EVENT_PERSPECTIVE_SUNNI,
        EVENT_PERSPECTIVE_SHIA,
        EVENT_PERSPECTIVE_ALL
    ).map { value ->
        PickerItem(
            id = value,
            label = getEventPerspectiveLabel(value, localize),
            selected = value == current
        )
    }

    // ============================================================
    // CONTENT TRANSLATION LANGUAGES
    // ============================================================

    fun getQuranTranslationLang(): String =
        contentLanguage(StorageKeys.QURAN_TRANSLATION_LANG)

    fun saveQuranTranslationLang(lang: String) {
        PreferencesHelper.setString(StorageKeys.QURAN_TRANSLATION_LANG, lang)
        AppState.bump(StorageKeys.QURAN_DB_VERSION)
        AppState.tickTabRefresh()
    }

    fun getHadithTranslationLang(): String =
        contentLanguage(StorageKeys.HADITH_TRANSLATION_LANG)

    fun saveHadithTranslationLang(lang: String) {
        PreferencesHelper.setString(StorageKeys.HADITH_TRANSLATION_LANG, lang)
        AppState.tickTabRefresh()
    }

    fun getDuaTranslationLang(): String =
        contentLanguage(StorageKeys.DUA_TRANSLATION_LANG)

    fun saveDuaTranslationLang(lang: String) {
        PreferencesHelper.setString(StorageKeys.DUA_TRANSLATION_LANG, lang)
        AppState.tickTabRefresh()
    }

    /** Raw content-language preference, with the `default` sentinel when unset. */
    private fun contentLanguage(key: String): String {
        val stored = PreferencesHelper.getString(key, CONTENT_LANGUAGE_DEFAULT)
        return if (stored.isNotEmpty()) stored else CONTENT_LANGUAGE_DEFAULT
    }

    // ============================================================
    // VERSION COUNTERS
    // ============================================================

    /**
     * Bump `calc_settings_version`.
     *
     * Called after method, Asr rule, source, high-latitude rule, offsets,
     * rounding, midnight method, polar resolution, Shafaq and custom-angle
     * writes — the exact set the ArkTS `bumpCalcSettingsVersion` call sites cover.
     */
    private fun bumpCalcSettingsVersion() {
        AppState.bump(StorageKeys.CALC_SETTINGS_VERSION)
    }

    private fun bumpLocationVersion() {
        AppState.bump(StorageKeys.LOCATION_VERSION)
    }
}
