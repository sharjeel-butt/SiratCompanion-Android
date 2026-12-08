package com.siratcompanion.android.ui.theme
import com.siratcompanion.android.core.AppState

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalConfiguration
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.data.prefs.PreferencesHelper.revision

/**
 * Design-system core, ported 1:1 from `entry/src/main/ets/core/Theme.ets`.
 *
 * ## What is preserved verbatim
 *
 *  - All five presets (`SIRAT`, `CURRENT`, `HARMONY_7`, `HARMONY_6`, `HARMONY_5`)
 *    in light and dark. Every [ThemeColors] field is copied, including the
 *    `rgba()` tints, borders, overlays, shadows and category accents. Hex
 *    strings became exact ARGB `0xFFRRGGBB` literals; `rgba(r,g,b,a)` strings
 *    became [rgba] calls that keep the same 8-bit channels and the same decimal
 *    alpha (not a re-quantised 8-bit alpha).
 *  - The persisted string values on [ThemePreset] (`"Sirat"`, `"Current"`,
 *    `"Harmony7"`, `"Harmony6"`, `"Harmony5"`) and on [ThemeMode]
 *    (`"Light"`, `"Dark"`, `"System"`). These are the values stored under
 *    `app_theme_preset` / `theme_mode`; renaming them would silently reset a
 *    user's chosen theme.
 *  - The spacing / radius scale on [Theme] (8 / 16 / 24).
 *
 * ## Android-specific additions (no HarmonyOS counterpart)
 *
 *  - [ThemeColors.toColorScheme] projects the palette onto a Material 3
 *    [ColorScheme]. `ThemeColors` has no container/outline roles, so those are
 *    derived from the palette's own tint and border tokens (see the mapping
 *    below); no colour value is invented beyond a wash of [ThemeColors.statusExpress]
 *    for `errorContainer`, which has no source token.
 *  - [SiratTheme] is the single call that wraps Compose content. It recomposes
 *    when the theme preferences change because [PreferencesHelper.revision] is
 *    a Compose snapshot value, and when the system night mode changes because
 *    it reads [LocalConfiguration].
 *
 * ## MaterialHelper.ets — deliberately not ported
 *
 * HarmonyOS 7 "immersive material" (`uiMaterial`, `hdsMaterial`, `BlurStyle`,
 * `SheetOptions`) is ArkUI-native. The source already reports
 * `isImmersiveSupported() == false` and `shouldUseSystemMaterial() == false`
 * for every device, and its `buildSheetOptions` only wires ArkUI sheet options
 * together. Android's equivalents are the Material 3 surface tokens plus
 * `Modifier.background` / `graphicsLayer` at the call site; there is no
 * capability-independent logic in that file to carry over, so no
 * `MaterialHelper.kt` is written.
 */
enum class ThemeMode(val value: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("System");

    companion object {
        /** Unknown / missing stored values resolve to [SYSTEM], as in ArkTS. */
        fun fromValue(value: String?): ThemeMode =
            entries.firstOrNull { it.value == value } ?: SYSTEM
    }
}

/**
 * App-level colour identity, orthogonal to [ThemeMode].
 *
 * The comments left on the palette factories in `Theme.ets` call the last four
 * presets Noor / Sahar / Bahar, while their persisted identifiers are
 * `Harmony7` / `Harmony6` / `Harmony5`. Both names are kept: the enum entries
 * and their values are the storage identifiers, the palette factory names are
 * the ArkTS names.
 */
enum class ThemePreset(val value: String) {
    SIRAT("Sirat"),
    CURRENT("Current"),
    HARMONY_7("Harmony7"),
    HARMONY_6("Harmony6"),
    HARMONY_5("Harmony5");

    companion object {
        /** Unknown / missing stored values resolve to [SIRAT], as in ArkTS. */
        fun fromValue(value: String?): ThemePreset =
            entries.firstOrNull { it.value == value } ?: SIRAT
    }
}

// ============================================================
// COLOUR CONSTRUCTION
// ============================================================

/** Exact ARGB literal, e.g. `argb(0xFFF0F4FA)`. */
private fun argb(value: Long): Color = Color(value.toInt())

/**
 * CSS `rgba(r,g,b,a)` equivalent.
 *
 * The channels are 8-bit ints and the alpha is the same decimal fraction the
 * ArkTS source stores (0.04, 0.07, ...), so a palette field compares equal to
 * the source string rather than to a rounded `alpha * 255` byte.
 */
private fun rgba(red: Int, green: Int, blue: Int, alpha: Float): Color =
    Color(
        red = red / 255f,
        green = green / 255f,
        blue = blue / 255f,
        alpha = alpha
    )

// ============================================================
// THEME COLORS
// ============================================================

/**
 * Full colour token set for one preset in one mode.
 *
 * Defaults are exactly the Sirat light palette (`new ThemeColors()` in ArkTS IS
 * the Sirat light palette). [Palettes.siratLight] therefore returns
 * `ThemeColors()`; every other factory passes every field explicitly, matching
 * the source's "start from defaults, then override every field" shape without
 * silently relying on an inherited value.
 */
