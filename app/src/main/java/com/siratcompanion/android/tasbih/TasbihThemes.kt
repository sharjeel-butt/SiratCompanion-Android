// app/src/main/java/com/siratcompanion/android/tasbih/TasbihThemes.kt

package com.siratcompanion.android.tasbih

/**
 * Tasbih bead themes, ported 1:1 from `tasbih/TasbihThemes.ets`.
 *
 * A theme has two orthogonal parts:
 *
 * 1. **Colour** — one of the nine [TasbihColor] palettes.
 * 2. **Finish** — Matte (soft sphere) or Metallic (conic brushed look).
 *
 * Nine presets ship out of the box. Each tasbih can carry its own preset via
 * [Tasbih.themePresetId]; when it does not, the app-wide default preset from
 * `tasbih_theme_preset` (`StorageKeys.TASBIH_THEME_PRESET`) is used.
 *
 * Every palette is chosen so the bead reads clearly in both light and dark
 * mode:
 *
 * - `hi` — near-white or very bright, for the specular highlight
 * - `base` — the mid colour the bead reads as
 * - `lo` — a deep value for dimension and shadow
 *
 * ## Persistence
 *
 * [TasbihColor] and [TasbihFinish] keep their ArkTS string values verbatim —
 * they are written into `Tasbih.theme` (`{ "color": "amber", "finish":
 * "matte" }`) and must round-trip a HarmonyOS backup.
 */

/** The nine bead colour palettes. [value] is the persisted string. */
enum class TasbihColor(val value: String) {
    AMBER("amber"),
    CHARCOAL("charcoal"),
    EMERALD("emerald"),
    PEARL("pearl"),
    GOLD("gold"),
    WHITE("white"),
    SAPPHIRE("sapphire"),
    ROSE("rose"),
    SILVER("silver");

    companion object {
        /** Parse a persisted/JSON value; null when absent or unknown. */
        fun fromValue(value: String?): TasbihColor? =
            entries.firstOrNull { it.value == value }
    }
}

/** Surface finish of the beads. [value] is the persisted string. */
enum class TasbihFinish(val value: String) {
    MATTE("matte"),
    METALLIC("metallic");

    companion object {
        /** Parse a persisted/JSON value; null when absent or unknown. */
        fun fromValue(value: String?): TasbihFinish? =
            entries.firstOrNull { it.value == value }
    }
}

/** A tasbih's colour + finish, as stored in `Tasbih.theme`. */
data class TasbihTheme(
    val color: TasbihColor,
    val finish: TasbihFinish
)

/** Colours used by the canvas renderer. hi → base → lo. */
data class BeadColors(
    val hi: String,
    val base: String,
    val lo: String
)

/** A named preset shown in the theme picker. */
data class TasbihThemePreset(
    val id: String,
    /** Localization key of the preset label (`theme_amber`, …). */
    val labelKey: String,
    val color: TasbihColor,
    val finish: TasbihFinish,
    /** Hex colour of the picker swatch. */
    val swatch: String
)

/** The nine shipped presets, in picker order. */
val TASBIH_THEME_PRESETS: List<TasbihThemePreset> = listOf(
    // ---- Original five ----
    TasbihThemePreset(
        id = "amber",
        labelKey = "theme_amber",
        color = TasbihColor.AMBER,
        finish = TasbihFinish.MATTE,
        swatch = "#E8A44C"
    ),
    TasbihThemePreset(
        id = "charcoal",
        labelKey = "theme_charcoal",
        color = TasbihColor.CHARCOAL,
        finish = TasbihFinish.MATTE,
        swatch = "#3A3A3A"
    ),
    TasbihThemePreset(
        id = "emerald",
        labelKey = "theme_emerald",
        color = TasbihColor.EMERALD,
        finish = TasbihFinish.MATTE,
        swatch = "#1E7A4E"
    ),
    TasbihThemePreset(
        id = "pearl",
        labelKey = "theme_pearl",
        color = TasbihColor.PEARL,
        finish = TasbihFinish.MATTE,
        swatch = "#D4E4F0"
    ),
    TasbihThemePreset(
        id = "gold",
        labelKey = "theme_gold",
        color = TasbihColor.GOLD,
        finish = TasbihFinish.METALLIC,
        swatch = "#FFD54F"
    ),
    // ---- White and dark-mode friendly additions ----
    TasbihThemePreset(
        id = "white",
        labelKey = "theme_white",
        color = TasbihColor.WHITE,
        finish = TasbihFinish.MATTE,
        swatch = "#F0F2F5"
    ),
    TasbihThemePreset(
        id = "sapphire",
        labelKey = "theme_sapphire",
        color = TasbihColor.SAPPHIRE,
        finish = TasbihFinish.MATTE,
        swatch = "#3B82F6"
    ),
    TasbihThemePreset(
        id = "rose",
        labelKey = "theme_rose",
        color = TasbihColor.ROSE,
        finish = TasbihFinish.MATTE,
        swatch = "#EC4899"
    ),
    TasbihThemePreset(
        id = "silver",
        labelKey = "theme_silver",
        color = TasbihColor.SILVER,
        finish = TasbihFinish.METALLIC,
        swatch = "#C0C5CE"
    )
)

/**
 * Colour palettes consumed by the bead renderer.
 *
 * Every base value reads at roughly the same perceived luminance so no single
 * theme feels "washed out" next to the others. The `lo` values are all dark
 * enough to create contrast against the dark card background (#141B2E) and
 * against the light card (#FFFFFF).
 *
 * The ArkTS map was keyed by the colour's string value; keying by [TasbihColor]
 * makes the compiler reject a typo at the [TasbihThemes.palette] call site
 * without changing any colour.
 */
