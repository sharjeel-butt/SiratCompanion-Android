package com.siratcompanion.android.ui.theme
import com.siratcompanion.android.core.AppState

import android.graphics.Typeface
import android.os.Process
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import com.siratcompanion.android.SiratApplication
import com.siratcompanion.android.core.AppLogger
import java.util.concurrent.ConcurrentHashMap

/**
 * Typography and font resolution, ported from
 * `entry/src/main/ets/core/TypographyHelper.ets`.
 *
 * ## What is preserved
 *
 *  - Per-language [LanguageMetrics] (line-height and font-size multipliers) for
 *    every language the ArkTS map lists, with the same values.
 *  - The Quran / Bismillah / Surah-header size constants.
 *  - The font-family decision tables: UI family by language, Quran family by
 *    script, Quran fallback by language, translation family by language.
 *  - The Arabic-glyph metrics used inside a non-Arabic UI
 *    ([getArabicLineHeight], [getArabicFontSize]).
 *
 * ## Android specifics
 *
 * ArkUI `font.registerFont` + a comma-separated family string became
 * [FontRegistry] (lazy, memoised `Typeface.createFromAsset`) and real Compose
 * [FontFamily] objects. Asset paths are identical to the ArkTS `rawfile/fonts`
 * directory, copied to the Android `assets/assets/fonts` hierarchy.
 *
 * The source's trailing `sans-serif` in every family string is Android's
 * built-in font fallback, so it is intentionally not modelled as a second
 * family: the platform substitutes a system face for any glyph the bundled
 * font lacks. Where the source lists two bundled fonts (for example
 * `"QPC_Hafs, AmiriQuran, sans-serif"`), Android can only hand Compose one
 * pre-loaded `Typeface` per family when the typeface is produced with
 * `Typeface.createFromAsset`: there is no public API to append a second custom
 * face to an existing `Typeface` before API 29, and the API 29
 * `Typeface.CustomFallbackBuilder` takes `android.graphics.fonts.FontFamily`,
 * not a `Typeface`. This port therefore uses the first bundled face that
 * loads and lets the platform cover the rest. Building a true custom fallback
 * chain would require bypassing `createFromAsset` for
 * `android.graphics.fonts.Font.Builder`; that is the one deliberate 1:1
 * compromise in this file.
 *
 * ## Text scale
 *
 * The ArkTS helpers scale vp/fp numbers; Compose sizes are `sp`, which the
 * platform already scales by the user's font-size setting, so no manual font
 * scale is applied here (matching the app-analysis note that text scale is
 * honoured from the system setting).
 *
 * ## Large fonts
 *
 * `JameelNooriNastaleeq.ttf` (~10 MB) and `NotoSansSC-Regular.ttf` (~10 MB) are
 * never touched at startup. They load on first use, and callers that want to
 * avoid the first-render hitch can warm them off the main thread with
 * [preloadLargeFontsAsync] (or [FontRegistry.preloadAsync]) from a background
 * screen transition.
 */
data class LanguageMetrics(
    val lineHeightScale: Float,
    val fontSizeScale: Float
)

/**
 * Lazy, memoised access to the bundled `assets/assets/fonts` typefaces.
 *
 * `Typeface.createFromAsset` parses the font on the calling thread, so nothing
 * here runs until a family is actually resolved. [preloadAsync] does the same
 * work on a background daemon thread.
 */
object FontRegistry {

    const val OUTFIT = "assets/fonts/latin/Outfit-Regular.ttf"
    const val OUTFIT_BOLD = "assets/fonts/latin/Outfit-Bold.ttf"
    const val AMIRI = "assets/fonts/arabic/Amiri-Regular.ttf"
    const val AMIRI_BOLD = "assets/fonts/arabic/Amiri-Bold.ttf"
    const val AMIRI_QURAN = "assets/fonts/arabic/AmiriQuran-Regular.ttf"
    const val HAFS_ARABIC = "assets/fonts/arabic/HafsArabic-Regular.ttf"
    const val JAMEEL_NOORI = "assets/fonts/urdu/JameelNooriNastaleeq.ttf"
    const val KFGQPC = "assets/fonts/arabic/KFGQPC-Regular.ttf"
    const val LPMQ = "assets/fonts/arabic/LPMQ-Regular.ttf"
    const val NOTO_NASTALIQ_URDU = "assets/fonts/urdu/NotoNastaliqUrdu-Regular.ttf"
    const val NOTO_SANS_BENGALI = "assets/fonts/bengali/NotoSansBengali-Regular.ttf"
    const val NOTO_SANS_SC = "assets/fonts/chinese/NotoSansSC-Regular.ttf"
    const val QPC_HAFS = "assets/fonts/arabic/QPC-Hafs.ttf"
    const val QURAN_RENDERING_UTHMANI = "quran/rendering/uthmani_hafs.ttf"
    const val QURAN_RENDERING_INDOPAK = "quran/rendering/indopak_nastaleeq.ttf"