data class ThemeColors(
    val primaryGreen: Color = argb(0xFFF0F4FA),
    val cardDark: Color = argb(0xFFFFFFFF),
    val cardMuted: Color = argb(0xFFEDF2F9),
    val accentGold: Color = argb(0xFF3D7BF7),
    val accentGoldLight: Color = argb(0xFF6B9BFF),
    val textWhite: Color = argb(0xFF16181D),
    val textLight: Color = argb(0xFF4A4F58),
    val textMuted: Color = argb(0xFF7A8089),
    val textOnAccent: Color = argb(0xFFFFFFFF),
    val statusPray: Color = argb(0xFF3D7BF7),
    val statusExpress: Color = argb(0xFFF5A623),
    val tintSubtle: Color = rgba(61, 123, 247, 0.04f),
    val tintSoft: Color = rgba(61, 123, 247, 0.07f),
    val tintMedium: Color = rgba(61, 123, 247, 0.10f),
    val tintStrong: Color = rgba(61, 123, 247, 0.14f),
    val borderSoft: Color = rgba(61, 123, 247, 0.08f),
    val borderMedium: Color = rgba(61, 123, 247, 0.12f),
    val borderStrong: Color = rgba(61, 123, 247, 0.18f),
    val overlayDim: Color = rgba(22, 24, 29, 0.38f),
    val overlayDimSoft: Color = rgba(0, 0, 0, 0.10f),
    val shadowCard: Color = rgba(22, 24, 29, 0.05f),
    val shadowFloating: Color = rgba(22, 24, 29, 0.14f),
    val placeholder: Color = rgba(22, 24, 29, 0.30f),
    val dialogCancel: Color = argb(0xFF7A8089),
    val categoryPrayerTimes: Color = argb(0xFF3D7BF7),
    val categoryUICustomization: Color = argb(0xFF00A0C6),
    val categoryAppearance: Color = argb(0xFF7C3AED),
    val categoryCounter: Color = argb(0xFF3D7BF7),
    val categoryAbout: Color = argb(0xFFF5A623),
    val categoryHijriCalendar: Color = argb(0xFF06B6D4),
    val categoryNotifications: Color = argb(0xFFF97316)
)

// ============================================================
// PALETTES
// ============================================================

object Palettes {

    // ----------------------------------------------------------
    // SIRAT — default. HarmonyOS 7 aesthetic.
    // Bright blue accent, near-black text, soft light-blue tinted
    // surfaces, minimal borders. Modelled on the system Data Clone
    // and Manage Storage screens.
    // ----------------------------------------------------------

    fun siratLight(): ThemeColors = ThemeColors()

    fun siratDark(): ThemeColors = ThemeColors(
        primaryGreen = argb(0xFF0A0D14),
        cardDark = argb(0xFF171D26),
        cardMuted = argb(0xFF212A36),
        accentGold = argb(0xFF6B9BFF),
        accentGoldLight = argb(0xFF8FB6FF),
        textWhite = argb(0xFFF5F7FA),
        textLight = argb(0xFFB5BDC9),
        textMuted = argb(0xFF7A8290),
        textOnAccent = argb(0xFF0A0D14),
        statusPray = argb(0xFF6B9BFF),
        statusExpress = argb(0xFFFBBF24),
        tintSubtle = rgba(107, 155, 255, 0.06f),
        tintSoft = rgba(107, 155, 255, 0.10f),
        tintMedium = rgba(107, 155, 255, 0.15f),
        tintStrong = rgba(107, 155, 255, 0.20f),
        borderSoft = rgba(107, 155, 255, 0.15f),
        borderMedium = rgba(107, 155, 255, 0.22f),
        borderStrong = rgba(107, 155, 255, 0.30f),
        overlayDim = rgba(0, 0, 0, 0.68f),
        overlayDimSoft = rgba(255, 255, 255, 0.14f),
        shadowCard = rgba(0, 0, 0, 0.45f),
        shadowFloating = rgba(0, 0, 0, 0.58f),
        placeholder = rgba(245, 247, 250, 0.36f),
        dialogCancel = argb(0xFF7A8290),
        categoryPrayerTimes = argb(0xFF6B9BFF),
        categoryUICustomization = argb(0xFF22D3EE),
        categoryAppearance = argb(0xFFA78BFA),
        categoryCounter = argb(0xFF38BDF8),
        categoryAbout = argb(0xFFFBBF24),
        categoryHijriCalendar = argb(0xFF22D3EE),
        categoryNotifications = argb(0xFFFB923C)
    )

    // ----------------------------------------------------------
    // SIRAT CLASSIC (persisted as "Current") — warm cream + deep green
    // ----------------------------------------------------------

