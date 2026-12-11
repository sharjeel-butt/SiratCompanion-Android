package com.siratcompanion.android.duas

import android.content.Context
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AssetReader
import com.siratcompanion.android.core.RawPaths
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Preference key holding the user's favourite dua ids (JSON string array). */
private const val KEY_DUA_FAVORITES = "dua_favorites"

/** Preference key holding dua id -> prayer id bindings (JSON object of arrays). */
private const val KEY_DUA_BINDINGS = "dua_bindings"

/**
 * Offline Dua library.
 *
 * Ported 1:1 from `duas/DuaService.ets`.
 *
 * ## Merge model (unchanged)
 *
 * `duas/duas_base.json` (98 rows) is the spine: Arabic text, category and
 * reference. `duas/duas_<lang>.json` (98 entries each) overlays the localized
 * `name` / `translation` / `reference`. The merge is a three-level fallback per
 * field: UI-language overlay -> English overlay -> the base row. Favourites and
 * prayer bindings are then applied from preferences.
 *
 * ## Localization
 *
 * No localization helper is imported. [loadDuas] takes `transLang` (the
 * translation body) and `uiLang` (the name/reference) as separate parameters —
 * that split *is* the localization contract here.
 *
 * ## Faithfully preserved original behaviour
 *
 * `toggleFavorite` / `bindToPrayer` rebuild the cached [CompleteDua] from an
 * explicit field list. In the ArkTS original the rebuilt object omits
 * `transliteration`, `sources`, `reference_display` and `migration_status`, so
 * those members become `undefined` for the touched dua until the next full
 * reload. This port reproduces that exactly (the omitted members fall back to
 * their defaults) rather than "fixing" it, so the two builds behave alike. It is
 * flagged in the delivery notes as an original quirk that was kept on purpose.
 *
 * ## Threading
 *
 * All file and preference I/O runs on [Dispatchers.IO]; every public entry point
 * is `suspend`. [getDailyDuas] is `suspend` too because it lazily loads the
 * keyword map from assets (the HarmonyOS build relied on a separate startup
 * `CustomEventKeywordHelper.init()`).
 */
object DuaService {

    private const val TAG = "DuaService"

    /** Guards [cachedDuas] and [cachedLang]. */
    private val lock = Any()

    private var cachedDuas: List<CompleteDua>? = null

    /** Combined `"<transLang>_<uiLang>"` cache key, as in the original. */
    private var cachedLang: String = ""

    /**
     * Clear the in-memory cache.
     *
     * Called after a backup restore so the restored favourites and bindings take
     * effect on the next load without a language change or app restart.
     */
    fun invalidateCache() {
        synchronized(lock) {
            cachedDuas = null
            cachedLang = ""
        }
    }

    // ============================================================
    // Load
    // ============================================================

    /**
     * The merged dua list for [transLang] + [uiLang], memoised under both.
     *
     * Returns an empty list (and leaves the cache untouched) when the base or
     * English overlay is unreadable, matching the original's catch-all.
     */
    suspend fun loadDuas(
        context: Context,
        transLang: String,
        uiLang: String
    ): List<CompleteDua> {
        // The cache key must include both languages.
        val cacheKey = "${transLang}_${uiLang}"
        synchronized(lock) {
            val cached = cachedDuas
            if (cached != null && cachedLang == cacheKey) return cached
        }

        val merged = withContext(Dispatchers.IO) {
            loadDuasBlocking(context, transLang, uiLang)
        } ?: return emptyList()

        synchronized(lock) {
            cachedDuas = merged
            cachedLang = cacheKey
        }
        return merged
    }