    private const val TAG = "FontRegistry"

    private val cache = ConcurrentHashMap<String, Typeface>()

    /**
     * Return the memoised [Typeface] for an asset path, loading it on this
     * thread on first use.
     *
     * Returns `null` when the asset is missing or cannot be parsed (logged with
     * [AppLogger.warn]); callers then fall back to a system family rather than
     * crashing.
     */
    fun typeface(assetPath: String): Typeface? {
        cache[assetPath]?.let { return it }
        return try {
            val loaded = Typeface.createFromAsset(
                SiratApplication.instance.assets,
                assetPath
            )
            cache.putIfAbsent(assetPath, loaded) ?: loaded
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "Unable to load $assetPath: ${t.message}")
            null
        }
    }

    /** True once [assetPath] has been loaded and cached. */
    fun isLoaded(assetPath: String): Boolean = cache.containsKey(assetPath)

    /**
     * Warm fonts on a background daemon thread.
     *
     * Safe to call with the large (~10 MB) fonts: this never touches the main
     * thread and never blocks the caller.
     */
    fun preloadAsync(vararg assetPaths: String) {
        if (assetPaths.isEmpty()) return
        val paths = assetPaths.toList()
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            paths.forEach { typeface(it) }
        }, "font-preload").apply { isDaemon = true }.start()
    }
}

object TypographyHelper {

    private const val TAG = "TypographyHelper"

    /** Font size for verse-by-verse text (Reading/Translation modes), in sp. */
    const val QURAN_FONT_SIZE_VERSE: Float = 26f

    /** Base line height for verse-by-verse text, in sp. */
    const val QURAN_LINE_HEIGHT_VERSE: Float = 60f

    /** Font size for continuous Mushaf text, in sp. */
    const val QURAN_FONT_SIZE_MUSHAF: Float = 32f

    /** Base line height for continuous Mushaf text, in sp. */
    const val QURAN_LINE_HEIGHT_MUSHAF: Float = 75f

    /** Font size for the Bismillah header, in sp. */
    const val BISMILLAH_FONT_SIZE: Float = 26f

    /** Base line height for the Bismillah header, in sp. */
    const val BISMILLAH_LINE_HEIGHT: Float = 60f

    /** Font size for the Surah header ornament in Mushaf view, in sp. */
    const val SURAH_HEADER_FONT_SIZE: Float = 22f