    fun currentLight(): ThemeColors = ThemeColors(
        primaryGreen = argb(0xFFF5F2EC),
        cardDark = argb(0xFFFFFFFF),
        cardMuted = argb(0xFFEAE6DE),
        accentGold = argb(0xFF0F5132),
        accentGoldLight = argb(0xFF1E7A4E),
        textWhite = argb(0xFF1A1A1A),
        textLight = argb(0xFF3F3F3F),
        textMuted = argb(0xFF7A7A7A),
        textOnAccent = argb(0xFFFFFFFF),
        statusPray = argb(0xFF4CAF50),
        statusExpress = argb(0xFFFF9800),
        tintSubtle = rgba(15, 81, 50, 0.04f),
        tintSoft = rgba(15, 81, 50, 0.06f),
        tintMedium = rgba(15, 81, 50, 0.08f),
        tintStrong = rgba(15, 81, 50, 0.10f),
        borderSoft = rgba(15, 81, 50, 0.10f),
        borderMedium = rgba(15, 81, 50, 0.12f),
        borderStrong = rgba(15, 81, 50, 0.18f),
        overlayDim = rgba(0, 0, 0, 0.35f),
        overlayDimSoft = rgba(0, 0, 0, 0.15f),
        shadowCard = rgba(0, 0, 0, 0.06f),
        shadowFloating = rgba(0, 0, 0, 0.15f),
        placeholder = rgba(0, 0, 0, 0.35f),
        dialogCancel = argb(0xFF666666),
        categoryPrayerTimes = argb(0xFF0F5132),
        categoryUICustomization = argb(0xFF4CAF50),
        categoryAppearance = argb(0xFF9C88FF),
        categoryCounter = argb(0xFF4CC9F0),
        categoryAbout = argb(0xFFF4A261),
        categoryHijriCalendar = argb(0xFF06B6D4),
        categoryNotifications = argb(0xFFF59E0B)
    )

    fun currentDark(): ThemeColors = ThemeColors(
        primaryGreen = argb(0xFF0B1220),
        cardDark = argb(0xFF141B2E),
        cardMuted = argb(0xFF1E2840),
        accentGold = argb(0xFF4ADE80),
        accentGoldLight = argb(0xFF86EFAC),
        textWhite = argb(0xFFF1F5F9),
        textLight = argb(0xFFCBD5E1),
        textMuted = argb(0xFF94A3B8),
        textOnAccent = argb(0xFF0B1220),
        statusPray = argb(0xFF4ADE80),
        statusExpress = argb(0xFFFBBF24),
        tintSubtle = rgba(74, 222, 128, 0.06f),
        tintSoft = rgba(74, 222, 128, 0.10f),
        tintMedium = rgba(74, 222, 128, 0.14f),
        tintStrong = rgba(74, 222, 128, 0.18f),
        borderSoft = rgba(74, 222, 128, 0.15f),
        borderMedium = rgba(74, 222, 128, 0.20f),
        borderStrong = rgba(74, 222, 128, 0.28f),
        overlayDim = rgba(0, 0, 0, 0.65f),
        overlayDimSoft = rgba(255, 255, 255, 0.15f),
        shadowCard = rgba(0, 0, 0, 0.40f),
        shadowFloating = rgba(0, 0, 0, 0.55f),
        placeholder = rgba(255, 255, 255, 0.40f),
        dialogCancel = argb(0xFF94A3B8),
        categoryPrayerTimes = argb(0xFF4ADE80),
        categoryUICustomization = argb(0xFF4ADE80),
        categoryAppearance = argb(0xFFA78BFA),
        categoryCounter = argb(0xFF38BDF8),
        categoryAbout = argb(0xFFFBBF24),
        categoryHijriCalendar = argb(0xFF22D3EE),
        categoryNotifications = argb(0xFFFBBF24)
    )

    // ----------------------------------------------------------
    // NOOR (persisted as "Harmony7") — vibrant violet
    // ----------------------------------------------------------

    fun harmony7Light(): ThemeColors = ThemeColors(
        primaryGreen = argb(0xFFF3F3F9),
        cardDark = argb(0xFFFFFFFF),
        cardMuted = argb(0xFFE7E7F2),
        accentGold = argb(0xFF6D28D9),
        accentGoldLight = argb(0xFF8B5CF6),
        textWhite = argb(0xFF16111F),
        textLight = argb(0xFF332B45),
        textMuted = argb(0xFF6E6480),
        textOnAccent = argb(0xFFFFFFFF),
        statusPray = argb(0xFF6D28D9),
        statusExpress = argb(0xFFF59E0B),
        tintSubtle = rgba(109, 40, 217, 0.04f),
        tintSoft = rgba(109, 40, 217, 0.06f),
        tintMedium = rgba(109, 40, 217, 0.09f),
        tintStrong = rgba(109, 40, 217, 0.12f),
        borderSoft = rgba(109, 40, 217, 0.10f),
        borderMedium = rgba(109, 40, 217, 0.14f),
        borderStrong = rgba(109, 40, 217, 0.20f),
        overlayDim = rgba(22, 17, 31, 0.38f),
        overlayDimSoft = rgba(0, 0, 0, 0.12f),
        shadowCard = rgba(22, 17, 31, 0.06f),
        shadowFloating = rgba(22, 17, 31, 0.16f),
        placeholder = rgba(22, 17, 31, 0.32f),
        dialogCancel = argb(0xFF6E6480),
        categoryPrayerTimes = argb(0xFF6D28D9),
        categoryUICustomization = argb(0xFF06B6D4),
        categoryAppearance = argb(0xFFDB2777),
        categoryCounter = argb(0xFF0EA5E9),
        categoryAbout = argb(0xFFF59E0B),
        categoryHijriCalendar = argb(0xFF14B8A6),
        categoryNotifications = argb(0xFFF97316)
    )

