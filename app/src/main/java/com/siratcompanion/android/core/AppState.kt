
package com.siratcompanion.android.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.siratcompanion.android.data.prefs.PreferencesHelper

/**
 * The application-wide observable state store.
 *
 * ## Why this exists
 *
 * The HarmonyOS build binds 182 fields with `@StorageLink` to ArkUI's global
 * `AppStorage`, and 164 `@Watch` callbacks react to those bindings. ArkUI
 * invalidates only the components that read a key, so a settings change on the
 * Customize page repaints Home without touching the other three tabs.
 *
 * Compose has no equivalent global store, so this object is the replacement,
 * with two deliberate design choices:
 *
 * 1. **Typed properties for settings the UI reads often** (`themeMode`,
 *    `appTheme`, `language`, `timeFormat`, `breakpoint`, ...). Reading one of
 *    these inside composition subscribes exactly that composable.
 * 2. **A generic `versions` map for change propagation.** The original uses
 *    eleven integer counters — `calc_settings_version`, `location_version`,
 *    `hijri_calendar_version`, … — and bumps one whenever a related setting
 *    changes, because *"an incrementing integer reliably triggers @Watch on
 *    every SDK build, whereas a direct @StorageLink on a string setting can
 *    miss notifications"*.
 *
 *    Keeping the counters means a screen that depends on five calculation
 *    settings can watch one integer instead of five keys, exactly as before.
 *    A composable that reads `version(CALC_SETTINGS_VERSION)` recomposes when
 *    that counter changes — the same guarantee, one subscription.
 *
 * ## Contract
 *
 * - Read state through the public `val` properties, inside a composable.
 * - Mutate through the `set*` helpers, never by writing `PreferencesHelper`
 *   directly from UI. The setters persist *and* bump the right counter, which
 *   is what makes cross-tab propagation work.
 * - Call [reload] once, after `PreferencesHelper` is initialised, to seed the
 *   in-memory state from disk.
 *
 * Each property is backed by a private mutable state so that the public surface
 * is read-only and the `set*` helpers are the single write path. (A public
 * `var` would generate a JVM setter that clashes with those helpers.)
 */
object AppState {

    // ============================================================
    // COMMON SETTINGS
    // ============================================================

    private var _themeMode by mutableStateOf("System")
    /** `Light` / `Dark` / `System`. Resolve via `PageTheme.isDarkFor`. */
    val themeMode: String get() = _themeMode

    private var _appTheme by mutableStateOf("Sirat")
    /** Active preset name, e.g. `Sirat`, `Noor`, `Sahar`, `Bahar`. */
    val appTheme: String get() = _appTheme

    private var _language by mutableStateOf("en")
    /** UI language tag: `en`, `ar`, `bn`, `id`, `tr`, `ur`, `zh`. */
    val language: String get() = _language

    private var _timeFormat by mutableStateOf("System")
    /** `System` / `12h` / `24h`. */
    val timeFormat: String get() = _timeFormat

    private var _translationFont by mutableStateOf("auto")
    val translationFont: String get() = _translationFont

    private var _arabicFont by mutableStateOf("auto")
    val arabicFont: String get() = _arabicFont

    private var _quranScript by mutableStateOf("uthmani")
    val quranScript: String get() = _quranScript

    private var _breakpoint by mutableStateOf("sm")
    /** `xs` / `sm` / `md` / `lg`. */
    val breakpoint: String get() = _breakpoint

    private var _hijriOffset by mutableIntStateOf(0)
    /** Hijri offset in whole days, clamped to ±3 by the calendar layer. */
    val hijriOffset: Int get() = _hijriOffset

    private var _navTargetTab by mutableStateOf("")
    /** Target tab requested by a widget or notification deep link. */
    val navTargetTab: String get() = _navTargetTab

    private var _wizardCompleted by mutableStateOf(false)
    private var _prayerHighlightTarget by mutableStateOf("")
    /** Prayer id requested by a notification/deep link for one-shot highlighting. */
    val prayerHighlightTarget: String get() = _prayerHighlightTarget
    /** `true` once the first-launch wizard has completed. */
    val wizardCompleted: Boolean get() = _wizardCompleted

    // ============================================================
    // VERSION COUNTERS
    // ============================================================

    private val _versions = mutableStateMapOf<String, Int>()

    /**
     * Read a version counter. Reading inside composition subscribes the caller
     * to that counter, which is the intended replacement for `@Watch`.
     */
    fun version(key: String): Int = _versions[key] ?: 0

    /** Bump a counter: persist the new value and invalidate every reader. */
    fun bump(key: String) {
        val next = version(key) + 1
        _versions[key] = next
        PreferencesHelper.setInt(key, next)
    }

    // ============================================================
    // WRITERS
    // ============================================================

    fun setThemeMode(mode: String) {
        _themeMode = mode
        PreferencesHelper.setString(StorageKeys.THEME_MODE, mode)
        tickTabRefresh()
    }

    fun setAppTheme(preset: String) {
        _appTheme = preset
        PreferencesHelper.setString(StorageKeys.APP_THEME, preset)
        tickTabRefresh()
    }

