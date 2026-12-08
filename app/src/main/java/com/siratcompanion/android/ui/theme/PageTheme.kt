package com.siratcompanion.android.ui.theme

import android.content.res.Configuration
import com.siratcompanion.android.SiratApplication
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper

/**
 * Theme orchestration, ported from `entry/src/main/ets/core/PageTheme.ets`.
 *
 * ## The project rule (preserved verbatim)
 *
 * `PageTheme.isDarkFor(themeMode)` is the only sanctioned way for the UI to
 * decide whether the dark palette is in effect. It honours the user's
 * Light / Dark / System choice. [isSystemDark] reports the OS setting only and
 * must never be used to pick a palette: a user who picked Light while the OS
 * is dark must still see the light palette (README, "Theming" and
 * "Contributing → Code Style").
 *
 * ## Android equivalents of the HarmonyOS plumbing
 *
 *  - `mediaquery.matchMediaSync('(dark-mode: true)')` → [isSystemDark], reading
 *    `Configuration.UI_MODE_NIGHT_MASK`. Compose call sites additionally pass
 *    [LocalConfiguration][androidx.compose.ui.platform.LocalConfiguration] into
 *    [isSystemDark] so a night-mode change recomposes naturally; no manual
 *    media-query listener is required.
 *  - `PageTheme.installSystemListener / uninstallSystemListener` are therefore
 *    **not ported**. Compose's configuration observation replaces both, and a
 *    listener that writes into a `mutableStateOf` would be a second, competing
 *    source of truth. [SiratTheme] wires the configuration read.
 *  - `PageTheme.applyColorMode(mode, context)` is **not ported**. It calls
 *    `ApplicationContext.setColorMode()` so ArkUI's native overlays
 *    (`bindSheet`, `Menu`, dialogs) adapt; Android's native dialogs already
 *    follow the Activity theme, and forcing an app-wide night mode would
 *    require AppCompat / UiModeManager (API 31+) — outside the allowed
 *    dependency set and redundant, because palette resolution never consults
 *    the OS state for an explicit Light/Dark choice.
 *  - `AppStorage` → [PreferencesHelper]. Theme changes propagate to Compose
 *    through [PreferencesHelper.revision], read by [SiratTheme]; screens that
 *    need to observe inside their own body can read `PreferencesHelper.revision`
 *    or use `PreferencesHelper.addListener`.
 */
object PageTheme {

    /**
     * True when the operating system itself is in dark mode.
     *
     * NOTE: OS setting only. It does NOT account for the user's Light / Dark /
     * System choice. Use [isDarkFor] anywhere the UI needs to know which
     * palette is actually in effect.
     *
     * Returns `false` when called before `Application.onCreate` (the lateinit
     * [SiratApplication.instance] is not initialised yet), matching the ArkTS
     * implementation's `catch { return false }`.
     */
    fun isSystemDark(): Boolean = try {
        isSystemDark(SiratApplication.instance.resources.configuration)
    } catch (t: Throwable) {
        false
    }

    /**
     * [isSystemDark] for an explicit [Configuration] — the overload Compose
     * call sites use with `LocalConfiguration.current` so the read is
     * snapshot-tracked.
     */
    fun isSystemDark(configuration: Configuration): Boolean =
        (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    /**
     * Resolve whether the effective theme is dark, honouring the user's
     * Light / Dark / System choice.
     *
     * Use this instead of [isSystemDark] anywhere the UI needs to pick a
     * palette. A user who picked Light while the OS is Dark must still see the
     * light palette.
     *
     * @param systemDark pre-resolved OS state; defaults to [isSystemDark].
     */
    fun isDarkFor(themeMode: String, systemDark: Boolean = isSystemDark()): Boolean {
        if (themeMode == ThemeMode.DARK.value) return true
        if (themeMode == ThemeMode.LIGHT.value) return false
        return systemDark
    }

    /**
     * The [ThemeColors] for the current settings.
     *
     * @param themeMode  persisted `theme_mode` value
     * @param preset     persisted `app_theme_preset` value
     * @param systemDark OS night-mode state (pass the Compose-resolved value
     *                   from `LocalConfiguration` when calling inside
     *                   composition so night-mode changes recompose)
     */
    fun compute(
        themeMode: String = currentThemeMode(),
        preset: String = currentPreset(),
        systemDark: Boolean = isSystemDark()
    ): ThemeColors = Theme.getColors(themeMode, systemDark, preset)

    /**
     * Persisted theme mode, read on every call.
     *
     * `theme_mode` is the live mirror every screen observes, so it wins. If it
     * is absent, `theme_mode_override` is used — that is the key the HarmonyOS
     * build treats as authoritative and migrates from; reading it second keeps
     * a backup restored from that build working. Default: `System`.
     */
    fun currentThemeMode(): String {
        val live = PreferencesHelper.getString(StorageKeys.THEME_MODE, "")
        if (live.isNotEmpty()) return live

        val override = PreferencesHelper.getString(StorageKeys.THEME_OVERRIDE, "")
        if (override.isNotEmpty()) return override

        return ThemeMode.SYSTEM.value
    }

    /** Persisted preset, read on every call. Default: `Sirat`. */
    fun currentPreset(): String {
        val value = PreferencesHelper.getString(
            StorageKeys.APP_THEME,
            ThemePreset.SIRAT.value
        )
        return if (value.isNotEmpty()) value else ThemePreset.SIRAT.value
    }
}
