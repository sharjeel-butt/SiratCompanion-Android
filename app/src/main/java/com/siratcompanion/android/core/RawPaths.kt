package com.siratcompanion.android.core

/**
 * Central registry for every bundled asset path.
 *
 * Ported from `core/RawPaths.ets`. The HarmonyOS build reads these from
 * `resources/rawfile/`; on Android the same tree lives under `assets/`, so the
 * relative paths are identical and remain the single source of truth.
 *
 * ## Why the databases end in `.dbz` and not `.db.gz`
 *
 * Android's Gradle resource merger transparently **decompresses any asset whose
 * name ends in `.gz`** during packaging. Shipping `core.db.gz` therefore lands a
 * 101 MB `core.db` in the APK instead of a 19 MB archive — measured, not
 * theoretical: it inflated this APK from 95 MB of assets to 356 MB.
 *
 * The payloads are ordinary gzip streams; only the extension is neutral. They
 * ship as `*.dbz` and are gunzipped at first run by
 * [com.siratcompanion.android.bootstrap.BundleBootstrap]. Do not rename them
 * back to `.gz`.
 */
object RawPaths {
    const val BUNDLE_MANIFEST = "app/manifest/bundle_manifest.json"
    const val FEATURED = "app/manifest/featured.json"

    const val DATABASE_VERSION = "hadith/database/VERSION"
    const val CORE_VERSION = "core/VERSION"
    const val CORE_DZ = "core/core.dbz"
    const val QURAN_VERSION = "quran/VERSION"
    const val QURAN_DZ = "quran/quran.dbz"
    const val QURAN_RENDERING_DZ = "quran/rendering/quran_rendering.db.gz"
    const val QURAN_RENDERING_MANIFEST = "quran/rendering/manifest.json"
    const val QURAN_RECITATIONS_RAW = "quran/recitations_raw.json"

    const val DUA_KEYWORD_MAP = "duas/catalog/dua_keyword_map.json"
    const val DUA_BASE = "duas/content/duas_base.json"
    const val DUA_CATEGORIES = "duas/catalog/categories.json"

    const val EVENTS = "events/islamic_events.json"

    const val MASTER_SECTIONS = "metadata/master_sections.json"
    const val SECTION_ALIASES = "metadata/section_aliases_v2.json"

    const val CATALOG = "app/lookup/catalog.json"
    const val QUERY_ROUTER = "app/routing/query_router.json"

    const val OFFLINE_CITIES = "locations/offline-cities.json"
    const val CITY_TRANSLATIONS = "locations/city_translations.json"

    const val QURAN_LICENSES = "legal/licenses/quran_licenses.json"
    const val HADITH_LICENSES = "legal/licenses/hadith_licenses.json"

    // ---- Decompressed targets, relative to BundleBootstrap.rootDir ----
    const val CORE_DB = "core/core.db"
    const val QURAN_DB = "quran/quran.db"
    const val QURAN_RENDERING_DB = "quran/quran_rendering.db"

    fun hadithDbRelative(lang: String): String = "hadith/database/$lang/hadith.db"

    // ---- Parameterised paths ----
    fun hadithDb(lang: String): String = "hadith/database/$lang/hadith.dbz"
    fun quranRecitations(lang: String): String = "quran/recitations_$lang.json"
    fun duas(lang: String): String = "duas/content/duas_$lang.json"
    fun i18n(lang: String): String = "i18n/$lang.json"
    fun langSections(lang: String): String = "metadata/${lang}_sections.json"
    fun context(id: String): String = "hadith/contexts/$id.json"
    fun topic(id: String): String = "hadith/topics/$id.json"
    fun privacy(lang: String): String = "legal/privacy/privacy_$lang.json"
    fun mosqueDb(country: String): String = "mosques/$country.db.gz"
    fun font(file: String): String = when (file) {
        "Outfit-Regular.ttf", "Outfit-Bold.ttf" -> "assets/fonts/latin/$file"
        "NotoSansBengali-Regular.ttf" -> "assets/fonts/bengali/$file"
        "NotoSansSC-Regular.ttf" -> "assets/fonts/chinese/$file"
        "JameelNooriNastaleeq.ttf", "NotoNastaliqUrdu-Regular.ttf" -> "assets/fonts/urdu/$file"
        else -> "assets/fonts/arabic/$file"
    }
    fun tasbihSound(file: String): String = "assets/sounds/tasbih/$file"

    /** Supported content languages, mirroring the bundle layout. */
    val CONTENT_LANGUAGES = listOf("ar", "bn", "en", "id", "tr", "ur", "zh")

    /** Languages that ship a hadith database. */
    val HADITH_LANGUAGES = listOf("ar", "bn", "en", "id", "tr", "ur", "zh")

    /** Languages that ship a privacy policy document. */
    val PRIVACY_LANGUAGES = listOf("ar", "bn", "en", "id", "tr", "ur", "zh")
}