    fun setLanguage(lang: String) {
        _language = lang
        PreferencesHelper.setString(StorageKeys.LANGUAGE, lang)
        tickTabRefresh()
    }

    fun setTimeFormat(format: String) {
        _timeFormat = format
        PreferencesHelper.setString(StorageKeys.TIME_FORMAT, format)
        bump(StorageKeys.CALC_SETTINGS_VERSION)
    }

    fun setTranslationFont(value: String) {
        _translationFont = value
        PreferencesHelper.setString(StorageKeys.TRANSLATION_FONT_FAMILY, value)
          bump(StorageKeys.QURAN_DB_VERSION)
        tickTabRefresh()
    }

    fun setArabicFont(value: String) {
        _arabicFont = value
        PreferencesHelper.setString(StorageKeys.ARABIC_FONT_FAMILY, value)
          bump(StorageKeys.QURAN_DB_VERSION)
        tickTabRefresh()
    }

    fun setQuranScript(value: String) {
        _quranScript = value
        PreferencesHelper.setString(StorageKeys.ACTIVE_QURAN_SCRIPT, value)
        bump(StorageKeys.QURAN_DB_VERSION)
        tickTabRefresh()
    }

    fun setBreakpoint(bp: String) {
        _breakpoint = bp
        PreferencesHelper.setString(StorageKeys.BREAKPOINT, bp)
    }

    fun setHijriOffset(days: Int) {
        val clamped = days.coerceIn(-3, 3)
        _hijriOffset = clamped
        PreferencesHelper.setInt(StorageKeys.HIJRI_OFFSET, clamped)
        bump(StorageKeys.HIJRI_CALENDAR_VERSION)
    }

    fun setNavTargetTab(tab: String) {
        _navTargetTab = tab
        PreferencesHelper.setString(StorageKeys.NAV_TARGET_TAB, tab)
    }

    fun setPrayerHighlightTarget(prayerId: String) {
        _prayerHighlightTarget = prayerId
    }

    fun consumePrayerHighlightTarget() {
        _prayerHighlightTarget = ""
    }

    fun setWizardCompleted(completed: Boolean) {
        _wizardCompleted = completed
        PreferencesHelper.setBoolean(StorageKeys.WIZARD_COMPLETED, completed)
    }

    /** Notify the tree that the app returned to the foreground. */
    fun tickForeground() = bump(StorageKeys.APP_FOREGROUND_TICK)

    /** Ask every mounted tab to re-read its data. */
    fun tickTabRefresh() = bump(StorageKeys.TAB_REFRESH_TICK)

    // ============================================================
    // SEEDING
    // ============================================================

    /** Counters that must exist so their first read is stable. */
    private val VERSION_KEYS = listOf(
        StorageKeys.CALC_SETTINGS_VERSION,
        StorageKeys.LOCATION_VERSION,
        StorageKeys.HIJRI_CALENDAR_VERSION,
        StorageKeys.EVENT_SETTINGS_VERSION,
        StorageKeys.PRAYER_STATE_VERSION,
        StorageKeys.TASBIH_STATE_VERSION,
        StorageKeys.RAMADAN_STATE_VERSION,
        StorageKeys.CUSTOM_EVENTS_VERSION,
        StorageKeys.DUA_BINDINGS_VERSION,
        StorageKeys.TAB_REFRESH_TICK,
        StorageKeys.APP_FOREGROUND_TICK,
    )

    /**
     * Seed the in-memory state from preferences.
     *
     * Safe to call more than once; the second call is a refresh. Call it on
     * `Application.onCreate` and again after a configuration change that may
     * have moved the breakpoint.
     */
    fun reload() {
        _themeMode = PreferencesHelper.getString(StorageKeys.THEME_MODE, "System")
        _appTheme = PreferencesHelper.getString(StorageKeys.APP_THEME, "Sirat")
        _language = PreferencesHelper.getString(StorageKeys.LANGUAGE, "en")
        _timeFormat = PreferencesHelper.getString(StorageKeys.TIME_FORMAT, "System")
        _translationFont = PreferencesHelper.getString(StorageKeys.TRANSLATION_FONT_FAMILY, "auto")
        _arabicFont = PreferencesHelper.getString(StorageKeys.ARABIC_FONT_FAMILY, "auto")
        _quranScript = PreferencesHelper.getString(StorageKeys.ACTIVE_QURAN_SCRIPT, "uthmani")
        _breakpoint = PreferencesHelper.getString(StorageKeys.BREAKPOINT, "sm")
        _hijriOffset = PreferencesHelper.getInt(StorageKeys.HIJRI_OFFSET, 0).coerceIn(-3, 3)
        _navTargetTab = PreferencesHelper.getString(StorageKeys.NAV_TARGET_TAB, "")
        _wizardCompleted = PreferencesHelper.getBoolean(StorageKeys.WIZARD_COMPLETED, false)

        VERSION_KEYS.forEach { key ->
            _versions[key] = PreferencesHelper.getInt(key, 0)
        }
    }
}
