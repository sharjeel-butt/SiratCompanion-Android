package com.siratcompanion.android.hadith

import android.content.Context
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AssetReader
import com.siratcompanion.android.core.RawPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Query routing, keyword search and metadata indexing for the Hadith platform.
 *
 * Ported 1:1 from `hadith/HadithSearchService.ets`.
 *
 * ## How search works (unchanged)
 *
 * There is no SQL full-text index. `routing/query_router.json` maps ~134 context
 * ids and ~136 topic ids to multilingual keyword lists. [routeQuery] lowercases
 * the query, replaces a fixed punctuation set with spaces, and takes every
 * context/topic whose *any* keyword is a substring of that cleaned query. The
 * matching documents (`contexts/<id>.json`, `topics/<id>.json`) are concatenated,
 * de-duplicated by `id` keeping the highest `importance_score`, sorted by that
 * score descending and truncated to 50 — exactly the original pipeline.
 *
 * ## Localization
 *
 * No localization helper is imported. [translate] resolves keys against the
 * bundled `i18n/<lang>.json` (a `[{name, value}]` array in v4.1.0, with a
 * defensive `{key: value}` object path) and otherwise derives a human label
 * from the key itself (`context_financial_stress` -> `Financial Stress`), which
 * is the original fallback. Callers that want a fully localized string should
 * prefer their own `L.get`-equivalent and use [translate] only as the fallback.
 *
 * ## Threading
 *
 * Every asset read is `suspend` on [Dispatchers.IO]. [routeQuery] and [translate]
 * are pure in-memory lookups and stay synchronous, as in the original, so they
 * can be called from `build()`.
 */
object HadithSearchService {

    private const val TAG = "SearchService"

    /** Guards [router], [catalog], [metadataCache], [isCacheBuilt] and [i18nCache]. */
    private val lock = Any()

    private var router: QueryRouter? = null
    private var catalog: Catalog? = null

    private val metadataCache = LinkedHashMap<String, HadithMetadata>()
    private var isCacheBuilt: Boolean = false
    private val i18nCache = HashMap<String, Map<String, String>>()

    /** `[.,/#!$%^&*;:{}=\-_`~()]`, the punctuation set the router strips. */
    private val PUNCTUATION = Regex("""[.,/#!${'$'}%^&*;:{}=\-_`~()]""")

    /** `\b\w`, used to title-case the derived fallback label. */
    private val WORD_START = Regex("""\b\w""")

    /** Maximum number of routed results returned by [search]. */
    private const val MAX_RESULTS = 50

    // ============================================================
    // Initialisation
    // ============================================================

    /**
     * Load `routing/query_router.json` once.
     *
     * @param ctx unused on Android — [AssetReader] resolves the application
     *   context itself; kept for a 1:1 call signature.
     */
    suspend fun init(ctx: Context): Unit = withContext(Dispatchers.IO) { initBlocking() }

    private fun initBlocking() {
        synchronized(lock) { if (router != null) return }

        try {
            val text = AssetReader.readText(RawPaths.QUERY_ROUTER)
                ?: throw IllegalStateException("missing ${RawPaths.QUERY_ROUTER}")
            val parsed = JSONObject(text)
            val contexts = parseKeywordMap(parsed.optJSONObject("contexts"))
            val topics = parseKeywordMap(parsed.optJSONObject("topics"))
            synchronized(lock) { router = QueryRouter(contexts = contexts, topics = topics) }
            AppLogger.info(TAG, "Query Router loaded successfully.")
        } catch (t: Throwable) {
            AppLogger.error(TAG, "Router load failed: ${t.message}")
        }
    }