    private fun loadDuasBlocking(
        context: Context,
        transLang: String,
        uiLang: String
    ): List<CompleteDua>? {
        return try {
            // 1. Base (Arabic text + category + reference).
            val baseArray = AssetReader.readJsonArray(RawPaths.DUA_BASE)
                ?: throw IllegalStateException("missing ${RawPaths.DUA_BASE}")
            val baseDuas = ArrayList<BaseDua>(baseArray.length())
            for (i in 0 until baseArray.length()) {
                val obj = baseArray.optJSONObject(i) ?: continue
                baseDuas.add(
                    BaseDua(
                        id = optString(obj, "id") ?: "",
                        category = optString(obj, "category") ?: "",
                        arabic = optString(obj, "arabic") ?: "",
                        reference = optString(obj, "reference") ?: "",
                        transliteration = optString(obj, "transliteration")
                    )
                )
            }

            // 2. English (guaranteed complete, used as the fallback).
            val englishText = AssetReader.readText(RawPaths.duas("en"))
                ?: throw IllegalStateException("missing ${RawPaths.duas("en")}")
            val englishDuas = parseTranslatedMap(englishText)

            // 3. UI language (name & reference).
            val uiDuas: Map<String, TranslatedDua> = if (uiLang == "en") {
                englishDuas
            } else {
                readTranslatedMapOrNull(RawPaths.duas(uiLang)) ?: englishDuas
            }

            // 4. Translation language (translation text).
            val transDuas: Map<String, TranslatedDua> = if (transLang == "en") {
                englishDuas
            } else {
                readTranslatedMapOrNull(RawPaths.duas(transLang)) ?: englishDuas
            }

            // 5. User state.
            val favorites = safeLoadStringArray(KEY_DUA_FAVORITES)
            val bindings = safeLoadRecord(KEY_DUA_BINDINGS)

            // 6. Merge with three-level fallback.
            baseDuas.map { base ->
                val uiT = uiDuas[base.id]
                    ?: englishDuas[base.id]
                    ?: TranslatedDua(name = base.id, translation = "", reference = base.reference)
                val transT = transDuas[base.id]
                    ?: englishDuas[base.id]
                    ?: TranslatedDua(name = base.id, translation = "", reference = base.reference)

                CompleteDua(
                    id = base.id,
                    category = base.category,
                    arabic = base.arabic,
                    reference = base.reference,
                    transliteration = base.transliteration,

                    // Name & reference from the UI language.
                    translatedName = uiT.name,
                    translatedReference = uiT.reference.ifEmpty { base.reference },

                    // Translation text from the translation language.
                    translatedText = transT.translation,

                    isFavorite = favorites.contains(base.id),
                    boundPrayerIds = bindings[base.id] ?: emptyList(),
                    sources = transT.sources,
                    reference_display = uiT.reference_display ?: base.reference,
                    migration_status = transT.migration_status ?: "ok"
                )
            }
        } catch (t: Throwable) {
            AppLogger.error(TAG, "Failed to load duas: ${t.message}")
            null
        }
    }

    // ============================================================
    // Favourites / bindings
    // ============================================================

    /** Toggle [id] in the favourite list and persist the new list. */
    suspend fun toggleFavorite(id: String, currentFavs: List<String>): List<String> {
        val newFavs: List<String> = if (currentFavs.contains(id)) {
            currentFavs.filter { it != id }
        } else {
            currentFavs + id
        }

        withContext(Dispatchers.IO) {
            PreferencesHelper.setString(KEY_DUA_FAVORITES, toJsonArray(newFavs).toString())
        }

        synchronized(lock) {
            cachedDuas = cachedDuas?.map { dua ->
                if (dua.id == id) {
                    // Deliberately the same explicit field list as the original;
                    // see the class note about the dropped members.
                    CompleteDua(
                        id = dua.id,
                        category = dua.category,
                        arabic = dua.arabic,
                        reference = dua.reference,
                        translatedName = dua.translatedName,
                        translatedText = dua.translatedText,
                        translatedReference = dua.translatedReference,
                        isFavorite = !dua.isFavorite,
                        boundPrayerIds = dua.boundPrayerIds,
                        transliteration = dua.transliteration,
                        sources = dua.sources,
                        reference_display = dua.reference_display,
                        migration_status = dua.migration_status
                    )
                } else {
                    dua
                }
            }
        }

        return newFavs
    }

    /** Bind or unbind [id] to a prayer timing, bumping the bindings version. */
    suspend fun bindToPrayer(id: String, prayerId: String, isBound: Boolean) {
        val prayers = withContext(Dispatchers.IO) {
            val bindJson = PreferencesHelper.getString(KEY_DUA_BINDINGS, "{}")
            val bindings = parseStringListMap(bindJson)

            val current = bindings[id] ?: emptyList()
            val updated: List<String> = when {
                isBound && !current.contains(prayerId) -> current + prayerId
                !isBound -> current.filter { it != prayerId }
                else -> current
            }
            bindings[id] = updated

            PreferencesHelper.setString(KEY_DUA_BINDINGS, toJsonObject(bindings).toString())
            val previous = PreferencesHelper.getInt(StorageKeys.DUA_BINDINGS_VERSION, 0)
            PreferencesHelper.setInt(StorageKeys.DUA_BINDINGS_VERSION, previous + 1)
            updated
        }

        synchronized(lock) {
            cachedDuas = cachedDuas?.map { dua ->
                if (dua.id == id) {
                    // Same explicit field list as the original.
                    CompleteDua(
                        id = dua.id,
                        category = dua.category,
                        arabic = dua.arabic,
                        reference = dua.reference,
                        translatedName = dua.translatedName,
                        translatedText = dua.translatedText,
                        translatedReference = dua.translatedReference,
                        isFavorite = dua.isFavorite,
                        boundPrayerIds = prayers,
                        transliteration = dua.transliteration,
                        sources = dua.sources,
                        reference_display = dua.reference_display,
                        migration_status = dua.migration_status
                    )
                } else {
                    dua
                }
            }
        }
    }

