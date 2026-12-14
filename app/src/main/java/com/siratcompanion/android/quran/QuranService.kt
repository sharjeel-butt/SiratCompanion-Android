package com.siratcompanion.android.quran

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.siratcompanion.android.bootstrap.BundleBootstrap
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AssetReader
import com.siratcompanion.android.core.RawPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Offline Qur'an reader.
 *
 * Ported 1:1 from `quran/QuranService.ets`.
 *
 * ## Database
 *
 * The HarmonyOS build opened the pre-built `quran.db` read-only through
 * `@ohos.data.relationalStore` (`customDir: 'quran'`, `isReadOnly: true`). Here
 * the same file is materialised by [BundleBootstrap] at `filesDir/rdb/quran/quran.db`
 * and opened with [SQLiteDatabase.OPEN_READONLY] — the correct port of a
 * read-only, pre-populated SQLite file, and it keeps SQLite from ever trying to
 * create a journal next to it.
 *
 * Verified schema of the bundled `quran.db`:
 *
 * ```
 * surahs(number INTEGER PRIMARY KEY, name_arabic TEXT NOT NULL,
 *        name_transliteration TEXT, revelation_place TEXT, ayah_count INTEGER NOT NULL)   -- 114 rows
 * verses(surah_number INTEGER, ayah_number INTEGER, arabic TEXT NOT NULL,
 *        PRIMARY KEY(surah_number, ayah_number))                                          -- 6236 rows
 * translations(surah_number INTEGER, ayah_number INTEGER, lang TEXT NOT NULL, text TEXT,
 *        PRIMARY KEY(surah_number, ayah_number, lang))                                    -- 37416 rows
 * ```
 *
 * `translations.lang` holds exactly `bn, en, id, tr, ur, zh` (6 x 6236), which is
 * why [TRANSLATION_LANGS] is the hard-coded list the original uses.
 *
 * ## One connection per process
 *
 * The single connection is cached in [db] and every access is guarded by [lock],
 * mirroring the original's `private static db`. All public functions are
 * `suspend` and run on [Dispatchers.IO].
 *
 * ## Localization
 *
 * Nothing in this class needs a translated label. Recitation names/notes come
 * from the per-language JSON documents; surah names come from `quran.db`
 * (`name_arabic` / `name_transliteration`), never from a localization helper.
 */
object QuranService {

    private const val TAG = "QuranService"

    /** Guards [db], [cachedSurahs], [cachedLang] and [surahCache]. */
    private val lock = Any()

    private var db: SQLiteDatabase? = null
    private var renderingDb: SQLiteDatabase? = null

    private var cachedSurahs: List<CompleteSurah> = emptyList()
    private var cachedLang: String = ""
    private val surahCache: MutableMap<SurahCacheKey, CompleteSurah> = HashMap()

    /** Set once the bundled `quran.db` has been materialised by [BundleBootstrap]. */
    private var extracted: Boolean = false

    /** `quran/quran.db` — the decompressed form of `RawPaths.QURAN_DZ`. */
    private val quranDbRelative: String = RawPaths.QURAN_DB
    private val renderingDbRelative: String = RawPaths.QURAN_RENDERING_DB

    /** Translation languages present in `quran.db`; `ar` lives in `verses.arabic`. */
    private val TRANSLATION_LANGS = listOf("en", "ur", "tr", "bn", "id", "zh")

    // ---- SQL, copied verbatim from QuranService.ets ----
    private const val SQL_SURAHS =
        "SELECT number, name_arabic, name_transliteration, revelation_place, ayah_count " +
            "FROM surahs ORDER BY number"
    private const val SQL_SURAH_BY_NUMBER =
        "SELECT number, name_arabic, name_transliteration, revelation_place, ayah_count " +
            "FROM surahs WHERE number = ?"
    private const val SQL_VERSES_BY_SURAH =
        "SELECT ayah_number, arabic FROM verses WHERE surah_number = ? ORDER BY ayah_number"
    private const val SQL_TRANSLATIONS_BY_SURAH =
        "SELECT ayah_number, text FROM translations WHERE surah_number = ? AND lang = ?"

    // ============================================================
    // DB open
    // ============================================================

    /**
     * Open `quran.db` read-only. Returns `true` when the connection is usable.
     *
     * Idempotent: the connection is reused for the life of the process.
     */
    suspend fun openDatabase(context: Context): Boolean = withContext(Dispatchers.IO) {
        ensureQuranDb(context)
        openDatabaseBlocking(context)
    }

