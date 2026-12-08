package com.siratcompanion.android.i18n

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import com.siratcompanion.android.SiratApplication
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AssetReader
import com.siratcompanion.android.core.RawPaths
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Runtime string lookup, ported from `L` in
 * `entry/src/main/ets/i18n/LocalizationHelper.ets`.
 *
 * ## Two catalogues, because the original has two
 *
 * HarmonyOS resolves UI strings through `resourceManager.getOverrideResourceManager`
 * over the per-language `resources/<lang>/element/string.json` tables (835 keys)
 * plus `strarray.json` (4 arrays). The Android port reproduces those tables as
 * generated Android resources:
 *
 *  - `res/values/strings_hos.xml` and `res/values-{ar,bn,in,tr,ur,zh-rCN}/strings_hos.xml`
 *  - `res/values/arrays_hos.xml`
 *
 * The bundled `assets/i18n/<lang>.json` files are a *different* catalogue: the
 * 307 content labels (`topic_*`, `context_*`, `category_*`, `collection_*`) read by
 * `HadithSearchService.translate()` and the content screens. Only seven
 * `collection_*` keys exist in both tables. They are the same labels (a few
 * translations differ only in punctuation); resources win, which is exactly what
 * the HarmonyOS `L` did, while `HadithSearchService` can keep reading the JSON
 * values directly. The precedence below therefore matches the original:
 *
 * ```
 * requested language: resource -> JSON
 * English:            resource -> JSON
 * the key itself
 * ```
 *
 * Resources are read through a per-language `Resources` created with
 * `createConfigurationContext` (API 17+), which is the Android equivalent of
 * `getOverrideResourceManager`: no Activity recreation, no
 * `setApplicationLocales`, no dependency. The English resource fallback that
 * Android performs internally for a missing locale entry is the same OS
 * fall-through the HarmonyOS resource manager provided.
 *
 * The JSON side remains a JSON array of `{ "name": ..., "value": ... }` objects.
 * Its parser also accepts a flat object, a wrapped resource dump
 * (`{"string":[...]}` / `{"strarray":[...]}`), and array values written either as
 * `["a","b"]` or `[{"value":"a"}, ...]`. It is parsed once per language into an
 * immutable [LangTable].
 *
 * ## Caching and threading
 *
 *  - One `Resources` per language, cached in [resourcesByLanguage].
 *  - `getIdentifier` results (`Int`, including 0 misses) resolved once and cached
 *    per language in [stringIdsByLanguage] / [arrayIdsByLanguage];
 *    `getIdentifier` is the slow part.
 *  - One parsed JSON [LangTable] per language.
 *
 * The first lookup (normally the first frame of the root screen) loads the
 * current language's JSON and English's JSON and creates their `Resources`
 * synchronously, so the first frame is correct. Remaining JSON catalogues are
 * warmed on [loader]; a *current-language* miss returns English until the warm
 * load lands, at which point [addLoadListener] invalidates the Compose tree.
 * An explicit lookup for a different language — `get(key, "ar")` while the UI is
 * English, normally a content-data call — is a synchronous API promise: its JSON
 * is loaded on first use and cached, so the caller never sees a transient English
 * value. Resource creation and identifier resolution happen lazily on first
 * touch. Normal current-language rendering does no asset I/O after bootstrap.
 *
 * ## Override semantics (kept from the original)
 *
 *  - `app_language_override` is the *raw user pick*: one of the seven codes or
 *    `"system"`.
 *  - `app_language` is the *resolved* code every lookup reads.
 *  - [resolveOverride] maps a raw pick to a concrete code; `"system"` (and any
 *    unknown value) resolves through [matchSystemLocale].
 *  - [setLanguage] mirrors the original `AppStorage` write of the resolved
 *    value. [setLanguageOverride] mirrors `SettingsHelper.saveLanguage()`:
 *    persist the raw pick, persist the resolved value, apply it to the process
 *    locale and pre-warm the new table.
 */
object L {

    /** English is the base catalogue and the guaranteed fallback. */
    val DEFAULT_LANGUAGE: String = AppLanguage.ENGLISH.code

    /** Raw override sentinel that means "follow the device locale". */
    val SYSTEM_LANGUAGE: String = AppLanguage.SYSTEM.code