    fun harmony7Dark(): ThemeColors = ThemeColors(
        primaryGreen = argb(0xFF0B0916),
        cardDark = argb(0xFF181428),
        cardMuted = argb(0xFF231D38),
        accentGold = argb(0xFFA78BFA),
        accentGoldLight = argb(0xFFC4B5FD),
        textWhite = argb(0xFFF1ECFF),
        textLight = argb(0xFFC8C0E0),
        textMuted = argb(0xFF8981A0),
        textOnAccent = argb(0xFF0B0916),
        statusPray = argb(0xFFA78BFA),
        statusExpress = argb(0xFFFBBF24),
        tintSubtle = rgba(167, 139, 250, 0.06f),
        tintSoft = rgba(167, 139, 250, 0.10f),
        tintMedium = rgba(167, 139, 250, 0.15f),
        tintStrong = rgba(167, 139, 250, 0.20f),
        borderSoft = rgba(167, 139, 250, 0.15f),
        borderMedium = rgba(167, 139, 250, 0.22f),
        borderStrong = rgba(167, 139, 250, 0.30f),
        overlayDim = rgba(0, 0, 0, 0.68f),
        overlayDimSoft = rgba(255, 255, 255, 0.14f),
        shadowCard = rgba(0, 0, 0, 0.45f),
        shadowFloating = rgba(0, 0, 0, 0.58f),
        placeholder = rgba(241, 236, 255, 0.36f),
        dialogCancel = argb(0xFF8981A0),
        categoryPrayerTimes = argb(0xFFA78BFA),
        categoryUICustomization = argb(0xFF22D3EE),
        categoryAppearance = argb(0xFFF472B6),
        categoryCounter = argb(0xFF38BDF8),
        categoryAbout = argb(0xFFFBBF24),
        categoryHijriCalendar = argb(0xFF2DD4BF),
        categoryNotifications = argb(0xFFFB923C)
    )

    // ----------------------------------------------------------
    // SAHAR (persisted as "Harmony6") — golden amber
    // ----------------------------------------------------------

    fun harmony6Light(): ThemeColors = ThemeColors(
        primaryGreen = argb(0xFFF7F4EE),
        cardDark = argb(0xFFFFFFFF),
        cardMuted = argb(0xFFEDE6D9),
        accentGold = argb(0xFFB45309),
        accentGoldLight = argb(0xFFD97706),
        textWhite = argb(0xFF1F1810),
        textLight = argb(0xFF3F3423),
        textMuted = argb(0xFF7A6E58),
        textOnAccent = argb(0xFFFFFFFF),
        statusPray = argb(0xFFB45309),
        statusExpress = argb(0xFFDC2626),
        tintSubtle = rgba(180, 83, 9, 0.04f),
        tintSoft = rgba(180, 83, 9, 0.06f),
        tintMedium = rgba(180, 83, 9, 0.09f),
        tintStrong = rgba(180, 83, 9, 0.12f),
        borderSoft = rgba(180, 83, 9, 0.10f),
        borderMedium = rgba(180, 83, 9, 0.14f),
        borderStrong = rgba(180, 83, 9, 0.20f),
        overlayDim = rgba(31, 24, 16, 0.38f),
        overlayDimSoft = rgba(0, 0, 0, 0.12f),
        shadowCard = rgba(31, 24, 16, 0.06f),
        shadowFloating = rgba(31, 24, 16, 0.16f),
        placeholder = rgba(31, 24, 16, 0.32f),
        dialogCancel = argb(0xFF7A6E58),
        categoryPrayerTimes = argb(0xFFB45309),
        categoryUICustomization = argb(0xFFEA580C),
        categoryAppearance = argb(0xFFBE123C),
        categoryCounter = argb(0xFF0284C7),
        categoryAbout = argb(0xFF65A30D),
        categoryHijriCalendar = argb(0xFF0D9488),
        categoryNotifications = argb(0xFFDC2626)
    )

    fun harmony6Dark(): ThemeColors = ThemeColors(
        primaryGreen = argb(0xFF14100A),
        cardDark = argb(0xFF1F1A12),
        cardMuted = argb(0xFF2A2318),
        accentGold = argb(0xFFFBBF24),
        accentGoldLight = argb(0xFFFCD34D),
        textWhite = argb(0xFFFDF6E3),
        textLight = argb(0xFFD4C5A8),
        textMuted = argb(0xFF92815E),
        textOnAccent = argb(0xFF14100A),
        statusPray = argb(0xFFFBBF24),
        statusExpress = argb(0xFFF87171),
        tintSubtle = rgba(251, 191, 36, 0.06f),
        tintSoft = rgba(251, 191, 36, 0.10f),
        tintMedium = rgba(251, 191, 36, 0.15f),
        tintStrong = rgba(251, 191, 36, 0.20f),
        borderSoft = rgba(251, 191, 36, 0.15f),
        borderMedium = rgba(251, 191, 36, 0.22f),
        borderStrong = rgba(251, 191, 36, 0.30f),
        overlayDim = rgba(0, 0, 0, 0.68f),
        overlayDimSoft = rgba(255, 255, 255, 0.14f),
        shadowCard = rgba(0, 0, 0, 0.45f),
        shadowFloating = rgba(0, 0, 0, 0.58f),
        placeholder = rgba(253, 246, 227, 0.36f),
        dialogCancel = argb(0xFF92815E),
        categoryPrayerTimes = argb(0xFFFBBF24),
        categoryUICustomization = argb(0xFFFB923C),
        categoryAppearance = argb(0xFFF472B6),
        categoryCounter = argb(0xFF38BDF8),
        categoryAbout = argb(0xFFA3E635),
        categoryHijriCalendar = argb(0xFF2DD4BF),
        categoryNotifications = argb(0xFFF87171)
    )