    private fun openDatabaseBlocking(context: Context): Boolean {
        synchronized(lock) {
            val existing = db
            if (existing != null && existing.isOpen) return true
        }
        val file = BundleBootstrap.dbFile(context, quranDbRelative)
        if (!BundleBootstrap.isValidDb(file)) {
            AppLogger.error(TAG, "Failed to open quran.db: database unavailable")
            return false
        }
        return try {
            val opened = SQLiteDatabase.openDatabase(
                file.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            synchronized(lock) { db = opened }
            true
        } catch (t: Throwable) {
            AppLogger.error(TAG, "Failed to open quran.db: ${t.message}")
            synchronized(lock) { db = null }
            false
        }
    }

    /**
     * The HarmonyOS build shipped `quran.db.gz` and let relationalStore read it
     * from `customDir: 'quran'`. Here [BundleBootstrap] owns decompression and
     * versioning; this makes sure it has run exactly once per process.
     */
    private suspend fun ensureQuranDb(context: Context) {
        synchronized(lock) { if (extracted) return }
        val file = BundleBootstrap.dbFile(context, quranDbRelative)
        if (!BundleBootstrap.isValidDb(file)) {
            // Idempotent + version-gated; a no-op once the startup extraction ran.
            BundleBootstrap.extractAll(context)
        }
        if (BundleBootstrap.isValidDb(file)) {
            synchronized(lock) { extracted = true }
        }
    }

    private fun databaseOrNull(): SQLiteDatabase? = synchronized(lock) { db }

    fun invalidateReaderCache() = synchronized(lock) {
        surahCache.clear()
        cachedSurahs = emptyList()
        cachedLang = ""
    }

    private fun normalizeRenderingScript(script: String): String =
        if (script == "indopak" || script == "indopak_nastaleeq") "indopak_nastaleeq" else "uthmani"

    private fun selectedRenderingScript(): String =
        normalizeRenderingScript(com.siratcompanion.android.core.AppState.quranScript)

    private fun openRenderingDatabaseBlocking(context: Context): Boolean {
        synchronized(lock) {
            val existing = renderingDb
            if (existing != null && existing.isOpen) return true
        }
        val file = BundleBootstrap.dbFile(context, renderingDbRelative)
        if (!BundleBootstrap.isValidDb(file)) return false
        return try {
            val opened = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            synchronized(lock) { renderingDb = opened }
            true
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "Rendering DB unavailable; using quran.db Arabic: ${t.message}")
            synchronized(lock) { renderingDb = null }
            false
        }
    }