    private const val TAG = "Localization"
    private const val LANG_KEY_PREFIX = "lang_"

    // ============================================================
    // CACHE / EXECUTION STATE
    // ============================================================

    /** Parsed catalogue per language. Written once per language, then read-only. */
    private val tables = ConcurrentHashMap<String, LangTable>()

    /** Languages whose asset is missing or malformed; never retried per lookup. */
    private val failed = ConcurrentHashMap.newKeySet<String>()

    /** Languages currently queued on [loader], so a burst of misses queues once. */
    private val loading = ConcurrentHashMap.newKeySet<String>()

    /** Notified (on the loader thread) after a catalogue finishes loading. */
    private val loadListeners = CopyOnWriteArrayList<(String) -> Unit>()

    /** Missing keys already reported, so a repeated screen render cannot flood the log. */
    private val missingWarned = ConcurrentHashMap.newKeySet<String>()

    private val loader = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "sirat-i18n").apply { isDaemon = true }
    }

    private val bootstrapLock = Any()
    private val loadLock = Any()

    @Volatile
    private var bootstrapped = false

    @Volatile
    private var appContext: Context? = null

    /** One localized `Resources` per language; `createConfigurationContext` once, not per lookup. */
    private val resourcesByLanguage = ConcurrentHashMap<String, Resources>()

    /** Languages whose localized Resources could not be created, so we stop retrying. */
    private val resourceFailures = ConcurrentHashMap.newKeySet<String>()

    private val resourceLock = Any()

    /** `getIdentifier(key, "string", pkg)` per language, including cached 0 misses. */
    private val stringIdsByLanguage = ConcurrentHashMap<String, ConcurrentHashMap<String, Int>>()

    /** `getIdentifier(key, "array", pkg)` per language, including cached 0 misses. */
    private val arrayIdsByLanguage = ConcurrentHashMap<String, ConcurrentHashMap<String, Int>>()

    @Volatile
    private var packageNameCache: String? = null

    // ============================================================
    // LIFECYCLE
    // ============================================================

    /**
     * Call once from the composition root before the first screen renders, as
     * `EntryAbility.onWindowStageCreate()` did on HarmonyOS.
     *
     * The call is optional on Android: [applicationContext] falls back to
     * `SiratApplication.instance`, and the first lookup bootstraps itself. It
     * exists for API parity and to let an early caller reset the caches (for
     * example after a backup restore).
     */
    fun init(context: Context) {
        appContext = context.applicationContext
        synchronized(loadLock) {
            tables.clear()
            failed.clear()
            loading.clear()
            missingWarned.clear()
        }
        synchronized(resourceLock) {
            resourcesByLanguage.clear()
            resourceFailures.clear()
            stringIdsByLanguage.clear()
            arrayIdsByLanguage.clear()
        }
        packageNameCache = null
        bootstrapped = false
        bootstrap()
        AppLogger.info(TAG, "initialized (language=${current()})")
    }

    // ============================================================
    // OVERRIDE RESOLUTION
    // ============================================================

    /**
     * Resolve a raw override value to a concrete language code.
     *
     * - one of the seven codes -> returned as-is
     * - `"system"` or anything else -> [matchSystemLocale] (English by default)
     */
    fun resolveOverride(override: String): String {
        val normalized = override.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty() || normalized == SYSTEM_LANGUAGE) return matchSystemLocale()
        val primary = normalized.substringBefore('-').substringBefore('_')
        val canonical = if (primary == "in") AppLanguage.INDONESIAN.code else primary
        return if (AppLanguage.isSupported(canonical)) canonical else matchSystemLocale()
    }

    /**
     * The device locale's primary subtag, mapped onto the supported set.
     *
     * Uses `Resources.getSystem()` rather than `Locale.getDefault()` so that
     * [applySystemLanguage] pinning the *display* locale cannot make "follow the
     * system" resolve to the app's own pick. Legacy Indonesian (`in`) maps to
     * `id`, matching the original. Any failure falls back to English.
     */
    fun matchSystemLocale(): String {
        return try {
            val locales = Resources.getSystem().configuration.locales
            if (locales.isEmpty) {
                DEFAULT_LANGUAGE
            } else {
                when (locales[0].language.lowercase(Locale.ROOT)) {
                    "zh" -> AppLanguage.CHINESE.code
                    "ar" -> AppLanguage.ARABIC.code
                    "en" -> AppLanguage.ENGLISH.code
                    "id", "in" -> AppLanguage.INDONESIAN.code
                    "ur" -> AppLanguage.URDU.code
                    "tr" -> AppLanguage.TURKISH.code
                    "bn" -> AppLanguage.BENGALI.code
                    else -> DEFAULT_LANGUAGE
                }
            }
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "matchSystemLocale failed: ${t.message}")
            DEFAULT_LANGUAGE
        }
    }

    /**
     * Apply the preferred language to the process default locale, the Android
     * analogue of `i18n.System.setAppPreferredLanguage()`.
     *
     * Android has no in-process "preferred language" that affects native
     * overlays without recreating the Activity, so this sets only the DISPLAY
     * locale category: date/number formatting keeps the system locale, while
     * text direction and locale-aware widgets see the picked language. Compose
     * RTL is enforced independently via `LocalLayoutDirection` in
     * `ProvideStrings`.
     */
    fun applySystemLanguage(override: String) {
        try {
            val locale = when (override) {
                AppLanguage.SYSTEM.code -> systemLocale()
                AppLanguage.ENGLISH.code -> Locale.ENGLISH
                AppLanguage.CHINESE.code -> Locale.forLanguageTag("zh")
                AppLanguage.ARABIC.code -> Locale.forLanguageTag("ar")
                AppLanguage.INDONESIAN.code -> Locale.forLanguageTag("id")
                AppLanguage.URDU.code -> Locale.forLanguageTag("ur")
                AppLanguage.TURKISH.code -> Locale.forLanguageTag("tr")
                AppLanguage.BENGALI.code -> Locale.forLanguageTag("bn")
                else -> Locale.ENGLISH
            }
            Locale.setDefault(Locale.Category.DISPLAY, locale)
            AppLogger.info(TAG, "app preferred language set to ${locale.toLanguageTag()}")
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "failed to apply preferred language: ${t.message}")
        }
    }

    // ============================================================
    // LANGUAGE STATE
    // ============================================================

    /**
     * The concrete language every lookup uses by default.
     *
     * Reads the resolved `app_language` preference. When it has not been written
     * yet (fresh install, or a restore that skipped startup migration), the raw
     * override is resolved on the fly instead of silently defaulting to English —
     * Android has no `EntryAbility` equivalent in this slice, so `L` self-heals
     * the missing resolved value without writing preferences during composition.
     */
    fun current(): String {
        val stored = PreferencesHelper.getString(StorageKeys.LANGUAGE, "")
        if (stored.isNotEmpty()) return stored
        return resolveOverride(currentOverride())
    }

    /**
     * The raw user pick (`"system"` or a concrete code), mirroring
     * `SettingsHelper.getLanguageOverride()`.
     */
    fun currentOverride(): String {
        val stored = PreferencesHelper.getString(StorageKeys.LANGUAGE_OVERRIDE, "")
        return if (stored.isEmpty()) SYSTEM_LANGUAGE else stored
    }

    /**
     * Mirror of the original `L.setLanguage`: write the resolved language used
     * by every lookup, and pre-warm its catalogue in the background.
     *
     * Pass a concrete code, or `"system"` to store the sentinel (lookups resolve
     * it through [matchSystemLocale]). To persist a raw picker selection use
     * [setLanguageOverride] instead.
     */
    fun setLanguage(lang: String) {
        PreferencesHelper.setString(StorageKeys.LANGUAGE, lang)
        preload(lang)
    }

    /**
     * Full port of `SettingsHelper.saveLanguage()`: persist the raw pick, persist
     * the resolved code, apply the process locale and pre-warm the catalogue.
     * This is what a language picker should call.
     */
    fun setLanguageOverride(override: String) {
        val raw = if (override.isEmpty()) SYSTEM_LANGUAGE else override
        val resolved = resolveOverride(raw)

        PreferencesHelper.setString(StorageKeys.LANGUAGE_OVERRIDE, raw)
        PreferencesHelper.setString(StorageKeys.LANGUAGE, resolved)

        preload(resolved)
        applySystemLanguage(raw)
        PreferencesHelper.flushNow()
    }

    /** True when the current language is right-to-left. */
    fun isRtl(): Boolean = isRtlLang(current())

    /**
     * True only for Arabic and Urdu. Bengali is intentionally LTR; `"system"`
     * and unknown codes are false, exactly like the original.
     */
    fun isRtlLang(lang: String): Boolean = AppLanguage.isRtl(lang)

    /**
     * Display label for a language code, from the current UI language.
     *
     * The original is literally `L.get("lang_$lang")`. That now resolves from the
     * generated `strings_hos.xml` resource table (`lang_en`, `lang_ar`, ...); the
     * [AppLanguage.displayLabel] arm remains as a safety net if a future catalogue
     * omits a label, instead of leaking `lang_ar` into the picker.
     */
    fun getLanguageLabel(lang: String): String {
        bootstrap()
        val key = LANG_KEY_PREFIX + lang
        val fromCatalogue = lookupString(key, lookupLanguage(null), allowBlockingLoad = false)
        return fromCatalogue ?: AppLanguage.labelOf(lang) ?: key
    }

    // ============================================================
    // LOOKUPS
    // ============================================================

    /**
     * Resolve [key] in [lang] (or the current language when null/empty).
     *
     * Chain: requested-language resource -> requested-language JSON -> English
     * resource -> English JSON -> the key itself, so a missing entry is visible
     * rather than blank.
     */
    fun get(key: String, lang: String? = null): String {
        bootstrap()
        val currentLanguage = lookupLanguage(null)
        val language = if (lang.isNullOrEmpty()) currentLanguage else lookupLanguage(lang)
        val value = lookupString(key, language, allowBlockingLoad = language != currentLanguage)
        if (value != null) return value

        warnMissing("string", key, language)
        return key
    }

    /**
     * Resolve an array-valued entry in [lang] (or the current language) through
     * the `string-array` resources first, then an array value in the JSON
     * catalogue. Returns an empty list when neither has the key, exactly as the
     * original `getStringArrayByNameSync` failure path did.
     */
    fun getArray(key: String, lang: String? = null): List<String> {
        bootstrap()
        val currentLanguage = lookupLanguage(null)
        val language = if (lang.isNullOrEmpty()) currentLanguage else lookupLanguage(lang)
        val value = lookupArrayList(key, language, allowBlockingLoad = language != currentLanguage)
        if (value != null) return value

        warnMissing("string-array", key, language)
        return emptyList()
    }

    /** True once [language] has been parsed into the cache. */
    fun isLoaded(language: String): Boolean = tables.containsKey(language)

    /**
     * Schedule a background load for [language] without waiting for it. Called by
     * [setLanguage] / [setLanguageOverride] so a switch is usually warm before the
     * next frame; callers may also pre-warm a picker's options.
     */
    fun preload(language: String) {
        val target = if (language == SYSTEM_LANGUAGE) matchSystemLocale() else language
        if (!AppLanguage.isSupported(target)) return
        bootstrap()
        requestLoad(target)
    }

    /**
     * Register a callback fired with the language tag after its catalogue is
     * parsed. Returns an unsubscribe lambda. Callbacks run on the loader thread;
     * the Compose binding uses this to invalidate `ProvideStrings`.
     */
    fun addLoadListener(listener: (String) -> Unit): () -> Unit {
        loadListeners.add(listener)
        return { loadListeners.remove(listener) }
    }

    // ============================================================
    // INTERNALS
    // ============================================================

    /**
     * Bootstrap the current language and English exactly once, synchronously:
     * parse their JSON catalogues and create their localized `Resources`. This is
     * the single permitted blocking read; every later JSON miss is filled by
     * [requestLoad].
     */
    private fun bootstrap() {
        if (bootstrapped) return
        synchronized(bootstrapLock) {
            if (bootstrapped) return
            val language = lookupLanguage(null)
            loadNow(language)
            if (language != DEFAULT_LANGUAGE) {
                loadNow(DEFAULT_LANGUAGE)
            }
            resourcesFor(language)
            if (language != DEFAULT_LANGUAGE) {
                resourcesFor(DEFAULT_LANGUAGE)
            }
            // Queue the remaining JSON catalogues in the background so a picker
            // switch or a cross-language content label is warm by the time it is
            // needed. This never blocks: requestLoad() only enqueues.
            for (code in AppLanguage.SUPPORTED_CODES) {
                if (code != language && code != DEFAULT_LANGUAGE) {
                    requestLoad(code)
                }
            }
            bootstrapped = true
        }
    }

    private fun lookupLanguage(lang: String?): String {
        val requested = if (!lang.isNullOrEmpty()) lang else current()
        return if (requested == SYSTEM_LANGUAGE) matchSystemLocale() else requested
    }

    /**
     * Full chain for one key: requested resource, requested JSON, English
     * resource, English JSON. Null means "return the key / empty array".
     *
     * [allowBlockingLoad] is true only when the caller explicitly asked for a
     * language other than the current one. That explicit request is a synchronous
     * API promise (and normally happens off the UI thread, e.g. a content
     * language); the current-language miss path stays asynchronous and falls back
     * to English until the background load lands.
     */
    private fun lookupString(
        key: String,
        language: String,
        allowBlockingLoad: Boolean
    ): String? {
        resourceString(key, language)?.let { return it }
        lookupJson(key, language, allowBlockingLoad)?.let { return it }
        if (language != DEFAULT_LANGUAGE) {
            resourceString(key, DEFAULT_LANGUAGE)?.let { return it }
            lookupJson(key, DEFAULT_LANGUAGE, allowBlockingLoad)?.let { return it }
        }
        return null
    }

    private fun lookupArrayList(
        key: String,
        language: String,
        allowBlockingLoad: Boolean
    ): List<String>? {
        resourceArray(key, language)?.let { return it }
        lookupJsonArray(key, language, allowBlockingLoad)?.let { return it }
        if (language != DEFAULT_LANGUAGE) {
            resourceArray(key, DEFAULT_LANGUAGE)?.let { return it }
            lookupJsonArray(key, DEFAULT_LANGUAGE, allowBlockingLoad)?.let { return it }
        }
        return null
    }

    private fun lookupJson(
        key: String,
        language: String,
        allowBlockingLoad: Boolean
    ): String? {
        val table = jsonTable(language, allowBlockingLoad)
        return table?.strings?.get(key)
    }

    private fun lookupJsonArray(
        key: String,
        language: String,
        allowBlockingLoad: Boolean
    ): List<String>? {
        val table = jsonTable(language, allowBlockingLoad)
        return table?.arrays?.get(key)
    }

    private fun jsonTable(language: String, allowBlockingLoad: Boolean): LangTable? {
        tables[language]?.let { return it }
        if (!allowBlockingLoad || !AppLanguage.isSupported(language)) {
            return tableFor(language)
        }
        // Explicit cross-language request: load synchronously so the caller gets
        // that language rather than a transient English fallback. No listener
        // notification is needed because this call returns the loaded value.
        return loadNow(language, notify = false)
    }

    // ============================================================
    // RESOURCE-SIDE LOOKUP
    // ============================================================

    /**
     * The application context. [init] sets it, but in case the composition root
     * does not call [init] the app singleton is a safe fallback — it is assigned
     * first in `SiratApplication.onCreate` and every other helper already relies
     * on it.
     */
    private fun applicationContext(): Context? {
        appContext?.let { return it }
        val context = runCatching { SiratApplication.instance.applicationContext }.getOrNull()
            ?: return null
        appContext = context
        return context
    }

    private fun packageName(): String? {
        packageNameCache?.let { return it }
        val name = applicationContext()?.packageName ?: return null
        packageNameCache = name
        return name
    }

    /**
     * A per-language `Resources` equivalent to the HarmonyOS override resource
     * manager: copy the current configuration (preserving density, colour mode,
     * mcc/mnc, ...) and change only the locale. Created once and cached.
     */
    private fun resourcesFor(language: String): Resources? {
        if (!AppLanguage.isSupported(language)) return null
        resourcesByLanguage[language]?.let { return it }
        if (resourceFailures.contains(language)) return null

        val context = applicationContext() ?: return null
        synchronized(resourceLock) {
            resourcesByLanguage[language]?.let { return it }
            if (resourceFailures.contains(language)) return null

            return runCatching {
                val configuration = Configuration(context.resources.configuration)
                val locale = localeFor(language)
                configuration.setLocale(locale)
                configuration.setLayoutDirection(locale)
                val localized = context.createConfigurationContext(configuration).resources
                resourcesByLanguage[language] = localized
                localized
            }.getOrElse { error ->
                resourceFailures.add(language)
                AppLogger.warn(TAG, "could not create resources for '$language': ${error.message}")
                null
            }
        }
    }

    /**
     * The resource qualifier is `values-zh-rCN`, so `zh` must become `zh-CN`.
     * Android stores Indonesian under the legacy ISO code `in` (`values-in`), and
     * its Locale API deliberately canonicalises to that code.
     */
    private fun localeFor(language: String): Locale = when (language) {
        AppLanguage.CHINESE.code -> Locale.forLanguageTag("zh-CN")
        AppLanguage.INDONESIAN.code -> Locale.forLanguageTag("in")
        else -> Locale.forLanguageTag(language)
    }

    @SuppressLint("DiscouragedApi") // dynamic lookup by design; results are cached below
    private fun resourceId(
        cache: ConcurrentHashMap<String, ConcurrentHashMap<String, Int>>,
        language: String,
        key: String,
        type: String
    ): Int {
        if (key.isEmpty()) return 0
        val ids = cache.computeIfAbsent(language) { ConcurrentHashMap() }
        ids[key]?.let { return it }

        // Do not cache a miss when there is no context yet: a later lookup, once
        // SiratApplication has initialised, must be able to succeed.
        val resources = resourcesFor(language) ?: return 0
        val packageName = packageName() ?: return 0

        var id = runCatching { resources.getIdentifier(key, type, packageName) }
            .getOrDefault(0)
        if (id == 0) {
            val normalized = normalizedResourceName(key)
            if (normalized != null) {
                id = runCatching { resources.getIdentifier(normalized, type, packageName) }
                    .getOrDefault(0)
            }
        }
        ids[key] = id
        return id
    }

    /**
     * `getIdentifier` is the slow part; it runs at most once per key+language.
     * The only names the resource generator rewrites are the two camel-case keys
     * (`EntryAbility_label` -> `entry_ability_label`), handled lazily here.
     */
    private fun normalizedResourceName(key: String): String? {
        if (key.all { it in 'a'..'z' || it in '0'..'9' || it == '_' }) return null
        val cleaned = key
            .replace(Regex("[^A-Za-z0-9_]"), "_")
            .replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), "_")
            .lowercase(Locale.ROOT)
        if (cleaned.isEmpty()) return null
        val prefixed = if (cleaned[0].isLetter()) cleaned else "s_$cleaned"
        return prefixed.takeIf { it != key }
    }

    private fun resourceString(key: String, language: String): String? {
        val id = resourceId(stringIdsByLanguage, language, key, "string")
        if (id == 0) return null
        val resources = resourcesFor(language) ?: return null
        return runCatching { resources.getString(id) }.getOrNull()
    }

    private fun resourceArray(key: String, language: String): List<String>? {
        val id = resourceId(arrayIdsByLanguage, language, key, "array")
        if (id == 0) return null
        val resources = resourcesFor(language) ?: return null
        return runCatching { resources.getStringArray(id).toList() }.getOrNull()
    }

    private fun tableFor(language: String): LangTable? {
        tables[language]?.let { return it }
        if (!AppLanguage.isSupported(language)) return null
        if (failed.contains(language)) return null
        requestLoad(language)
        return null
    }

    private fun requestLoad(language: String) {
        if (!AppLanguage.isSupported(language)) return
        if (tables.containsKey(language) || failed.contains(language)) return
        if (!loading.add(language)) return

        try {
            loader.execute {
                try {
                    loadNow(language)
                } catch (t: Throwable) {
                    failed.add(language)
                    AppLogger.warn(TAG, "background load failed for '$language': ${t.message}")
                } finally {
                    loading.remove(language)
                }
            }
        } catch (t: Throwable) {
            loading.remove(language)
            AppLogger.warn(TAG, "could not queue load for '$language': ${t.message}")
        }
    }

    private fun loadNow(language: String, notify: Boolean = true): LangTable? {
        if (!AppLanguage.isSupported(language)) return null
        tables[language]?.let { return it }
        if (failed.contains(language)) return null

        var loaded: LangTable? = null
        synchronized(loadLock) {
            tables[language]?.let { return it }
            if (failed.contains(language)) return null

            val table = parseTable(language)
            if (table == null) {
                failed.add(language)
                return null
            }
            tables[language] = table
            loaded = table
        }
        if (notify) notifyListeners(language)
        return loaded
    }

    private fun notifyListeners(language: String) {
        for (listener in loadListeners) {
            runCatching { listener(language) }
        }
    }

    /**
     * Report a missing entry once per kind+language+key. A repeated render of a
     * genuinely missing key should not flood AppLogger's synchronous file writer.
     */
    private fun warnMissing(kind: String, key: String, language: String) {
        val token = "$kind|$language|$key"
        if (missingWarned.add(token)) {
            AppLogger.warn(TAG, "missing $kind key: $key (language=$language)")
        }
    }

    private fun systemLocale(): Locale = try {
        val locales = Resources.getSystem().configuration.locales
        if (locales.isEmpty) Locale.getDefault() else locales[0]
    } catch (t: Throwable) {
        Locale.getDefault()
    }

    private fun readAsset(path: String): String? {
        AssetReader.readText(path)?.let { return it }
        // Fallback for the brief window before SiratApplication.instance exists
        // (or when L is exercised from a non-Application harness).
        val context = applicationContext() ?: return null
        return runCatching {
            context.assets.open(path).bufferedReader().use { it.readText() }
        }.getOrNull()
    }

    private fun parseTable(language: String): LangTable? {
        val path = RawPaths.i18n(language)
        val raw = readAsset(path) ?: return null
        return runCatching { parseTableText(raw) }.getOrElse { error ->
            AppLogger.warn(TAG, "malformed $path: ${error.message}")
            null
        }
    }

    /**
     * Parse the three accepted catalogue shapes into strings and arrays.
     * Returns null only when the document is not JSON/JSON-array shaped at all.
     */
    private fun parseTableText(raw: String): LangTable? {
        val text = raw.trim().trimStart('\uFEFF')
        if (text.isEmpty()) return null

        val strings = LinkedHashMap<String, String>()
        val arrays = LinkedHashMap<String, List<String>>()

        when (text.first()) {
            '[' -> readEntries(JSONArray(text), strings, arrays)
            '{' -> {
                val root = JSONObject(text)
                val stringEntries = root.optJSONArray("string")
                val arrayEntries = root.optJSONArray("strarray")
                if (stringEntries != null || arrayEntries != null) {
                    if (stringEntries != null) readEntries(stringEntries, strings, arrays)
                    if (arrayEntries != null) readEntries(arrayEntries, strings, arrays)
                } else {
                    readFlatObject(root, strings, arrays)
                }
            }
            else -> return null
        }
        return LangTable(strings, arrays)
    }

    private fun readEntries(
        entries: JSONArray,
        strings: MutableMap<String, String>,
        arrays: MutableMap<String, List<String>>
    ) {
        for (index in 0 until entries.length()) {
            val entry = entries.optJSONObject(index) ?: continue
            val name = entry.optString("name")
            if (name.isEmpty()) continue
            putEntry(name, entry, strings, arrays)
        }
    }

    private fun readFlatObject(
        root: JSONObject,
        strings: MutableMap<String, String>,
        arrays: MutableMap<String, List<String>>
    ) {
        val keys = root.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            if (root.isNull(name)) continue
            val arrayValue = root.optJSONArray(name)
            if (arrayValue != null) {
                arrays[name] = toStringList(arrayValue)
                continue
            }
            val objectValue = root.optJSONObject(name)
            if (objectValue != null) {
                strings[name] = objectValue.optString("value")
                continue
            }
            strings[name] = root.optString(name)
        }
    }

    private fun putEntry(
        name: String,
        entry: JSONObject,
        strings: MutableMap<String, String>,
        arrays: MutableMap<String, List<String>>
    ) {
        if (entry.isNull("value")) return
        val arrayValue = entry.optJSONArray("value")
        if (arrayValue != null) {
            arrays[name] = toStringList(arrayValue)
            return
        }
        val objectValue = entry.optJSONObject("value")
        if (objectValue != null) {
            strings[name] = objectValue.optString("value")
            return
        }
        strings[name] = entry.optString("value")
    }

    private fun toStringList(array: JSONArray): List<String> {
        val values = ArrayList<String>(array.length())
        for (index in 0 until array.length()) {
            val objectValue = array.optJSONObject(index)
            when {
                objectValue != null -> values.add(objectValue.optString("value"))
                array.isNull(index) -> values.add("")
                else -> values.add(array.optString(index))
            }
        }
        return values.toList()
    }

    /** An immutable, already-parsed catalogue. */
    private class LangTable(
        val strings: Map<String, String>,
        val arrays: Map<String, List<String>>
    )
}

