package com.siratcompanion.android.i18n

/**
 * The languages the app ships with, ported 1:1 from `AppLanguage` in
 * `entry/src/main/ets/i18n/LocalizationHelper.ets`.
 *
 * Declaration order is significant: it mirrors the HarmonyOS enum exactly
 * (`ENGLISH, CHINESE, ARABIC, INDONESIAN, URDU, TURKISH, BENGALI, SYSTEM`), so
 * ordinal-based migrations or comparisons carried over from the old build keep
 * the same meaning.
 *
 * [SYSTEM] is not a language. It is the sentinel stored in the raw override
 * preference (`app_language_override`) that means "follow the device locale".
 * The seven real codes are also exactly the content-language codes in
 * [com.siratcompanion.android.core.RawPaths.CONTENT_LANGUAGES].
 *
 * ## Labels
 *
 * HarmonyOS resolves the picker labels from the resource table (`lang_en`,
 * `lang_zh`, ...). Those keys are *not* present in the bundled runtime JSON
 * catalogues (see `LocalizationHelper` for the catalogue shape), so every entry
 * also carries the base/English label from
 * `resources/base/element/string.json`. [LocalizationHelper.getLanguageLabel]
 * still prefers the catalogue value when one exists, so a future UI catalogue
 * transparently overrides these.
 *
 * [nativeName] is the endonym the wizard shows in its native-name column;
 * [displayLabel] is the localized (base) name the settings picker shows.
 *
 * RTL: only Arabic and Urdu. Bengali uses the Bengali script and is LTR;
 * Chinese, Indonesian, Turkish and English are LTR.
 */
enum class AppLanguage(
    val code: String,
    val nativeName: String,
    val displayLabel: String,
    val isRtl: Boolean
) {
    ENGLISH("en", "English", "English", false),
    CHINESE("zh", "中文", "中文 (Chinese)", false),
    ARABIC("ar", "العربية", "العربية (Arabic)", true),
    INDONESIAN("id", "Bahasa Indonesia", "Bahasa Indonesia (Indonesian)", false),
    URDU("ur", "اردو", "اردو (Urdu)", true),
    TURKISH("tr", "Türkçe", "Türkçe (Turkish)", false),
    BENGALI("bn", "বাংলা", "বাংলা (Bengali)", false),
    SYSTEM("system", "Auto Detect", "Auto Detect", false);

    companion object {

        /** The seven concrete languages, in the source enum's order. */
        val SUPPORTED: List<AppLanguage> = entries.filter { it != SYSTEM }

        /** The seven concrete language tags, in the source enum's order. */
        val SUPPORTED_CODES: List<String> = SUPPORTED.map { it.code }

        /**
         * Picker order used by `CustomizePage.buildLanguageItems()` /
         * `WizardPage.getLanguageOptions()`: System first, then English,
         * Indonesian, Urdu, Turkish, Bengali, Chinese, Arabic. Kept here so
         * every screen that renders a language picker uses one order.
         */
        val PICKER_ORDER: List<AppLanguage> = listOf(
            SYSTEM,
            ENGLISH,
            INDONESIAN,
            URDU,
            TURKISH,
            BENGALI,
            CHINESE,
            ARABIC
        )

        /** Exact-code lookup; returns null for an unknown code. */
        fun fromCode(code: String?): AppLanguage? = entries.firstOrNull { it.code == code }

        /** True for the seven concrete language codes (never `"system"`). */
        fun isSupported(code: String?): Boolean = SUPPORTED.any { it.code == code }

        /** True only for Arabic and Urdu, mirroring `L.isRtlLang`. */
        fun isRtl(code: String?): Boolean = code == ARABIC.code || code == URDU.code

        /** Base/English display label, or null for an unknown code. */
        fun labelOf(code: String?): String? = fromCode(code)?.displayLabel

        /** Endonym, or null for an unknown code. */
        fun nativeNameOf(code: String?): String? = fromCode(code)?.nativeName
    }
}