    // ----------------------------------------------------------
    // BAHAR (persisted as "Harmony5") — cool teal
    // ----------------------------------------------------------

    fun harmony5Light(): ThemeColors = ThemeColors(
        primaryGreen = argb(0xFFF4F7F7),
        cardDark = argb(0xFFFFFFFF),
        cardMuted = argb(0xFFE8EEEE),
        accentGold = argb(0xFF0D7878),
        accentGoldLight = argb(0xFF14A0A0),
        textWhite = argb(0xFF0D1A1A),
        textLight = argb(0xFF2F3D3D),
        textMuted = argb(0xFF647272),
        textOnAccent = argb(0xFFFFFFFF),
        statusPray = argb(0xFF0D7878),
        statusExpress = argb(0xFFEA580C),
        tintSubtle = rgba(13, 120, 120, 0.04f),
        tintSoft = rgba(13, 120, 120, 0.06f),
        tintMedium = rgba(13, 120, 120, 0.09f),
        tintStrong = rgba(13, 120, 120, 0.12f),
        borderSoft = rgba(13, 120, 120, 0.10f),
        borderMedium = rgba(13, 120, 120, 0.14f),
        borderStrong = rgba(13, 120, 120, 0.20f),
        overlayDim = rgba(13, 26, 26, 0.38f),
        overlayDimSoft = rgba(0, 0, 0, 0.12f),
        shadowCard = rgba(13, 26, 26, 0.06f),
        shadowFloating = rgba(13, 26, 26, 0.16f),
        placeholder = rgba(13, 26, 26, 0.32f),
        dialogCancel = argb(0xFF647272),
        categoryPrayerTimes = argb(0xFF0D7878),
        categoryUICustomization = argb(0xFF0891B2),
        categoryAppearance = argb(0xFF6366F1),
        categoryCounter = argb(0xFF0284C7),
        categoryAbout = argb(0xFFD97706),
        categoryHijriCalendar = argb(0xFF059669),
        categoryNotifications = argb(0xFFEA580C)
    )

    fun harmony5Dark(): ThemeColors = ThemeColors(
        primaryGreen = argb(0xFF0A1414),
        cardDark = argb(0xFF132020),
        cardMuted = argb(0xFF1C2A2A),
        accentGold = argb(0xFF2DD4BF),
        accentGoldLight = argb(0xFF5EEAD4),
        textWhite = argb(0xFFEFFCFA),
        textLight = argb(0xFFB8CCC8),
        textMuted = argb(0xFF7A8D8A),
        textOnAccent = argb(0xFF0A1414),
        statusPray = argb(0xFF2DD4BF),
        statusExpress = argb(0xFFFB923C),
        tintSubtle = rgba(45, 212, 191, 0.06f),
        tintSoft = rgba(45, 212, 191, 0.10f),
        tintMedium = rgba(45, 212, 191, 0.15f),
        tintStrong = rgba(45, 212, 191, 0.20f),
        borderSoft = rgba(45, 212, 191, 0.15f),
        borderMedium = rgba(45, 212, 191, 0.22f),
        borderStrong = rgba(45, 212, 191, 0.30f),
        overlayDim = rgba(0, 0, 0, 0.68f),
        overlayDimSoft = rgba(255, 255, 255, 0.14f),
        shadowCard = rgba(0, 0, 0, 0.45f),
        shadowFloating = rgba(0, 0, 0, 0.58f),
        placeholder = rgba(239, 252, 250, 0.36f),
        dialogCancel = argb(0xFF7A8D8A),
        categoryPrayerTimes = argb(0xFF2DD4BF),
        categoryUICustomization = argb(0xFF22D3EE),
        categoryAppearance = argb(0xFFA78BFA),
        categoryCounter = argb(0xFF38BDF8),
        categoryAbout = argb(0xFFFBBF24),
        categoryHijriCalendar = argb(0xFF34D399),
        categoryNotifications = argb(0xFFFB923C)
    )
}


private data class AppThemeConfig(
    val lightBg: Color, val lightSurface: Color, val lightAccent: Color, val lightText: Color,
    val darkBg: Color, val darkSurface: Color, val darkAccent: Color, val darkText: Color
)