/**
 * Independent content-language selection, ported from the per-content getters in
 * `SettingsHelper` (`getQuranTranslationLang`, `getHadithTranslationLang`,
 * `getDuaTranslationLang`) and the page-level resolvers.
 *
 * Each preference stores either a concrete code or the sentinel `"default"`,
 * which means "use the current UI language". This is deliberately orthogonal to
 * [L]: changing the UI language changes the fallback of all three content axes,
 * but pinning a Quran translation does not affect the UI or the hadith/dua axes.
 *
 * Hadith ships six languages (no `zh`); callers should constrain their picker
 * with `RawPaths.HADITH_LANGUAGES`, exactly as `CustomizePage` did.
 */
object ContentLanguages {

    /** Sentinel meaning "follow the current UI language". */
    const val DEFAULT: String = "default"

    /** Resolve a raw preference value against the current UI language. */
    fun resolve(raw: String, uiLanguage: String = L.current()): String {
        if (raw.isNotEmpty() && raw != DEFAULT) return raw
        return when {
            uiLanguage.isEmpty() -> L.DEFAULT_LANGUAGE
            uiLanguage == L.SYSTEM_LANGUAGE -> L.matchSystemLocale()
            else -> uiLanguage
        }
    }

    /** Resolved Quran translation language. */
    fun quranLanguage(): String = resolve(rawQuranLanguage())

