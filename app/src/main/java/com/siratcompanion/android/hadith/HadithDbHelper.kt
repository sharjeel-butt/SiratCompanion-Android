package com.siratcompanion.android.hadith

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.siratcompanion.android.bootstrap.BundleBootstrap
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AssetReader
import com.siratcompanion.android.core.RawPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Reader for the per-language Hadith translation databases.
 *
 * Ported 1:1 from `hadith/HadithDbHelper.ets`.
 *
 * ## Architecture (unchanged)
 *
 * `core.db` is canonical: it holds every hadith's Arabic text, its sanad and its
 * gradings. Each `database/<lang>/hadith.db` is a *translation overlay* keyed by
 * the same ids (`bukhari:1`, `abudawud:5082`, …) with a `hadiths` table of
 * `(hadith_id, collection, hadith_number, text)`. Arabic is itself just the
 * `ar` overlay. This class owns one overlay at a time — the language is part of
 * the connection identity, exactly like the original's `currentLang`.
 *
 * ## What changed, and why
 *
 * The HarmonyOS version re-implemented the whole gzip-extract-validate-commit
 * dance inline (`zlib` GZip stream, `*.extracttmp`, version keys). On Android
 * that already exists as [BundleBootstrap.ensureHadithDb], is version-gated per
 * language via `StorageKeys.HADITH_DB_VERSION_PREFIX`, and is atomic — so this
 * class just asks for a usable file and opens it read-only. The original's
 * private `readBundledVersion()` / `versionKeyFor()` therefore have no Kotlin
 * counterpart; no behaviour is lost, only relocated.
 *
 * ## Schema discovery
 *
 * `discoverSchema()` still probes `PRAGMA table_info(hadiths)` for the `id` /
 * `hadith_id` and `text` / `arabic_text` / `raw_text` spellings, so an older
 * bundle keeps working. Every bundled database today answers `hadith_id` +
 * `text`.
 *
 * ## Localization
 *
 * No localization helper is imported. [getBilingualById] needs a *localized
 * collection label*, so it takes a `localize` lambda (the HarmonyOS code calls
 * `L.get(key, uiLang)`); the default returns the language-neutral key, which
 * makes the helper fall back to the capitalised collection code — exactly what
 * the original does when the key is missing.
 *
 * ## Concurrency
 *
 * Exactly one overlay is open at a time, keyed by the active language — the same
 * shape as the original's single `store` + `currentLang` pair. Access is guarded
 * by [lock]; every public entry point is `suspend` and runs on
 * [Dispatchers.IO]. [closeDatabase] is deliberately not `suspend` (it only
 * releases a handle) so lifecycle code can call it from `onDestroy`.
 */
object HadithDbHelper {

    private const val TAG = "HadithDbHelper"

    /** Guards [store], [currentLang] and the metadata caches. */
    private val lock = Any()

    private var store: SQLiteDatabase? = null
    private var currentLang: String = ""

    private var sectionAliases: Map<String, String>? = null
    private val localizedSectionsMap = HashMap<String, Map<String, String>>()

    // Dynamic schema variables (see discoverSchema()).
    private var idCol: String = "hadith_id"
    private var textCol: String = "text"

    private const val TABLE = "hadiths"

    // ============================================================
    // DB open
    // ============================================================

    /**
     * Open `database/<lang>/hadith.db` read-only, mapping its schema and loading
     * the section metadata for [lang].
     *
     * Returns `false` (and leaves no open handle) when the bundle extraction
     * fails or the file cannot be opened — the original threw/returned `false`
     * in the same situations.
     */
    suspend fun openDatabase(context: Context, lang: String): Boolean =
        withContext(Dispatchers.IO) { openDatabaseBlocking(context, lang) }