    /**
     * Load the UI-language dictionary (v4.1.0 ships `[{name, value}]`).
     *
     * @param ctx unused on Android; kept for a 1:1 call signature.
     */
    suspend fun loadI18n(ctx: Context, lang: String): Unit = withContext(Dispatchers.IO) {
        synchronized(lock) { if (i18nCache.containsKey(lang)) return@withContext }
        try {
            val text = AssetReader.readText(RawPaths.i18n(lang))
                ?: throw IllegalStateException("missing ${RawPaths.i18n(lang)}")
            val record = parseI18n(text)
            synchronized(lock) { i18nCache[lang] = record }
            AppLogger.info(TAG, "i18n loaded for $lang (${record.size} entries)")
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "Failed to load i18n for $lang")
            synchronized(lock) { i18nCache[lang] = emptyMap() }
        }
    }

    /**
     * Open the translation overlay for [transLang] and warm the *UI* language
     * dictionary. Returns the database-open result, as the original does.
     */
    suspend fun setLanguage(ctx: Context, transLang: String, uiLang: String): Boolean {
        val dbSuccess = HadithDbHelper.openDatabase(ctx, transLang)
        if (dbSuccess) {
            // Load the UI language dictionary, NOT the translation language.
            loadI18n(ctx, uiLang)
        }
        return dbSuccess
    }


    /** Public catalog used by the Hadith home browse rows. */
    suspend fun getCatalog(ctx: Context): Catalog = withContext(Dispatchers.IO) {
        synchronized(lock) { catalog } ?: run {
            val text = AssetReader.readText(RawPaths.CATALOG)
                ?: throw IllegalStateException("missing ${RawPaths.CATALOG}")
            val parsed = JSONObject(text)
            val loaded = Catalog(
                contexts = parseStringArray(parsed.optJSONArray("contexts")),
                topics = parseStringArray(parsed.optJSONArray("topics")),
                collections = parsed.optJSONArray("collections")?.let(::parseStringArray)
            )
            synchronized(lock) { catalog = loaded }
            loaded
        }
    }

    /** References for one life-context or topic, in curated score order. */
    suspend fun getBrowseRefs(ctx: Context, type: String, id: String): List<HadithRef> =
        withContext(Dispatchers.IO) {
            val path = if (type == "context") RawPaths.context(id) else RawPaths.topic(id)
            val parsed = AssetReader.readJsonArray(path) ?: return@withContext emptyList()
            val out = ArrayList<HadithRef>(parsed.length())
            for (i in 0 until parsed.length()) {
                val obj = parsed.optJSONObject(i) ?: continue
                out.add(parseHadithRef(obj))
            }
            out.sortedByDescending { it.importance_score }
        }

    // ============================================================
    // Translation
    // ============================================================

    /**
     * Localized string for [key] in [lang], or a label derived from [key].
     *
     * Pure in-memory; safe to call from composition.
     */
    fun translate(key: String, lang: String): String {
        if (key.isEmpty()) return ""

        val dictionary = synchronized(lock) { i18nCache[lang] }
        if (dictionary != null) {
            val value = dictionary[key]
            if (!value.isNullOrEmpty()) return value
        }

        // Fallback: clean up the key
        // (e.g. "context_financial_stress" -> "Financial Stress").
        var raw = key
        if (raw.startsWith("context_")) raw = raw.removePrefix("context_")
        if (raw.startsWith("topic_")) raw = raw.removePrefix("topic_")
        if (raw.startsWith("collection_")) raw = raw.removePrefix("collection_")

        raw = raw.replace('_', ' ')
        return WORD_START.replace(raw) { it.value.uppercase() }
    }

    // ============================================================
    // Metadata cache
    // ============================================================

    /**
     * Index every context and topic document into [metadataCache].
     *
     * Idempotent; a missing catalogue is fatal in the original too (the read is
     * not guarded), so it surfaces as an exception here as well.
     *
     * @param ctx unused on Android; kept for a 1:1 call signature.
     */
    suspend fun buildMetadataCache(ctx: Context): Unit = withContext(Dispatchers.IO) {
        synchronized(lock) { if (isCacheBuilt) return@withContext }
        initBlocking()

        val currentCatalog = synchronized(lock) { catalog } ?: run {
            val text = AssetReader.readText(RawPaths.CATALOG)
                ?: throw IllegalStateException("missing ${RawPaths.CATALOG}")
            val parsed = JSONObject(text)
            val loaded = Catalog(
                contexts = parseStringArray(parsed.optJSONArray("contexts")),
                topics = parseStringArray(parsed.optJSONArray("topics")),
                collections = parsed.optJSONArray("collections")?.let(::parseStringArray)
            )
            synchronized(lock) { catalog = loaded }
            loaded
        }

        currentCatalog.contexts.forEach { loadRefFileIntoCache(RawPaths.context(it)) }
        currentCatalog.topics.forEach { loadRefFileIntoCache(RawPaths.topic(it)) }

        synchronized(lock) { isCacheBuilt = true }
        AppLogger.info(
            TAG,
            "Metadata cache built for ${synchronized(lock) { metadataCache.size }} hadiths."
        )
    }

    /** Section / contexts / topics of one hadith, or `null` when untagged. */
    suspend fun getMetadataForId(ctx: Context, id: String): HadithMetadata? {
        buildMetadataCache(ctx)
        return synchronized(lock) { metadataCache[id] }
    }

    private fun loadRefFileIntoCache(path: String) {
        val parsed = AssetReader.readJsonArray(path) ?: return
        for (i in 0 until parsed.length()) {
            val ref = parsed.optJSONObject(i) ?: continue // safety check
            val id = optString(ref, "id") ?: continue
            synchronized(lock) {
                if (!metadataCache.containsKey(id)) {
                    metadataCache[id] = HadithMetadata(
                        section = optString(ref, "section") ?: "",
                        life_contexts = parseStringArray(ref.optJSONArray("life_contexts")),
                        topics = parseStringArray(ref.optJSONArray("topics"))
                    )
                }
            }
        }
    }

    // ============================================================
    // Routing / search
    // ============================================================

    /**
     * Map a free-text query onto the bundled context and topic ids.
     *
     * Pure in-memory; returns an empty result before [init] has run.
     */
    fun routeQuery(query: String): RouteResult {
        val currentRouter = synchronized(lock) { router }
            ?: return RouteResult(contexts = emptyList(), topics = emptyList())

        val cleanQuery = query.lowercase().replace(PUNCTUATION, " ")

        val matchedContexts = ArrayList<String>()
        for ((contextId, keywords) in currentRouter.contexts) {
            for (keyword in keywords) {
                if (cleanQuery.contains(keyword.lowercase())) {
                    if (!matchedContexts.contains(contextId)) {
                        matchedContexts.add(contextId)
                    }
                    break
                }
            }
        }

        val matchedTopics = ArrayList<String>()
        for ((topicId, keywords) in currentRouter.topics) {
            for (keyword in keywords) {
                if (cleanQuery.contains(keyword.lowercase())) {
                    if (!matchedTopics.contains(topicId)) {
                        matchedTopics.add(topicId)
                    }
                    break
                }
            }
        }

        return RouteResult(contexts = matchedContexts, topics = matchedTopics)
    }

    /**
     * Keyword search: route the query, concatenate the matching documents,
     * de-duplicate by id keeping the highest score, sort by score descending
     * and return at most [MAX_RESULTS].
     *
     * @param ctx unused on Android; kept for a 1:1 call signature.
     */
    suspend fun search(ctx: Context, query: String): List<HadithRef> =
        withContext(Dispatchers.IO) {
            initBlocking()
            val routes = routeQuery(query)

            val refs = ArrayList<HadithRef>()

            for (contextId in routes.contexts) {
                val parsed = AssetReader.readJsonArray(RawPaths.context(contextId)) ?: continue
                for (i in 0 until parsed.length()) {
                    val obj = parsed.optJSONObject(i) ?: continue
                    refs.add(parseHadithRef(obj))
                }
            }

            for (topicId in routes.topics) {
                val parsed = AssetReader.readJsonArray(RawPaths.topic(topicId)) ?: continue
                for (i in 0 until parsed.length()) {
                    val obj = parsed.optJSONObject(i) ?: continue
                    refs.add(parseHadithRef(obj))
                }
            }

            val uniqueMap = LinkedHashMap<String, HadithRef>()
            for (ref in refs) {
                val current = uniqueMap[ref.id]
                if (current == null || ref.importance_score > current.importance_score) {
                    uniqueMap[ref.id] = ref
                }
            }

            uniqueMap.values
                .sortedByDescending { it.importance_score }
                .take(MAX_RESULTS)
        }

    /**
     * The curated `featured.json` list.
     *
     * @param ctx unused on Android; kept for a 1:1 call signature.
     */
    suspend fun getFeatured(ctx: Context): List<HadithRef> = withContext(Dispatchers.IO) {
        val parsed = AssetReader.readJsonArray(RawPaths.FEATURED) ?: return@withContext emptyList()
        val out = ArrayList<HadithRef>(parsed.length())
        for (i in 0 until parsed.length()) {
            val obj = parsed.optJSONObject(i) ?: continue
            out.add(parseHadithRef(obj))
        }
        out
    }

    // ============================================================
    // JSON helpers
    // ============================================================

    private fun parseHadithRef(obj: JSONObject): HadithRef = HadithRef(
        id = optString(obj, "id") ?: "",
        importance_score = if (obj.isNull("importance_score")) 0 else obj.optInt("importance_score", 0),
        section = optString(obj, "section"),
        life_contexts = parseStringArray(obj.optJSONArray("life_contexts")),
        topics = parseStringArray(obj.optJSONArray("topics"))
    )

    private fun parseKeywordMap(obj: JSONObject?): Map<String, List<String>> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, List<String>>(obj.length())
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            out[key] = parseStringArray(obj.optJSONArray(key))
        }
        return out
    }

    private fun parseStringArray(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val value = array.opt(i)
            if (value is String) out.add(value)
        }
        return out
    }

    /** `optString` that maps an explicit JSON `null` to `null` instead of `"null"`. */
    private fun optString(obj: JSONObject, key: String): String? =
        if (!obj.has(key) || obj.isNull(key)) null else obj.optString(key)

    /**
     * v4.1.0 ships `[{name, value}]`; a `{key: value}` object is accepted as a
     * defensive fallback for older bundles.
     */
    private fun parseI18n(text: String): Map<String, String> {
        val out = HashMap<String, String>()
        val array = runCatching { JSONArray(text) }.getOrNull()
        if (array != null) {
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                val name = entry.opt("name")
                val value = entry.opt("value")
                if (name is String && value is String) out[name] = value
            }
        } else {
            val asRecord = JSONObject(text)
            val keys = asRecord.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = asRecord.opt(key)
                if (value is String) out[key] = value
            }
        }
        return out
    }
}