    // ============================================================
    // Daily selection
    // ============================================================

    /**
     * Up to three duas that fit today: Ramadan, Friday, the active Islamic
     * event, and the user's upcoming custom events (via the bundled keyword map),
     * then the three fixed fallbacks.
     *
     * Ids are de-duplicated in priority order and the result is capped at three,
     * exactly as the original.
     */
    suspend fun getDailyDuas(
        allDuas: List<CompleteDua>,
        ramadanInfo: RamadanInfo?,
        isFriday: Boolean,
        activeIslamicEvent: UpcomingImportantDate?,
        upcomingCustomEvents: List<UpcomingCustomEvent>,
        lang: String
    ): List<CompleteDua> = withContext(Dispatchers.IO) {
        CustomEventKeywordHelper.init()

        val idsToFind = ArrayList<String>()

        // 1. Priority: Ramadan & Friday context.
        if (ramadanInfo != null && ramadanInfo.isRamadanNow) {
            idsToFind.add("dua_breaking_the_fast")
            if (ramadanInfo.currentDayNumber >= 21) {
                idsToFind.add("dua_laylatul_qadr")
            }
        }
        if (isFriday) {
            idsToFind.add("dua_after_the_adhan")
        }

        // 2. Islamic event context.
        if (activeIslamicEvent != null) {
            when (activeIslamicEvent.key) {
                "ashura", "arafah" -> idsToFind.add("dua_fasting")
                "ramadan_start" -> idsToFind.add("dua_moon_sighting")
                "eid_fitr", "eid_adha" -> idsToFind.add("dua_eid")
                "isra_miraj" -> idsToFind.add("dua_isra_miraj")
            }
        }

        // 3. Custom event keyword scanning (JSON based).
        for (customEvent in upcomingCustomEvents) {
            idsToFind.addAll(CustomEventKeywordHelper.getDuaIdsForText(customEvent.title, lang))
        }

        // 4. Fallbacks.
        idsToFind.add("dua_morning")
        idsToFind.add("dua_before_sleeping")
        idsToFind.add("dua_guidance_to_the_straight_path")

        // De-duplicate and limit to 3.
        val result = ArrayList<CompleteDua>(3)
        val seen = HashSet<String>()
        for (id in idsToFind) {
            if (result.size >= 3) break
            if (seen.contains(id)) continue

            val found = allDuas.firstOrNull { it.id == id }
            if (found != null) {
                result.add(found)
                seen.add(id)
            }
        }

        result
    }

    // ============================================================
    // Preference / JSON helpers
    // ============================================================

    /**
     * Read a string[] from preferences. Returns `[]` on any failure — missing
     * key, malformed JSON, non-array value, or null.
     */
    private fun safeLoadStringArray(key: String): List<String> {
        return try {
            val raw = PreferencesHelper.getString(key, "[]")
            if (raw.isEmpty()) return emptyList()
            val array = runCatching { JSONArray(raw) }.getOrNull()
            if (array == null) {
                AppLogger.warn(TAG, "$key is not an array — ignoring")
                return emptyList()
            }
            val out = ArrayList<String>(array.length())
            for (i in 0 until array.length()) {
                val value = array.opt(i)
                if (value is String) out.add(value)
            }
            out
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "$key parse failed: ${t.message}")
            emptyList()
        }
    }

    /** Read a `Map<String, List<String>>` from preferences; `{}` on any failure. */
    private fun safeLoadRecord(key: String): Map<String, List<String>> {
        return try {
            val raw = PreferencesHelper.getString(key, "{}")
            if (raw.isEmpty()) return emptyMap()
            val asArray = runCatching { JSONArray(raw) }.getOrNull()
            if (asArray != null) {
                AppLogger.warn(TAG, "$key is not an object — ignoring")
                return emptyMap()
            }
            parseStringListMap(raw)
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "$key parse failed: ${t.message}")
            emptyMap()
        }
    }

    private fun parseStringListMap(raw: String): MutableMap<String, List<String>> {
        val out = LinkedHashMap<String, List<String>>()
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return out
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val array = obj.optJSONArray(key) ?: continue
            val list = ArrayList<String>(array.length())
            for (i in 0 until array.length()) {
                val value = array.opt(i)
                if (value is String) list.add(value)
            }
            out[key] = list
        }
        return out
    }

    private fun toJsonArray(values: List<String>): JSONArray {
        val array = JSONArray()
        values.forEach { array.put(it) }
        return array
    }

    private fun toJsonObject(map: Map<String, List<String>>): JSONObject {
        val obj = JSONObject()
        map.forEach { (key, values) -> obj.put(key, toJsonArray(values)) }
        return obj
    }

    /** `duas/duas_<lang>.json`, or `null` when the document is absent/broken. */
    private fun readTranslatedMapOrNull(path: String): Map<String, TranslatedDua>? {
        val text = AssetReader.readText(path) ?: return null
        return runCatching { parseTranslatedMap(text) }.getOrNull()
    }

    private fun parseTranslatedMap(text: String): Map<String, TranslatedDua> {
        val root = JSONObject(text)
        val out = HashMap<String, TranslatedDua>(root.length())
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val obj = root.optJSONObject(key) ?: continue
            out[key] = TranslatedDua(
                name = optString(obj, "name") ?: "",
                translation = optString(obj, "translation") ?: "",
                reference = optString(obj, "reference") ?: "",
                sources = parseSources(obj.optJSONArray("sources")),
                reference_display = optString(obj, "reference_display"),
                migration_status = optString(obj, "migration_status")
            )
        }
        return out
    }

    private fun parseSources(array: JSONArray?): List<DuaSource> {
        if (array == null) return emptyList()
        val out = ArrayList<DuaSource>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            out.add(
                DuaSource(
                    type = optString(obj, "type") ?: "",
                    role = optString(obj, "role") ?: "",
                    id = optString(obj, "id"),
                    surah = optNullableInt(obj, "surah"),
                    ayah = optNullableInt(obj, "ayah"),
                    display = optString(obj, "display")
                )
            )
        }
        return out
    }

    private fun optNullableInt(obj: JSONObject, key: String): Int? =
        if (!obj.has(key) || obj.isNull(key)) null else obj.optInt(key, 0)

    /** `optString` that maps an explicit JSON `null` to `null` instead of `"null"`. */
    private fun optString(obj: JSONObject, key: String): String? =
        if (!obj.has(key) || obj.isNull(key)) null else obj.optString(key)
}