val THEME_PALETTES: Map<TasbihColor, BeadColors> = mapOf(
    TasbihColor.AMBER to BeadColors(hi = "#F5C57A", base = "#E8A44C", lo = "#8B5A1A"),
    TasbihColor.CHARCOAL to BeadColors(hi = "#6B6B6B", base = "#3A3A3A", lo = "#141414"),
    TasbihColor.EMERALD to BeadColors(hi = "#4ADE80", base = "#1E7A4E", lo = "#0B3B26"),
    TasbihColor.PEARL to BeadColors(hi = "#FFFFFF", base = "#D4E4F0", lo = "#8AA5B8"),
    TasbihColor.GOLD to BeadColors(hi = "#FFF4C2", base = "#FFD54F", lo = "#B8860B"),
    // White — pure, high-key. Works on both themes because the base is
    // off-white and the low is a mid grey that gives dimension.
    TasbihColor.WHITE to BeadColors(hi = "#FFFFFF", base = "#E5E9EF", lo = "#9CA3AF"),
    // Sapphire — vivid blue with a navy shadow for depth on dark bg.
    TasbihColor.SAPPHIRE to BeadColors(hi = "#BFDBFE", base = "#3B82F6", lo = "#1E3A8A"),
    // Rose — bright pink with a deep rose shadow.
    TasbihColor.ROSE to BeadColors(hi = "#FBCFE8", base = "#EC4899", lo = "#9F1239"),
    // Silver — brushed metal look, darker low so it stands out on the dark
    // card without looking like a flat grey circle.
    TasbihColor.SILVER to BeadColors(hi = "#F8FAFC", base = "#B8BFC9", lo = "#4B5563")
)

/** Preset lookup and palette access; the theme picker's data source. */

private val CATALOG_TASBIH_PRESETS: Map<String, Pair<TasbihColor, String>> = mapOf(
    "sirat" to (TasbihColor.EMERALD to "#1DB954"), "charcoal" to (TasbihColor.CHARCOAL to "#333333"),
    "sky" to (TasbihColor.SAPPHIRE to "#00A8FF"), "amethyst" to (TasbihColor.ROSE to "#B158D6"),
    "rose" to (TasbihColor.ROSE to "#E91E63"), "cobalt" to (TasbihColor.SAPPHIRE to "#2B6DE6"),
    "navy" to (TasbihColor.SAPPHIRE to "#0F4C81"), "violet" to (TasbihColor.ROSE to "#6A4C93"),
    "lime" to (TasbihColor.EMERALD to "#7CB342"), "teal" to (TasbihColor.EMERALD to "#009688"),
    "pine" to (TasbihColor.EMERALD to "#00796B"), "olive" to (TasbihColor.EMERALD to "#3E5F3E"),
    "sunflower" to (TasbihColor.GOLD to "#FBC02D"), "sand" to (TasbihColor.PEARL to "#D4C4A8"),
    "umber" to (TasbihColor.AMBER to "#A16A3E"), "wine" to (TasbihColor.ROSE to "#880E4F"),
    "mustard" to (TasbihColor.GOLD to "#E5A824"), "coral" to (TasbihColor.ROSE to "#E57373"),
    "crimson" to (TasbihColor.ROSE to "#D81B60"), "tangerine" to (TasbihColor.AMBER to "#E64A19")
)
object TasbihThemes {

    /** Preset used when a tasbih has no explicit `themePresetId`. */
    const val DEFAULT_PRESET_ID = "amber"

    /** The preset with [id], or the first preset when [id] is unknown. */
    fun presetById(id: String): TasbihThemePreset =
        TASBIH_THEME_PRESETS.firstOrNull { it.id == id } ?: TASBIH_THEME_PRESETS[0]

    /** The colour + finish pair for a preset id (unknown ids fall back). */
    fun themeForPreset(id: String): TasbihTheme {
        val preset = presetById(id)
        return TasbihTheme(color = preset.color, finish = preset.finish)
    }

    /** Palette for [color]; amber if the map is ever missing an entry. */
    fun palette(color: TasbihColor): BeadColors =
        THEME_PALETTES[color] ?: THEME_PALETTES.getValue(TasbihColor.AMBER)

    /** Returns bead shades for the exact editor preset, including Harmony catalog colors. */
    fun paletteForPreset(id: String): BeadColors {
        TASBIH_THEME_PRESETS.firstOrNull { it.id == id }?.let { return palette(it.color) }
        val swatch = CATALOG_TASBIH_PRESETS[id]?.second ?: return palette(TasbihColor.AMBER)
        val rgb = swatch.removePrefix("#").toIntOrNull(16) ?: return palette(TasbihColor.AMBER)
        fun channel(shift: Int) = (rgb shr shift) and 0xFF
        fun mix(value: Int, target: Int, amount: Float) =
            (value + (target - value) * amount).toInt().coerceIn(0, 255)
        fun hex(r: Int, g: Int, b: Int) =
            String.format(java.util.Locale.US, "#%02X%02X%02X", r, g, b)
        val r = channel(16); val g = channel(8); val b = channel(0)
        return BeadColors(
            hi = hex(mix(r, 255, .55f), mix(g, 255, .55f), mix(b, 255, .55f)),
            base = hex(r, g, b),
            lo = hex(mix(r, 0, .48f), mix(g, 0, .48f), mix(b, 0, .48f))
        )
    }

}