private val appThemeConfigs: Map<String, AppThemeConfig> = mapOf(
    "sirat" to AppThemeConfig(argb(0xFFF0F4FA),argb(0xFFFFFFFF),argb(0xFF1DB954),argb(0xFF16181D),argb(0xFF0A0D14),argb(0xFF171D26),argb(0xFF1DB954),argb(0xFFF5F7FA)),
    "charcoal" to AppThemeConfig(argb(0xFFF5F5F5),argb(0xFFFFFFFF),argb(0xFF333333),argb(0xFF111111),argb(0xFF121212),argb(0xFF1E1E1E),argb(0xFF888888),argb(0xFFEEEEEE)),
    "sky" to AppThemeConfig(argb(0xFFF0F8FF),argb(0xFFFFFFFF),argb(0xFF00A8FF),argb(0xFF102A43),argb(0xFF0B132B),argb(0xFF1C2541),argb(0xFF00A8FF),argb(0xFFE0E1DD)),
    "amethyst" to AppThemeConfig(argb(0xFFF8F0FC),argb(0xFFFFFFFF),argb(0xFFB158D6),argb(0xFF2D1B36),argb(0xFF1A1025),argb(0xFF2D1B36),argb(0xFFB158D6),argb(0xFFF3E8F9)),
    "rose" to AppThemeConfig(argb(0xFFFFF0F5),argb(0xFFFFFFFF),argb(0xFFE91E63),argb(0xFF2C0A1A),argb(0xFF240711),argb(0xFF3D0C1E),argb(0xFFE91E63),argb(0xFFFCE4EC)),
    "cobalt" to AppThemeConfig(argb(0xFFF0F4FF),argb(0xFFFFFFFF),argb(0xFF2B6DE6),argb(0xFF0A1A3A),argb(0xFF0A1224),argb(0xFF152244),argb(0xFF2B6DE6),argb(0xFFE6EEFF)),
    "navy" to AppThemeConfig(argb(0xFFF0F4F8),argb(0xFFFFFFFF),argb(0xFF0F4C81),argb(0xFF0A1D2E),argb(0xFF081524),argb(0xFF0F2236),argb(0xFF0F4C81),argb(0xFFE6F0FA)),
    "violet" to AppThemeConfig(argb(0xFFF5F0FF),argb(0xFFFFFFFF),argb(0xFF6A4C93),argb(0xFF1D1130),argb(0xFF130D22),argb(0xFF1F1438),argb(0xFF6A4C93),argb(0xFFEAE2F8)),
    "lime" to AppThemeConfig(argb(0xFFF4FAF0),argb(0xFFFFFFFF),argb(0xFF7CB342),argb(0xFF1A2E0B),argb(0xFF0F1A08),argb(0xFF1A2E0B),argb(0xFF7CB342),argb(0xFFE8F5E1)),
    "teal" to AppThemeConfig(argb(0xFFF0FAFA),argb(0xFFFFFFFF),argb(0xFF009688),argb(0xFF0A2624),argb(0xFF0A1A18),argb(0xFF0F2B28),argb(0xFF009688),argb(0xFFE0F2F0)),
    "pine" to AppThemeConfig(argb(0xFFF2F7F6),argb(0xFFFFFFFF),argb(0xFF00796B),argb(0xFF0D211E),argb(0xFF0B1716),argb(0xFF122521),argb(0xFF00796B),argb(0xFFE0F0EC)),
    "olive" to AppThemeConfig(argb(0xFFF6F8F2),argb(0xFFFFFFFF),argb(0xFF3E5F3E),argb(0xFF1A261A),argb(0xFF101C10),argb(0xFF1A261A),argb(0xFF3E5F3E),argb(0xFFE8EFE8)),
    "sunflower" to AppThemeConfig(argb(0xFFFFFDF0),argb(0xFFFFFFFF),argb(0xFFFBC02D),argb(0xFF33270A),argb(0xFF1A1408),argb(0xFF33270A),argb(0xFFFBC02D),argb(0xFFFFF8E1)),
    "sand" to AppThemeConfig(argb(0xFFFAF8F5),argb(0xFFFFFFFF),argb(0xFFD4C4A8),argb(0xFF2E281F),argb(0xFF14110D),argb(0xFF2E281F),argb(0xFFD4C4A8),argb(0xFFF4F1EA)),
    "umber" to AppThemeConfig(argb(0xFFFBF7F4),argb(0xFFFFFFFF),argb(0xFFA16A3E),argb(0xFF2E1B0F),argb(0xFF1A0F08),argb(0xFF2E1B0F),argb(0xFFA16A3E),argb(0xFFF5E8DF)),
    "wine" to AppThemeConfig(argb(0xFFFAF0F2),argb(0xFFFFFFFF),argb(0xFF880E4F),argb(0xFF2B0519),argb(0xFF1A030F),argb(0xFF2B0519),argb(0xFF880E4F),argb(0xFFFCE4EC)),
    "mustard" to AppThemeConfig(argb(0xFFFEFBF0),argb(0xFFFFFFFF),argb(0xFFE5A824),argb(0xFF332407),argb(0xFF1A1203),argb(0xFF332407),argb(0xFFE5A824),argb(0xFFFDF6E3)),
    "coral" to AppThemeConfig(argb(0xFFFFF5F5),argb(0xFFFFFFFF),argb(0xFFE57373),argb(0xFF331515),argb(0xFF1A0A0A),argb(0xFF331515),argb(0xFFE57373),argb(0xFFFFEBEE)),
    "crimson" to AppThemeConfig(argb(0xFFFFF0F3),argb(0xFFFFFFFF),argb(0xFFD81B60),argb(0xFF330715),argb(0xFF1A030A),argb(0xFF330715),argb(0xFFD81B60),argb(0xFFFCE4EC)),
    "tangerine" to AppThemeConfig(argb(0xFFFFF6F0),argb(0xFFFFFFFF),argb(0xFFE64A19),argb(0xFF331105),argb(0xFF1A0803),argb(0xFF331105),argb(0xFFE64A19),argb(0xFFFBE9E7))
)