    private fun openDatabaseBlocking(context: Context, lang: String): Boolean {
        synchronized(lock) {
            val existing = store
            if (existing != null && existing.isOpen && currentLang == lang) return true
        }
        closeDatabase()

        return try {
            val file = BundleBootstrap.ensureHadithDb(context, lang)
            if (file == null) {
                AppLogger.error(TAG, "Failed to open $lang db: database unavailable")
                return false
            }
            val database = SQLiteDatabase.openDatabase(
                file.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            synchronized(lock) {
                store = database
                currentLang = lang
            }
            discoverSchema()
            loadMetadata(lang)
            AppLogger.info(TAG, "Opened $lang.db")
            true
        } catch (t: Throwable) {
            AppLogger.error(TAG, "Failed to open $lang db: ${t.message}")
            synchronized(lock) {
                store = null
                currentLang = ""
            }
            false
        }
    }

    /** Close the current overlay, if any. */
    fun closeDatabase() {
        synchronized(lock) {
            val existing = store
            store = null
            currentLang = ""
            existing?.let { runCatching { it.close() } }
        }
    }

    private fun databaseOrNull(): SQLiteDatabase? = synchronized(lock) { store }

    // ============================================================
    // Reads
    // ============================================================

    /** One raw overlay row by id, or `null`. */
    suspend fun getById(id: String): HadithDbRecord? =
        withContext(Dispatchers.IO) { getByIdBlocking(id) }

    private fun getByIdBlocking(id: String): HadithDbRecord? {
        val database = databaseOrNull() ?: return null
        return try {
            database.rawQuery(
                "SELECT ${recordColumns()} FROM $TABLE WHERE $idCol = ?",
                arrayOf(id)
            ).use { c -> if (c.moveToFirst()) readRecord(c) else null }
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * The Arabic text from the `ar` overlay joined with the [transLang] overlay,
     * the hadith number, and a localized collection label.
     *
     * The original tries several id spellings per language (`ara-bukhari:1`,
     * `urd-bukh:1`, `bukhari:1`, …) because the overlays have historically used
     * different prefixes/aliases for the same hadith. That variant search is
     * preserved verbatim in [getIdVariants].
     *
     * @param localize injected translation lookup, `(key, lang) -> label`. The
     *   default returns the key unchanged, which yields the capitalised
     *   collection code — the same fallback the original uses.
     */
    suspend fun getBilingualById(
        ctx: Context,
        id: String,
        transLang: String,
        uiLang: String,
        localize: (key: String, lang: String) -> String = { key, _ -> key }
    ): BilingualHadith? = withContext(Dispatchers.IO) {
        getBilingualByIdBlocking(ctx, id, transLang, uiLang, localize)
    }

    private fun getBilingualByIdBlocking(
        ctx: Context,
        id: String,
        transLang: String,
        uiLang: String,
        localize: (key: String, lang: String) -> String
    ): BilingualHadith? {
        return try {
            val transVariants = getIdVariants(id, transLang)
            val arVariants = getIdVariants(id, "ar")

            // 1. Fetch the translation.
            var transRecord: HadithDbRecord? = null
            if (transLang != "ar") {
                openDatabaseBlocking(ctx, transLang)
                for (variant in transVariants) {
                    transRecord = getByIdBlocking(variant)
                    if (transRecord != null) break
                }
            }

            // 2. Fetch the Arabic.
            var arRecord: HadithDbRecord? = null
            openDatabaseBlocking(ctx, "ar")
            for (variant in arVariants) {
                arRecord = getByIdBlocking(variant)
                if (arRecord != null) break
            }

            if (arRecord == null && transRecord == null) return null

            val metaSource =
                if (transLang != "ar" && transRecord != null) transRecord else arRecord

            val rawCollection: String = metaSource?.collection ?: ""
            var baseCol = rawCollection.lowercase()

            if (baseCol.contains('-')) {
                baseCol = baseCol.substring(baseCol.indexOf('-') + 1)
            }

            baseCol = expandCollectionAlias("$baseCol:1").split(":")[0]

            val locKey = "collection_$baseCol"
            val translated = localize(locKey, uiLang)

            val localizedCollection: String = if (translated != locKey) {
                translated
            } else {
                baseCol.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase() else ch.toString()
                }
            }

            BilingualHadith(
                id = id,
                collection = localizedCollection,
                section = "",
                section_localized = "",
                hadith_number = metaSource?.hadith_number ?: "",
                arabic_text = arRecord?.text ?: "",
                translated_text = if (transLang != "ar" && transRecord != null) transRecord.text else "",
                translated_language = transLang
            )
        } catch (t: Throwable) {
            AppLogger.error(TAG, "getBilingualById failed: ${t.message}")
            null
        }
    }

    /**
     * A page of overlay rows whose `collection` contains [collectionId]
     * (`LIKE %id%`, so `bukhari` also matches `urd-bukhari`).
     *
     * No `ORDER BY` — same as the original predicate query, which paged in
     * rowid order.
     */
    suspend fun getByCollection(
        collectionId: String,
        limit: Int,
        offset: Int
    ): List<HadithDbRecord> = withContext(Dispatchers.IO) {
        val database = databaseOrNull() ?: return@withContext emptyList()
        try {
            database.rawQuery(
                "SELECT ${recordColumns()} FROM $TABLE WHERE collection LIKE ? " +
                    "LIMIT $limit OFFSET $offset",
                arrayOf("%$collectionId%")
            ).use { c -> readRecords(c) }
        } catch (t: Throwable) {
            AppLogger.error(TAG, "getByCollection failed: ${t.message}")
            emptyList()
        }
    }

    /** The first [limit] overlay rows — the reader's "featured" filler. */
    suspend fun getAnyFeatured(limit: Int): List<HadithDbRecord> =
        withContext(Dispatchers.IO) {
            val database = databaseOrNull() ?: return@withContext emptyList()
            try {
                database.rawQuery(
                    "SELECT ${recordColumns()} FROM $TABLE LIMIT $limit",
                    null
                ).use { c -> readRecords(c) }
            } catch (t: Throwable) {
                emptyList()
            }
        }

    /** Full-text-ish search over the overlay's text column (`LIKE %query%`). */
    suspend fun searchByText(query: String, limit: Int = 100): List<HadithDbRecord> =
        withContext(Dispatchers.IO) {
            val database = databaseOrNull() ?: return@withContext emptyList()
            try {
                database.rawQuery(
                    "SELECT ${recordColumns()} FROM $TABLE WHERE $textCol LIKE ? LIMIT $limit",
                    arrayOf("%$query%")
                ).use { c -> readRecords(c) }
            } catch (t: Throwable) {
                emptyList()
            }
        }

    /** Row count for a collection, using the same `LIKE` matching as above. */
    suspend fun getCollectionCount(collectionId: String): Long =
        withContext(Dispatchers.IO) {
            val database = databaseOrNull() ?: return@withContext 0L
            try {
                database.rawQuery(
                    "SELECT COUNT(*) FROM $TABLE WHERE collection LIKE ?",
                    arrayOf("%$collectionId%")
                ).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
            } catch (t: Throwable) {
                AppLogger.warn(TAG, "Count failed for $collectionId: ${t.message}")
                0L
            }
        }

    // ============================================================
    // Section metadata
    // ============================================================

    /**
     * Map a raw section label from a database onto its localized label.
     *
     * Two-step, exactly like the original: `section_aliases_v2.json` collapses
     * the many spellings ("The Book of Faith", "The Book On Faith", …) onto one
     * canonical key, then `metadata/<lang>_sections.json` translates it. Falls
     * back to [rawSection] unchanged.
     */
    fun translateSection(rawSection: String, lang: String): String {
        if (rawSection.isEmpty()) return ""

        var canonical = rawSection
        val aliases = sectionAliases
        if (aliases != null) {
            val mapped = aliases[rawSection]
            if (mapped != null) canonical = mapped
        }

        val localizedSections = localizedSectionsMap[lang]
        if (localizedSections != null) {
            val localized = localizedSections[canonical]
            if (localized != null) return localized
        }

        return rawSection
    }

    // ============================================================
    // Internals
    // ============================================================

    private fun recordColumns(): String = "$idCol, collection, hadith_number, $textCol"

    private fun readRecord(cursor: Cursor): HadithDbRecord = HadithDbRecord(
        hadith_id = cursor.getString(0) ?: "",
        collection = cursor.getString(1) ?: "",
        hadith_number = cursor.getString(2) ?: "",
        text = cursor.getString(3) ?: ""
    )

    private fun readRecords(cursor: Cursor): List<HadithDbRecord> {
        val out = ArrayList<HadithDbRecord>(cursor.count.coerceAtLeast(0))
        while (cursor.moveToNext()) out.add(readRecord(cursor))
        return out
    }

    /**
     * Dynamically find whether the DB uses `id` or `hadith_id`, and
     * `text` / `arabic_text` / `raw_text`.
     */
    private fun discoverSchema() {
        val database = databaseOrNull() ?: return
        try {
            database.rawQuery("PRAGMA table_info($TABLE)", null).use { c ->
                while (c.moveToNext()) {
                    when (val columnName = c.getString(1)) {
                        "id", "hadith_id" -> idCol = columnName
                        "text", "arabic_text", "raw_text" -> textCol = columnName
                    }
                }
            }
            AppLogger.info(TAG, "Schema mapped: idCol=$idCol, textCol=$textCol")
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "Schema discovery failed, using defaults.")
        }
    }

    /**
     * Load `section_aliases_v2.json` (once per process) and the per-language
     * section map (once per language).
     *
     * The HarmonyOS build fell back to `metadata/master_sections.json` when the
     * per-language file could not be read *and* the language is not `en` — that
     * includes a missing file and a malformed one.
     */
    private fun loadMetadata(lang: String) {
        try {
            if (sectionAliases == null) {
                val text = AssetReader.readText(RawPaths.SECTION_ALIASES)
                if (text != null) sectionAliases = parseStringMap(JSONObject(text))
            }

            if (!localizedSectionsMap.containsKey(lang)) {
                try {
                    val text = AssetReader.readText(RawPaths.langSections(lang))
                        ?: throw IllegalStateException("missing ${RawPaths.langSections(lang)}")
                    localizedSectionsMap[lang] = parseStringMap(JSONObject(text))
                } catch (t: Throwable) {
                    if (lang != "en") {
                        val masterText = AssetReader.readText(RawPaths.MASTER_SECTIONS)
                            ?: throw IllegalStateException(
                                "missing ${RawPaths.MASTER_SECTIONS}"
                            )
                        localizedSectionsMap[lang] = parseStringMap(JSONObject(masterText))
                    }
                }
            }
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "Metadata load failed for $lang: ${t.message}")
        }
    }