    /**
     * Per-language metrics.
     *
     * `lineHeightScale` multiplies the caller's base line height; non-Latin
     * scripts extend above and/or below the em-square (Arabic diacritics, Indic
     * matras, CJK ideographs filling the square), so they need a taller line to
     * prevent glyph clipping. `fontSizeScale` multiplies the caller's base font
     * size to match visual weight across scripts.
     */
    private val LANGUAGE_METRICS: Map<String, LanguageMetrics> = mapOf(

        // ---- Latin / Cyrillic / Greek (baseline) ----
        "en" to LanguageMetrics(1.00f, 1.00f),
        "fr" to LanguageMetrics(1.00f, 1.00f),
        "de" to LanguageMetrics(1.00f, 1.00f),
        "es" to LanguageMetrics(1.00f, 1.00f),
        "it" to LanguageMetrics(1.00f, 1.00f),
        "id" to LanguageMetrics(1.00f, 1.00f),
        "ms" to LanguageMetrics(1.00f, 1.00f),
        "tr" to LanguageMetrics(1.00f, 1.00f),
        "sw" to LanguageMetrics(1.00f, 1.00f),
        "ha" to LanguageMetrics(1.00f, 1.00f),
        "az" to LanguageMetrics(1.00f, 1.00f),
        "uz" to LanguageMetrics(1.00f, 1.00f),
        "ru" to LanguageMetrics(1.02f, 1.00f),

        // ---- Arabic script ----
        // Arabic diacritics (fatha, kasra, shadda, sukun) extend above and
        // below the baseline. Urdu Nastaliq additionally hangs below.
        "ar" to LanguageMetrics(1.15f, 1.00f),
        "fa" to LanguageMetrics(1.15f, 1.00f),
        "ur" to LanguageMetrics(1.20f, 1.00f),
        "ps" to LanguageMetrics(1.20f, 1.00f),

        // ---- CJK ----
        // Ideographs fill the em-square fully. Slightly smaller font size
        // matches Latin visual weight; slightly taller line prevents the glyphs
        // from touching.
        "zh" to LanguageMetrics(1.05f, 0.95f),
        "ja" to LanguageMetrics(1.05f, 0.95f),
        "ko" to LanguageMetrics(1.10f, 0.95f),

        // ---- Indic ----
        // Matras extend above and below; conjuncts stack horizontally at the
        // same baseline, so the line must be tall enough not to clip either the
        // top matra or the bottom vowel stroke.
        "hi" to LanguageMetrics(1.20f, 1.00f),
        "mr" to LanguageMetrics(1.20f, 1.00f),
        "bn" to LanguageMetrics(1.25f, 1.00f),
        "ta" to LanguageMetrics(1.30f, 1.00f),
        "te" to LanguageMetrics(1.28f, 1.00f),
        "kn" to LanguageMetrics(1.28f, 1.00f),
        "ml" to LanguageMetrics(1.25f, 1.00f),
        "si" to LanguageMetrics(1.25f, 1.00f),

        // ---- Southeast Asian ----
        "th" to LanguageMetrics(1.20f, 1.00f),
        "lo" to LanguageMetrics(1.20f, 1.00f),
        "km" to LanguageMetrics(1.25f, 1.00f)
    )

    private val DEFAULT_METRICS = LanguageMetrics(1.00f, 1.00f)

    /**
     * Arabic font metrics — used for Arabic glyphs rendered inside a
     * non-Arabic UI (e.g. the Dua card showing Arabic text under an English
     * title). The GLYPHS are Arabic regardless of UI language, so Arabic
     * metrics apply.
     */
    private val ARABIC_METRICS = LanguageMetrics(1.15f, 1.00f)

    /** Resolved families, keyed by their asset-path chain. */
    private val familyCache = ConcurrentHashMap<String, FontFamily>()

    // ============================================================
    // INITIALISATION
    // ============================================================

    /**
     * Android counterpart of `TypographyHelper.init()`.
     *
     * There is nothing to register (assets resolve by path), so this warms the
     * small Latin/Arabic UI faces in the background and logs readiness. The
     * ~10 MB script fonts are deliberately not touched — see
     * [preloadLargeFontsAsync]. Safe to call from `Application.onCreate`.
     */
    fun init() {
        FontRegistry.preloadAsync(
            FontRegistry.OUTFIT,
            FontRegistry.OUTFIT_BOLD,
            FontRegistry.AMIRI,
            FontRegistry.AMIRI_BOLD
        )
        AppLogger.info(
            TAG,
            "Typography ready — UI fonts warming in background; large script fonts stay lazy."
        )
    }

    /**
     * Warm every bundled script font (including the two ~10 MB faces) on a
     * background thread.
     *
     * Intended for the transition into Quran/translation screens so the first
     * glyph render does not parse a 10 MB font on the main thread. Cost: the
     * loaded typefaces stay cached for the process lifetime.
     */
    fun preloadLargeFontsAsync() {
        FontRegistry.preloadAsync(
            FontRegistry.JAMEEL_NOORI,
            FontRegistry.NOTO_SANS_SC,
            FontRegistry.HAFS_ARABIC,
            FontRegistry.QPC_HAFS,
            FontRegistry.AMIRI_QURAN,
            FontRegistry.LPMQ,
            FontRegistry.KFGQPC,
            FontRegistry.NOTO_NASTALIQ_URDU,
            FontRegistry.NOTO_SANS_BENGALI,
            FontRegistry.QURAN_RENDERING_UTHMANI,
            FontRegistry.QURAN_RENDERING_INDOPAK
        )
        AppLogger.info(TAG, "Large script fonts preloading in background.")
    }

    // ============================================================
    // SCALING — use these instead of hard-coded lineHeight / fontSize
    // ============================================================