private fun generatedTheme(config: AppThemeConfig, isDark: Boolean): ThemeColors {
    val bg = if (isDark) config.darkBg else config.lightBg
    val surface = if (isDark) config.darkSurface else config.lightSurface
    val accent = if (isDark) config.darkAccent else config.lightAccent
    val text = if (isDark) config.darkText else config.lightText
    val onAccent = if ((accent.red * .299f + accent.green * .587f + accent.blue * .114f) > .62f) Color.Black else Color.White
    return ThemeColors(
        primaryGreen = bg, cardDark = surface,
        cardMuted = if (isDark) text.copy(alpha = .09f).compositeOver(surface) else text.copy(alpha = .06f).compositeOver(surface),
        accentGold = accent, accentGoldLight = Color.White.copy(alpha = if (isDark) .22f else .12f).compositeOver(accent),
        textWhite = text, textLight = text.copy(alpha = .78f), textMuted = text.copy(alpha = .55f), textOnAccent = onAccent,
        statusPray = accent, statusExpress = argb(if (isDark) 0xFFFFB74D else 0xFFF57C00),
        tintSubtle = accent.copy(alpha = if (isDark) .06f else .04f), tintSoft = accent.copy(alpha = if (isDark) .10f else .07f),
        tintMedium = accent.copy(alpha = if (isDark) .15f else .10f), tintStrong = accent.copy(alpha = if (isDark) .20f else .14f),
        borderSoft = text.copy(alpha = if (isDark) .10f else .08f), borderMedium = text.copy(alpha = if (isDark) .15f else .12f),
        borderStrong = text.copy(alpha = if (isDark) .22f else .18f), overlayDim = Color.Black.copy(alpha = if (isDark) .68f else .38f),
        overlayDimSoft = text.copy(alpha = .14f), shadowCard = Color.Black.copy(alpha = if (isDark) .45f else .06f),
        shadowFloating = Color.Black.copy(alpha = if (isDark) .58f else .15f), placeholder = text.copy(alpha = .36f),
        dialogCancel = text.copy(alpha = .60f), categoryPrayerTimes = accent, categoryUICustomization = accent,
        categoryAppearance = accent, categoryCounter = accent, categoryAbout = accent, categoryHijriCalendar = accent, categoryNotifications = accent
    )
}

// ============================================================
// THEME
// ============================================================

object Theme {

    // ArkUI vp == Android dp; these are dp values.
    const val radiusSmall: Int = 8
    const val radiusMedium: Int = 16
    const val radiusLarge: Int = 24
    const val paddingSmall: Int = 8
    const val paddingMedium: Int = 16
    const val paddingLarge: Int = 24

    /**
     * Resolve the effective [ThemeColors] for a mode + preset.
     *
     * Signed exactly like `Theme.getColors(mode, isSystemDark, preset)` in
     * ArkTS: strings in, strings out, so the persisted values can be passed
     * straight through.
     *
     * @param mode          `"Light"` | `"Dark"` | `"System"`
     * @param isSystemDark  whether the OS is currently in dark mode
     * @param preset        [ThemePreset.value]
     */
    fun getColors(
        mode: String,
        isSystemDark: Boolean,
        preset: String
    ): ThemeColors {
        val effective = if (mode == ThemeMode.SYSTEM.value) {
            if (isSystemDark) ThemeMode.DARK.value else ThemeMode.LIGHT.value
        } else {
            mode
        }
        val isDark = effective == ThemeMode.DARK.value

        appThemeConfigs[preset.lowercase()]?.let { return generatedTheme(it, isDark) }

        return when (preset) {
            ThemePreset.CURRENT.value ->
                if (isDark) Palettes.currentDark() else Palettes.currentLight()

            ThemePreset.HARMONY_7.value ->
                if (isDark) Palettes.harmony7Dark() else Palettes.harmony7Light()

            ThemePreset.HARMONY_6.value ->
                if (isDark) Palettes.harmony6Dark() else Palettes.harmony6Light()

            ThemePreset.HARMONY_5.value ->
                if (isDark) Palettes.harmony5Dark() else Palettes.harmony5Light()

            // SIRAT and any unknown persisted value fall back to Sirat,
            // exactly like the ArkTS switch's `case ThemePreset.SIRAT: default:`.
            else ->
                if (isDark) Palettes.siratDark() else Palettes.siratLight()
        }
    }
}

// ============================================================
// MATERIAL 3 BRIDGE
// ============================================================

/**
 * Project this palette onto a Material 3 [ColorScheme].
 *
 * `ThemeColors` predates Material 3 and has no container/outline/elevation
 * roles, so the projection is:
 *
 *  - `primary` / `onPrimary`  ← [accentGold] / [textOnAccent]
 *  - `primaryContainer`       ← [tintStrong] (the app's own accent wash)
 *  - `secondary*`             ← [accentGoldLight] + [tintSoft]
 *  - `tertiary*`              ← [categoryAppearance] (the palette's third accent)
 *  - `background`             ← [primaryGreen] (page background)
 *  - `surface`                ← [cardDark] (cards, top bars)
 *  - `surfaceVariant`         ← [cardMuted]
 *  - `outline*`               ← [borderStrong] / [borderMedium]
 *  - `error`                  ← [statusExpress]
 *  - `scrim`                  ← [overlayDim]
 *  - `surfaceDim`             ← [primaryGreen], bright/lowest surfaces ← [cardDark],
 *                               container/high/highest ← [cardMuted]
 *  - `errorContainer`         ← 12% (light) / 20% (dark) wash of [statusExpress],
 *                               because the source has no error-container token.
 *
 * Every role is assigned, so no Material default purple can leak through.
 */