    private fun parseStringMap(obj: JSONObject): Map<String, String> {
        val out = HashMap<String, String>(obj.length())
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (obj.isNull(key)) continue
            out[key] = obj.optString(key, "")
        }
        return out
    }

    /** `bukh:1` -> `bukhari:1`, and the rest of the legacy aliases. */
    private fun expandCollectionAlias(baseId: String): String {
        val parts = baseId.split(":")
        if (parts.size != 2) return baseId
        val col = parts[0].lowercase()
        val num = parts[1]
        return when (col) {
            "bukh" -> "bukhari:$num"
            "musl" -> "muslim:$num"
            "abud" -> "abudawud:$num"
            "tirm" -> "tirmidhi:$num"
            "nasa" -> "nasai:$num"
            "ibnm" -> "ibnmajah:$num"
            "mali" -> "malik:$num"
            else -> baseId
        }
    }

    /**
     * Every id spelling that could denote [rawId] in the overlay for [lang]:
     * the raw id, the language-prefix-stripped id, the alias-expanded id, and
     * the same two with the language prefix re-applied (`ara-`, `urd-`, `eng-`,
     * `ben-`, `tur-`, `ind-`).
     */
    private fun getIdVariants(rawId: String, lang: String): List<String> {
        val variants = ArrayList<String>(6)
        variants.add(rawId)

        var baseId = rawId
        if (rawId.contains('-')) {
            baseId = rawId.substring(rawId.indexOf('-') + 1)
        }
        if (baseId != rawId) {
            variants.add(baseId)
        }

        val expandedId = expandCollectionAlias(baseId)
        if (expandedId != baseId) {
            variants.add(expandedId)
        }

        val prefix = when (lang) {
            "ar" -> "ara-"
            "ur" -> "urd-"
            "en" -> "eng-"
            "bn" -> "ben-"
            "tr" -> "tur-"
            "id" -> "ind-"
            else -> ""
        }

        if (prefix.isNotEmpty()) {
            if (!rawId.startsWith(prefix)) {
                variants.add(prefix + baseId)
            }
            if (!expandedId.startsWith(prefix) && expandedId != baseId) {
                variants.add(prefix + expandedId)
            }
        }

        return variants
    }
}