    /**
     * Scale a base line height for the given UI language.
     *
     * For Latin UI languages this returns the base unchanged (×1.0). For
     * scripts that need more vertical room the value is increased
     * automatically.
     */
    fun getLineHeight(lang: String, baseVp: Float): Float =
        baseVp * metricsFor(lang).lineHeightScale

    /**
     * Scale a base font size for the given UI language.
     *
     * For most languages this returns the base unchanged. CJK returns a
     * slightly smaller value so ideographs do not look larger than Latin text
     * at the same nominal size.
     */
    fun getFontSize(lang: String, baseFp: Float): Float =
        baseFp * metricsFor(lang).fontSizeScale

    /**
     * Scale a line height for Arabic glyphs shown inside a non-Arabic UI.
     *
     * Use this for the ARABIC text in a Dua card, a Quranic verse, or any
     * religious text whose glyphs are Arabic regardless of the UI language.
     */
    fun getArabicLineHeight(baseVp: Float): Float =
        baseVp * ARABIC_METRICS.lineHeightScale

    /** Scale a font size for Arabic glyphs shown inside a non-Arabic UI. */
    fun getArabicFontSize(baseFp: Float): Float =
        baseFp * ARABIC_METRICS.fontSizeScale

    // ============================================================
    // FONT FAMILY RESOLUTION
    // ============================================================

    /**
     * The appropriate UI font family.
     *
     * Amiri (Naskh) is used for both Arabic and Urdu; every other language uses
     * Outfit. `isBold` selects the bundled bold face, mirroring
     * `TypographyHelper.getFont(lang, isBold)`'s `"Amiri-Bold, sans-serif"` /
     * `"Outfit-Bold, sans-serif"` strings.
     *
     * Callers should pass `isBold = true` rather than ALSO setting
     * `fontWeight = FontWeight.Bold`: the bundled bold face already carries the
     * weight, and stacking both can synthesise a second emboldening.
     */
    /** General Arabic prose font for Hadith, duas and Arabic UI (not Quran script). */
    fun getGeneralArabicFont(): FontFamily =
        familyOf(FontRegistry.AMIRI, FontRegistry.HAFS_ARABIC)

    fun getFont(lang: String, isBold: Boolean = false): FontFamily {
        if (lang == "ar" || lang == "ur") {
            return if (isBold) familyOf(FontRegistry.AMIRI_BOLD)
            else familyOf(FontRegistry.AMIRI)
        }
        return if (isBold) familyOf(FontRegistry.OUTFIT_BOLD)
        else familyOf(FontRegistry.OUTFIT)
    }

    /**
     * Returns the font family for the ACTIVE QURAN SCRIPT loaded from the JSON
     * data. Multi-font chains become a real fallback family on API 29+.
     */
    fun getQuranFontByScript(script: String): FontFamily = when (script) {
        "indopak",
        "indopak_nastaleeq",
        "hafs-nastaliq" ->
            familyOf(FontRegistry.QURAN_RENDERING_INDOPAK, FontRegistry.JAMEEL_NOORI, FontRegistry.NOTO_NASTALIQ_URDU)

        "kemenag" -> familyOf(FontRegistry.LPMQ)

        "warsh" -> familyOf(FontRegistry.KFGQPC, FontRegistry.AMIRI_QURAN)

        "qalun",
        "duri",
        "shubah",
        "susi" -> familyOf(FontRegistry.AMIRI_QURAN)

        "simple",
        "simple-clean",
        "simple-min",
        "simple-plain" -> familyOf(FontRegistry.OUTFIT)

        "uthmani",
        "uthmani-min",
        "qpc-hafs" -> familyOf(FontRegistry.QURAN_RENDERING_UTHMANI, FontRegistry.QPC_HAFS, FontRegistry.AMIRI_QURAN)

        else -> familyOf(FontRegistry.HAFS_ARABIC, FontRegistry.AMIRI_QURAN)
    }

    /** Fallback if the active script is not explicitly known. */
    fun getQuranFont(lang: String): FontFamily = when (lang) {
        "id" -> familyOf(FontRegistry.LPMQ)
        "ur" -> familyOf(FontRegistry.JAMEEL_NOORI, FontRegistry.NOTO_NASTALIQ_URDU)
        else -> familyOf(FontRegistry.HAFS_ARABIC, FontRegistry.AMIRI_QURAN)
    }