    /** HarmonyOS parity: replace base Arabic with the selected script text. */
    private fun applyRenderingScript(context: Context, surahId: Int, verseMap: MutableMap<Int, Verse>, scriptId: String) {
        if (!openRenderingDatabaseBlocking(context)) {
            AppLogger.warn(TAG, "QuranScriptDiag rendering-db unavailable surah=$surahId script=$scriptId")
            return
        }
        val database = synchronized(lock) { renderingDb } ?: return
        try {
            var renderedCount = 0
            var firstRendered = ""
            database.rawQuery(
                "SELECT ayah_number, text FROM verse_scripts WHERE surah_number = ? AND script_id = ? ORDER BY ayah_number",
                arrayOf(surahId.toString(), scriptId)
            ).use { c ->
                while (c.moveToNext()) {
                    val ayahNumber = c.getInt(0)
                    val verse = verseMap[ayahNumber]
                    val rendered = if (c.isNull(1)) "" else c.getString(1)

                    if (verse != null && rendered.isNotEmpty()) {
                        if (firstRendered.isEmpty()) firstRendered = rendered.take(120)
                        renderedCount++
                        verseMap[ayahNumber] = verse.copy(arabic = rendered)
                    }
                }
            }
            AppLogger.info(TAG, "QuranScriptDiag rendering-result surah=$surahId script=$scriptId count=$renderedCount firstVerse=$firstRendered")
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "QuranScriptDiag rendering-lookup FAILED surah=$surahId script=$scriptId error=${t.javaClass.simpleName}:${t.message}")
        }
    }

    // ============================================================
    // Metadata-only surah list (fast)
    // ============================================================

    /**
     * The 114 surahs, metadata only, ordered by `number`.
     *
     * The result is memoised per [lang] exactly like the original `cachedLang`
     * guard — note that [lang] does not actually affect this query (surah names
     * are Arabic + transliteration only); it participates in the cache key
     * because the HarmonyOS callers pass a language on every visit.
     */
    suspend fun loadSurahs(context: Context, lang: String): List<CompleteSurah> =
        withContext(Dispatchers.IO) {
            ensureQuranDb(context)
            loadSurahsBlocking(context, lang)
        }

    private fun loadSurahsBlocking(context: Context, lang: String): List<CompleteSurah> {
        synchronized(lock) {
            if (cachedSurahs.isNotEmpty() && cachedLang == lang) return cachedSurahs
        }
        if (!openDatabaseBlocking(context)) return emptyList()
        val database = databaseOrNull() ?: return emptyList()

        return try {
            val surahs = ArrayList<CompleteSurah>(114)
            database.rawQuery(SQL_SURAHS, null).use { c ->
                while (c.moveToNext()) {
                    surahs.add(
                        CompleteSurah(
                            id = c.getInt(0),
                            nameArabic = c.getString(1) ?: "",
                            nameTransliteration = c.getString(2) ?: "",
                            revelationPlace = c.getString(3) ?: "",
                            ayahCount = c.getInt(4)
                        )
                    )
                }
            }
            synchronized(lock) {
                cachedSurahs = surahs
                cachedLang = lang
            }
            surahs
        } catch (t: Throwable) {
            AppLogger.error(TAG, "loadSurahs failed: ${t.message}")
            emptyList()
        }
    }

    // ============================================================
    // Single surah with full verses
    // ============================================================

    /**
     * One surah with its verses and all six translations, or `null` when the
     * surah does not exist or the database is unavailable.
     *
     * Only surahs whose verse list is already populated are served from cache
     * (`cached.verses.isNotEmpty()`), matching the original.
     */
    suspend fun loadSurah(context: Context, surahId: Int, lang: String): CompleteSurah? =
        withContext(Dispatchers.IO) {
            ensureQuranDb(context)
            loadSurahBlocking(context, surahId, lang)
        }

    private fun loadSurahBlocking(context: Context, surahId: Int, lang: String): CompleteSurah? {
          val rawScript = com.siratcompanion.android.core.AppState.quranScript
          val script = QuranScript.fromStorage(rawScript)
          val scriptId = script.storageValue
          val cacheKey = SurahCacheKey(surahId, script)
          AppLogger.info(TAG, "QuranScriptDiag load-surah surah=$surahId rawScript=$rawScript normalizedScript=$scriptId cacheKey=$cacheKey")
          synchronized(lock) {
              val cached = surahCache[cacheKey]
              if (cached != null && cached.verses.isNotEmpty()) {
                  AppLogger.info(TAG, "QuranScriptDiag cache-hit key=$cacheKey firstVerse=${cached.verses.firstOrNull()?.arabic?.take(80)}")
                  return cached
              }
          }
        if (!openDatabaseBlocking(context)) return null
        val database = databaseOrNull() ?: return null

        return try {
            var meta: CompleteSurah? = null
            database.rawQuery(SQL_SURAH_BY_NUMBER, arrayOf(surahId.toString())).use { c ->
                if (c.moveToFirst()) {
                    meta = CompleteSurah(
                        id = c.getInt(0),
                        nameArabic = c.getString(1) ?: "",
                        nameTransliteration = c.getString(2) ?: "",
                        revelationPlace = c.getString(3) ?: "",
                        ayahCount = c.getInt(4)
                    )
                }
            }
            val surah = meta ?: return null

            val verseMap = LinkedHashMap<Int, Verse>()
            database.rawQuery(SQL_VERSES_BY_SURAH, arrayOf(surahId.toString())).use { c ->
                while (c.moveToNext()) {
                    val ayah = c.getInt(0)
                    verseMap[ayah] = Verse(
                        ayah = ayah,
                        arabic = c.getString(1) ?: ""
                    )
                }
            }

            // Translations — skip 'ar' (Arabic lives in verses.arabic).
            for (translationLang in TRANSLATION_LANGS) {
                database.rawQuery(
                    SQL_TRANSLATIONS_BY_SURAH,
                    arrayOf(surahId.toString(), translationLang)
                ).use { c ->
                    while (c.moveToNext()) {
                        val ayah = c.getInt(0)
                        val text = c.getString(1) ?: ""
                        verseMap[ayah]?.translations?.put(translationLang, text)
                    }
                }
            }

            applyRenderingScript(context, surahId, verseMap, scriptId)
            surah.verses = verseMap.values.sortedBy { it.ayah }.toMutableList()
            synchronized(lock) { surahCache[cacheKey] = surah }
            surah
        } catch (t: Throwable) {
            AppLogger.error(TAG, "loadSurah($surahId) failed: ${t.message}")
            null
        }
    }

    // ============================================================
    // Recommended recitations
    // ============================================================

    /**
     * Recitation tasks that fit "now": the hour of day, Friday, and the titles
     * of the user's upcoming custom events select the active occasions.
     *
     * @param showAll when `true` the occasion filter is skipped entirely (the
     *   original's `NEW PARAMETER`); group de-duplication still applies.
     */
    suspend fun getRecommendedRecitations(
        context: Context,
        lang: String,
        isFriday: Boolean,
        customEvents: List<UpcomingCustomEvent>,
        showAll: Boolean = false
    ): List<RecitationTask> = withContext(Dispatchers.IO) {
        ensureQuranDb(context)
        getRecommendedRecitationsBlocking(context, lang, isFriday, customEvents, showAll)
    }

    private fun getRecommendedRecitationsBlocking(
        context: Context,
        lang: String,
        isFriday: Boolean,
        customEvents: List<UpcomingCustomEvent>,
        showAll: Boolean
    ): List<RecitationTask> {
        return try {
            val rawJson = AssetReader.readJsonArray(RawPaths.QURAN_RECITATIONS_RAW)
                ?: throw IllegalStateException("Missing ${RawPaths.QURAN_RECITATIONS_RAW}")
            val rawTasks = ArrayList<RawRecitationTask>(rawJson.length())
            for (i in 0 until rawJson.length()) {
                val obj = rawJson.optJSONObject(i) ?: continue
                rawTasks.add(parseRawRecitationTask(obj))
            }

            val englishLoc = parseLocalizedMap(
                AssetReader.readJsonObject(RawPaths.quranRecitations("en"))
                    ?: throw IllegalStateException("Missing ${RawPaths.quranRecitations("en")}")
            )

            val targetLoc: Map<String, LocalizedRecitationInfo> = if (lang == "en") {
                englishLoc
            } else {
                // Missing/broken language file degrades to {} — the merge below
                // then falls back to English per task, exactly as the original.
                try {
                    parseLocalizedMap(
                        AssetReader.readJsonObject(RawPaths.quranRecitations(lang))
                            ?: JSONObject()
                    )
                } catch (t: Throwable) {
                    emptyMap()
                }
            }

            val activeOccasions = ArrayList<String>()
            activeOccasions.add("general_virtue")

            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            if (hour in 4..11) {
                activeOccasions.add("morning_evening")
                activeOccasions.add("fajr_prayer")
                activeOccasions.add("fajr_sunnah")
            }
            if (hour in 12..15) {
                activeOccasions.add("dhuhr_prayer")
            }
            if (hour in 16..18) {
                activeOccasions.add("maghrib_prayer")
            }
            if (hour >= 19 || hour < 4) {
                activeOccasions.add("bedtime")
                activeOccasions.add("night")
                activeOccasions.add("witr_prayer")
            }

            if (isFriday) {
                activeOccasions.add("friday")
                activeOccasions.add("friday_fajr")
                activeOccasions.add("friday_prayer")
                activeOccasions.add("friday_sermon")
            }

            for (customEvent in customEvents) {
                val title = customEvent.title.lowercase()
                if (title.contains("sick") || title.contains("illness")) {
                    activeOccasions.add("illness_ruqyah")
                }
                if (title.contains("protect") || title.contains("safe")) {
                    activeOccasions.add("home_protection")
                    activeOccasions.add("protection_dajjal")
                }
                if (title.contains("eid")) {
                    activeOccasions.add("eid_prayer")
                }
            }

            val results = ArrayList<RecitationTask>()
            val seenGroups = HashSet<String>()
            val allSurahs = loadSurahsBlocking(context, lang)

            for (task in rawTasks) {
                // If showAll is true, the occasion filter is skipped.
                if (!showAll && !activeOccasions.contains(task.occasion)) continue

                val groupId = task.groupId
                if (groupId != null) {
                    if (seenGroups.contains(groupId)) continue
                    seenGroups.add(groupId)
                }

                val trans = targetLoc[task.id] ?: englishLoc[task.id]
                val surah = allSurahs.firstOrNull { it.id == task.surahNumber }

                results.add(
                    RecitationTask(
                        id = task.id,
                        contentType = task.contentType,
                        surahNumber = task.surahNumber,
                        startVerse = task.startVerse,
                        endVerse = task.endVerse,
                        occasion = task.occasion,
                        recitationContext = task.recitationContext,
                        repeatCount = task.repeatCount,
                        authenticity = task.authenticity,
                        reference = task.reference,
                        groupId = task.groupId,
                        rakAh = task.rakAh,
                        evidence = task.evidence,
                        verseSelections = task.verseSelections,

                        name = trans?.name ?: "Surah ${task.surahNumber}",
                        notes = trans?.notes ?: (task.notes ?: ""),
                        localizedReference = trans?.reference ?: task.reference,

                        surahNameTransliteration =
                        surah?.nameTransliteration ?: "Surah ${task.surahNumber}",
                        surahNameArabic = surah?.nameArabic ?: ""
                    )
                )
            }

            results
        } catch (t: Throwable) {
            AppLogger.error(TAG, "Failed to get recommendations: ${t.message}")
            emptyList()
        }
    }

    /** Snapshot of the cached surah list (empty before the first load). */
    fun getCachedSurahs(): List<CompleteSurah> = synchronized(lock) { cachedSurahs }

    // ============================================================
    // JSON helpers
    // ============================================================

    private fun parseRawRecitationTask(obj: JSONObject): RawRecitationTask {
        val notes = obj.optString("notes", "")
        return RawRecitationTask(
            id = obj.optString("id", ""),
            contentType = obj.optString("contentType", RawRecitationTask.CONTENT_TYPE_SURAH),
            surahNumber = obj.optInt("surahNumber", 0),
            startVerse = optNullableInt(obj, "startVerse"),
            endVerse = optNullableInt(obj, "endVerse"),
            occasion = obj.optString("occasion", ""),
            recitationContext = obj.optString("recitationContext", ""),
            repeatCount = obj.optInt("repeatCount", 1),
            authenticity = obj.optString("authenticity", ""),
            reference = obj.optString("reference", ""),
            evidence = parseEvidence(obj.optJSONArray("evidence")),
            groupId = obj.optString("groupId", "").ifEmpty { null },
            rakAh = optNullableInt(obj, "rakAh"),
            verseSelections = parseVerseSelections(obj.optJSONArray("verseSelections")),
            notes = notes.ifEmpty { null }
        )
    }

    private fun optNullableInt(obj: JSONObject, key: String): Int? =
        if (!obj.has(key) || obj.isNull(key)) null else obj.optInt(key, 0)

    private fun parseEvidence(array: JSONArray?): List<EvidenceItem> {
        if (array == null) return emptyList()
        val out = ArrayList<EvidenceItem>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            out.add(
                EvidenceItem(
                    collection = obj.optString("collection", ""),
                    hadithNumber = obj.optString("hadithNumber", ""),
                    grade = obj.optString("grade", ""),
                    evidenceType = obj.optString("evidenceType", ""),
                    grader = obj.optString("grader", "").ifEmpty { null },
                    note = obj.optString("note", "").ifEmpty { null }
                )
            )
        }
        return out
    }

    private fun parseVerseSelections(array: JSONArray?): List<VerseSelection> {
        if (array == null) return emptyList()
        val out = ArrayList<VerseSelection>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            out.add(
                VerseSelection(
                    surahNumber = obj.optInt("surahNumber", 0),
                    startVerse = obj.optInt("startVerse", 0),
                    endVerse = obj.optInt("endVerse", 0)
                )
            )
        }
        return out
    }

    /**
     * `recitations_<lang>.json` is an object keyed by recitation id. The
     * `evidence`/`authenticity` members carried inside each entry are ignored —
     * the raw document is authoritative for those.
     */
    private fun parseLocalizedMap(obj: JSONObject): Map<String, LocalizedRecitationInfo> {
        val out = HashMap<String, LocalizedRecitationInfo>(obj.length())
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val entry = obj.optJSONObject(key) ?: continue
            out[key] = LocalizedRecitationInfo(
                name = entry.optString("name", ""),
                notes = entry.optString("notes", ""),
                reference = entry.optString("reference", "")
            )
        }
        return out
    }
}