/**
 * Maps the title of a user-created custom event onto bundled dua ids.
 *
 * Ported 1:1 from `duas/CustomEventKeywordHelper.ets`, kept in this file because
 * the Dua service is its only consumer: `duas/dua_keyword_map.json` is an array
 * of `{category, duaId, keywords: { <lang>: [..] }}`. A category matches when any
 * keyword for the requested language (falling back to `en`) is a substring of
 * the lowercased event title.
 *
 * The HarmonyOS build required an explicit `init(context)` before use; here
 * [init] is idempotent and [DuaService.getDailyDuas] calls it on
 * [Dispatchers.IO] before scanning, so callers never have to sequence it.
 */
internal object CustomEventKeywordHelper {

    private const val TAG = "CustomEventKeywordHelper"

    private val lock = Any()

    private var mappings: List<KeywordMap> = emptyList()
    private var isLoaded: Boolean = false

    /** One `dua_keyword_map.json` entry. */
    data class KeywordMap(
        val category: String,
        val duaId: String,
        val keywords: Map<String, List<String>>
    )

    /** Blocking load; call on a background dispatcher. */
    fun init() {
        synchronized(lock) {
            if (isLoaded) return
            try {
                val array = AssetReader.readJsonArray(RawPaths.DUA_KEYWORD_MAP)
                    ?: throw IllegalStateException("missing ${RawPaths.DUA_KEYWORD_MAP}")
                val loaded = ArrayList<KeywordMap>(array.length())
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val keywordsObj = obj.optJSONObject("keywords") ?: continue
                    val keywords = HashMap<String, List<String>>()
                    val keys = keywordsObj.keys()
                    while (keys.hasNext()) {
                        val lang = keys.next()
                        val words = keywordsObj.optJSONArray(lang) ?: continue
                        val list = ArrayList<String>(words.length())
                        for (j in 0 until words.length()) {
                            val value = words.opt(j)
                            if (value is String) list.add(value)
                        }
                        keywords[lang] = list
                    }
                    loaded.add(
                        KeywordMap(
                            category = obj.optString("category", ""),
                            duaId = obj.optString("duaId", ""),
                            keywords = keywords
                        )
                    )
                }
                mappings = loaded
                isLoaded = true
                AppLogger.info(TAG, "Loaded ${mappings.size} keyword categories")
            } catch (t: Throwable) {
                AppLogger.error(TAG, "Failed to load keyword map: ${t.message}")
            }
        }
    }

    /** Scans [text] for keywords in [lang] and returns the mapped dua ids. */
    fun getDuaIdsForText(text: String, lang: String): List<String> {
        val lowerText = text.lowercase()
        val resultIds = ArrayList<String>()
        val current = synchronized(lock) { mappings }

        for (map in current) {
            // Keywords for the current language, falling back to English.
            val keywords = map.keywords[lang] ?: map.keywords["en"] ?: emptyList()
            for (keyword in keywords) {
                if (lowerText.contains(keyword.lowercase())) {
                    resultIds.add(map.duaId)
                    break // Found a match in this category; move to the next one.
                }
            }
        }

        return resultIds
    }
}