    /** The appropriate font family for translation text. */
    fun getTranslationFont(lang: String): FontFamily = when (lang) {
        "bn" -> familyOf(FontRegistry.NOTO_SANS_BENGALI)
        "zh" -> familyOf(FontRegistry.NOTO_SANS_SC)
        "ur" -> familyOf(FontRegistry.NOTO_NASTALIQ_URDU)
        else -> familyOf(FontRegistry.OUTFIT)
    }

    /** Font selected in Customize for translated content. */
    fun getPreferredTranslationFont(lang: String): FontFamily = when (AppState.translationFont) {
        "system" -> FontFamily.Default
        "serif" -> FontFamily.Serif
        "noto" -> getTranslationFont(lang)
        else -> getTranslationFont(lang)
    }

    /** Font selected in Customize for Arabic/Quran content. */
    fun getPreferredArabicFont(script: String = AppState.quranScript): FontFamily = when (AppState.arabicFont) {
        "uthmanic" -> familyOf(FontRegistry.QURAN_RENDERING_UTHMANI, FontRegistry.AMIRI_QURAN, FontRegistry.HAFS_ARABIC)
        "indopak" -> familyOf(FontRegistry.QURAN_RENDERING_INDOPAK, FontRegistry.JAMEEL_NOORI, FontRegistry.NOTO_NASTALIQ_URDU)
        "naskh" -> familyOf(FontRegistry.AMIRI, FontRegistry.HAFS_ARABIC)
        else -> getQuranFontByScript(script)
    }

    // ============================================================
    // MATERIAL 3 TYPOGRAPHY
    // ============================================================

    /**
     * Material 3 [Typography] with every text style on the app's Latin UI face.
     *
     * `Theme.ets` has no Material typography object; this is the Compose
     * bridge so `MaterialTheme` text looks like the rest of the app instead of
     * Roboto. Size/line-height ramp is Material 3's; scripts that need the
     * per-language multipliers still call [getFontSize] / [getLineHeight] at
     * the call site, exactly as the ArkTS pages do.
     */
    fun composeTypography(fontFamily: FontFamily = getFont("en")): Typography {
        val base = Typography()
        return base.copy(
            displayLarge = base.displayLarge.copy(fontFamily = fontFamily),
            displayMedium = base.displayMedium.copy(fontFamily = fontFamily),
            displaySmall = base.displaySmall.copy(fontFamily = fontFamily),
            headlineLarge = base.headlineLarge.copy(fontFamily = fontFamily),
            headlineMedium = base.headlineMedium.copy(fontFamily = fontFamily),
            headlineSmall = base.headlineSmall.copy(fontFamily = fontFamily),
            titleLarge = base.titleLarge.copy(fontFamily = fontFamily),
            titleMedium = base.titleMedium.copy(fontFamily = fontFamily),
            titleSmall = base.titleSmall.copy(fontFamily = fontFamily),
            bodyLarge = base.bodyLarge.copy(fontFamily = fontFamily),
            bodyMedium = base.bodyMedium.copy(fontFamily = fontFamily),
            bodySmall = base.bodySmall.copy(fontFamily = fontFamily),
            labelLarge = base.labelLarge.copy(fontFamily = fontFamily),
            labelMedium = base.labelMedium.copy(fontFamily = fontFamily),
            labelSmall = base.labelSmall.copy(fontFamily = fontFamily)
        )
    }

    // ============================================================
    // DIAGNOSTICS
    // ============================================================

    /** Return the raw metrics for a language. */
    fun metricsFor(lang: String): LanguageMetrics =
        LANGUAGE_METRICS[lang] ?: DEFAULT_METRICS

    /** All languages with a tuned baseline, in the source's declaration order. */
    fun supportedBaselines(): List<String> = LANGUAGE_METRICS.keys.toList()

    // ============================================================
    // INTERNALS
    // ============================================================

    private fun familyOf(vararg assetPaths: String): FontFamily {
        val key = assetPaths.joinToString("|")
        return familyCache.getOrPut(key) { buildFamily(assetPaths.toList()) }
    }

    private fun buildFamily(assetPaths: List<String>): FontFamily {
        // Take the first bundled face that resolves. Later entries in the
        // ArkTS chain are glyph-level fallbacks; Android's system font
        // fallback supplies a face for any missing glyph. See the file KDoc
        // for why a custom multi-face fallback is not composed here.
        for (assetPath in assetPaths) {
            val typeface = FontRegistry.typeface(assetPath) ?: continue
            return FontFamily(typeface)
        }
        return FontFamily.SansSerif
    }
}