    /** Resolved hadith translation language. */
    fun hadithLanguage(): String = resolve(rawHadithLanguage())

    /** Resolved dua translation language. */
    fun duaLanguage(): String = resolve(rawDuaLanguage())

    /** Raw Quran preference (`"default"` or a code), as stored. */
    fun rawQuranLanguage(): String = read(StorageKeys.QURAN_TRANSLATION_LANG)

    /** Raw hadith preference (`"default"` or a code), as stored. */
    fun rawHadithLanguage(): String = read(StorageKeys.HADITH_TRANSLATION_LANG)

    /** Raw dua preference (`"default"` or a code), as stored. */
    fun rawDuaLanguage(): String = read(StorageKeys.DUA_TRANSLATION_LANG)

    /** Persist the Quran translation language pick (`"default"` allowed). */
    fun setQuranLanguage(lang: String) = write(StorageKeys.QURAN_TRANSLATION_LANG, lang)

    /** Persist the hadith translation language pick (`"default"` allowed). */
    fun setHadithLanguage(lang: String) = write(StorageKeys.HADITH_TRANSLATION_LANG, lang)

    /** Persist the dua translation language pick (`"default"` allowed). */
    fun setDuaLanguage(lang: String) = write(StorageKeys.DUA_TRANSLATION_LANG, lang)

    // ---- Source-compatible names used by the settings/wizard port ----

    fun getQuranTranslationLang(): String = rawQuranLanguage()

    fun saveQuranTranslationLang(lang: String) = setQuranLanguage(lang)

    fun getHadithTranslationLang(): String = rawHadithLanguage()

    fun saveHadithTranslationLang(lang: String) = setHadithLanguage(lang)

    fun getDuaTranslationLang(): String = rawDuaLanguage()

    fun saveDuaTranslationLang(lang: String) = setDuaLanguage(lang)

    private fun read(key: String): String {
        val stored = PreferencesHelper.getString(key, DEFAULT)
        return if (stored.isEmpty()) DEFAULT else stored
    }

    private fun write(key: String, lang: String) {
        PreferencesHelper.setString(key, if (lang.isEmpty()) DEFAULT else lang)
    }
}