fun ThemeColors.toColorScheme(isDark: Boolean): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    val errorWash = statusExpress.copy(alpha = if (isDark) 0.20f else 0.12f)

    return base.copy(
        primary = accentGold,
        onPrimary = textOnAccent,
        primaryContainer = tintStrong,
        onPrimaryContainer = textWhite,
        inversePrimary = accentGoldLight,
        secondary = accentGoldLight,
        onSecondary = textOnAccent,
        secondaryContainer = tintSoft,
        onSecondaryContainer = textWhite,
        tertiary = categoryAppearance,
        onTertiary = textOnAccent,
        tertiaryContainer = tintMedium,
        onTertiaryContainer = textWhite,
        background = primaryGreen,
        onBackground = textWhite,
        surface = cardDark,
        onSurface = textWhite,
        surfaceVariant = cardMuted,
        onSurfaceVariant = textLight,
        surfaceTint = accentGold,
        inverseSurface = textWhite,
        inverseOnSurface = primaryGreen,
        error = statusExpress,
        onError = textOnAccent,
        errorContainer = errorWash,
        onErrorContainer = textWhite,
        outline = borderStrong,
        outlineVariant = borderMedium,
        scrim = overlayDim,
        surfaceBright = cardDark,
        surfaceContainer = cardMuted,
        surfaceContainerHigh = cardMuted,
        surfaceContainerHighest = cardMuted,
        surfaceContainerLow = cardDark,
        surfaceContainerLowest = cardDark,
        surfaceDim = primaryGreen
    )
}

// ============================================================
// COMPOSE ENTRY POINTS
// ============================================================

/** The palette in effect for the current composition. */
val LocalThemeColors = staticCompositionLocalOf { Palettes.siratLight() }

/** The resolved [ThemeMode]; unknown stored values are [ThemeMode.SYSTEM]. */
val LocalThemeMode = staticCompositionLocalOf { ThemeMode.SYSTEM }

/** The resolved [ThemePreset]; unknown stored values are [ThemePreset.SIRAT]. */
val LocalThemePreset = staticCompositionLocalOf { ThemePreset.SIRAT }

/** Whether the effective palette is dark — use this, never `isSystemDark()`. */
val LocalIsDark = staticCompositionLocalOf { false }

/**
 * Wrap Compose content in the app theme.
 *
 * Reads (and therefore observes) [PreferencesHelper.revision], so a write to
 * `theme_mode` / `app_theme_preset` recomposes the whole tree without an
 * Activity restart — the Android counterpart of every page's `@StorageLink`.
 * The system night mode is read from [LocalConfiguration], which also
 * recomposes on a configuration change.
 *
 * ```kotlin
 * setContent { SiratTheme { SiratApp() } }
 * ```
 */
@Composable
fun SiratTheme(
    themeMode: String? = null,
    preset: String? = null,
    content: @Composable () -> Unit
) {
    val preferenceRevision = PreferencesHelper.revision
    val systemDark = PageTheme.isSystemDark(LocalConfiguration.current)
    val resolvedMode = themeMode ?: AppState.themeMode
    val resolvedPreset = preset ?: AppState.appTheme
    val colors = remember(preferenceRevision, resolvedMode, resolvedPreset, systemDark) {
        Theme.getColors(resolvedMode, systemDark, resolvedPreset)
    }
    val isDark = resolvedMode.equals(ThemeMode.DARK.value, ignoreCase = true) ||
        (resolvedMode.equals(ThemeMode.SYSTEM.value, ignoreCase = true) && systemDark)
    ProvideSiratTheme(
        colors = colors,
        isDark = isDark,
        themeMode = ThemeMode.fromValue(resolvedMode),
        preset = ThemePreset.fromValue(resolvedPreset),
        content = content
    )
}

/**
 * Wrap content in an explicit palette (previews, screenshots, tests).
 *
 * ```kotlin
 * SiratTheme(Palettes.harmony7Dark(), isDark = true) { PreviewContent() }
 * ```
 */
@Composable
fun SiratTheme(
    colors: ThemeColors,
    isDark: Boolean,
    content: @Composable () -> Unit
) {
    ProvideSiratTheme(
        colors = colors,
        isDark = isDark,
        themeMode = ThemeMode.fromValue(PageTheme.currentThemeMode()),
        preset = ThemePreset.fromValue(PageTheme.currentPreset()),
        content = content
    )
}

@Composable
private fun ProvideSiratTheme(
    colors: ThemeColors,
    isDark: Boolean,
    themeMode: ThemeMode,
    preset: ThemePreset,
    content: @Composable () -> Unit
) {
    val colorScheme = remember(colors, isDark) { colors.toColorScheme(isDark) }
    val typography = remember(revision, AppState.language, AppState.translationFont) {
        TypographyHelper.composeTypography(TypographyHelper.getPreferredTranslationFont(AppState.language))
    }

    CompositionLocalProvider(
        LocalThemeColors provides colors,
        LocalThemeMode provides themeMode,
        LocalThemePreset provides preset,
        LocalIsDark provides isDark
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}
