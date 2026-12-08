package com.siratcompanion.android.hadith

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.siratcompanion.android.bootstrap.BundleBootstrap
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.RawPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reader for the canonical `core.db`.
 *
 * Ported 1:1 from `hadith/HadithCoreDbHelper.ets`.
 *
 * Verified schema of the bundled `core.db` (the four tables this class needs;
 * the full schema is documented in the API notes):
 *
 * ```
 * hadiths(hadith_id TEXT PRIMARY KEY, collection TEXT NOT NULL,
 *         hadith_number TEXT NOT NULL, sanad_ar TEXT, matn_ar TEXT,
 *         sanad_normalized TEXT, sanad_confidence TEXT,
 *         grade_primary TEXT, grade_source TEXT)                      -- 36543 rows
 * hadith_narrators(hadith_id TEXT NOT NULL, position INTEGER NOT NULL,
 *                  narrator_id TEXT NOT NULL, link_verb_ar TEXT,
 *                  PRIMARY KEY(hadith_id, position))                  -- 217043 rows
 * narrators(narrator_id TEXT PRIMARY KEY, name_ar TEXT NOT NULL, name_en TEXT,
 *           generation TEXT, reliability TEXT, death_hijri INTEGER,
 *           notes TEXT, auto_derived INTEGER DEFAULT 1,
 *           occurrences INTEGER DEFAULT 0)                            -- 42183 rows
 * hadith_gradings(hadith_id TEXT NOT NULL, grade TEXT NOT NULL,
 *                 grader TEXT NOT NULL, source TEXT NOT NULL,
 *                 grade_type TEXT NOT NULL DEFAULT 'overall', note TEXT,
 *                 PRIMARY KEY(hadith_id, grader, grade_type))         -- 80685 rows
 * ```
 *
 * The connection is cached per process and guarded by [lock], mirroring the
 * original's `private static store`. All public functions are `suspend` and run
 * on [Dispatchers.IO].
 */
object HadithCoreDbHelper {

    private const val TAG = "HadithCoreDbHelper"

    private val lock = Any()

    private var store: SQLiteDatabase? = null

    /** Set once the bundled `core.db` has been materialised by [BundleBootstrap]. */
    private var extracted: Boolean = false

    /** `core/core.db` — the decompressed form of `RawPaths.CORE_DZ`. */
    private val coreDbRelative: String = RawPaths.CORE_DB

    // ---- SQL, copied verbatim from HadithCoreDbHelper.ets ----
    private const val SQL_SANAD_META =
        "SELECT sanad_ar, sanad_normalized, sanad_confidence FROM hadiths WHERE hadith_id = ?"

    private const val SQL_SANAD_STEPS =
        "SELECT hn.position, n.narrator_id, n.name_ar, n.name_en, " +
            "n.generation, n.reliability, n.death_hijri, n.auto_derived " +
            "FROM hadith_narrators hn JOIN narrators n ON n.narrator_id = hn.narrator_id " +
            "WHERE hn.hadith_id = ? ORDER BY hn.position"

    private const val SQL_GRADES =
        "SELECT grade, grader, source, grade_type, note " +
            "FROM hadith_gradings WHERE hadith_id = ? " +
            "ORDER BY CASE grade " +
            "  WHEN 'sahih' THEN 1 WHEN 'hasan' THEN 2 " +
            "  WHEN 'daif' THEN 3 WHEN 'mawdu' THEN 4 ELSE 5 END"

    /** Open `core.db` read-only. Idempotent for the life of the process. */
    suspend fun open(context: Context): Boolean = withContext(Dispatchers.IO) {
        ensureCoreDb(context)
        openBlocking(context)
    }

    private fun openBlocking(context: Context): Boolean {
        synchronized(lock) {
            val existing = store
            if (existing != null && existing.isOpen) return true
        }
        val file = BundleBootstrap.dbFile(context, coreDbRelative)
        if (!BundleBootstrap.isValidDb(file)) {
            AppLogger.error(TAG, "open failed: database unavailable")
            return false
        }
        return try {
            val database = SQLiteDatabase.openDatabase(
                file.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            synchronized(lock) { store = database }
            true
        } catch (t: Throwable) {
            AppLogger.error(TAG, "open failed: ${t.message}")
            synchronized(lock) { store = null }
            false
        }
    }

    /** [BundleBootstrap] owns extraction/versioning of the canonical database. */
    private suspend fun ensureCoreDb(context: Context) {
        synchronized(lock) { if (extracted) return }
        val file = BundleBootstrap.dbFile(context, coreDbRelative)
        if (!BundleBootstrap.isValidDb(file)) {
            BundleBootstrap.extractAll(context)
        }
        if (BundleBootstrap.isValidDb(file)) {
            synchronized(lock) { extracted = true }
        }
    }

    private fun databaseOrNull(): SQLiteDatabase? = synchronized(lock) { store }

    /**
     * The chain of narration for a hadith, or `null` when `core.db` is
     * unavailable.
     *
     * A hadith with no sanad in `core.db` yields
     * `Sanad(null, null, "none", [])` — the original hides the block entirely
     * for `confidence == 'none'`.
     */
    suspend fun getSanad(context: Context, hadithId: String): Sanad? =
        withContext(Dispatchers.IO) {
            ensureCoreDb(context)
            getSanadBlocking(context, hadithId)
        }

    private fun getSanadBlocking(context: Context, hadithId: String): Sanad? {
        if (!openBlocking(context)) return null
        val database = databaseOrNull() ?: return null

        // Normalize the id before querying.
        val canonicalId = normalizeId(hadithId)

        return try {
            var arabic: String? = null
            var normalized: String? = null
            var confidence: String = "none"

            database.rawQuery(SQL_SANAD_META, arrayOf(canonicalId)).use { c ->
                if (c.moveToFirst()) {
                    arabic = c.getString(0)
                    normalized = c.getString(1)
                    confidence = c.getString(2) ?: "none"
                }
            }

            // Hide the sanad entirely when confidence = 'none'.
            if (confidence == "none") {
                return Sanad(
                    arabic = null,
                    normalized = null,
                    confidence = "none",
                    steps = emptyList()
                )
            }

            val steps = ArrayList<SanadStep>()
            database.rawQuery(SQL_SANAD_STEPS, arrayOf(canonicalId)).use { c ->
                while (c.moveToNext()) {
                    val deathHijri = c.getLong(6)
                    steps.add(
                        SanadStep(
                            position = c.getInt(0),
                            narrator_id = c.getString(1) ?: "",
                            name_ar = c.getString(2) ?: "",
                            name_en = c.getString(3),
                            generation = c.getString(4),
                            reliability = c.getString(5),
                            death_hijri = if (deathHijri > 0) deathHijri.toInt() else null,
                            auto_derived = c.getInt(7)
                        )
                    )
                }
            }

            Sanad(
                arabic = arabic,
                normalized = normalized,
                confidence = confidence,
                steps = steps
            )
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "getSanad($hadithId): ${t.message}")
            null
        }
    }

    /**
     * Every grading recorded for a hadith, strongest first
     * (`sahih`, `hasan`, `daif`, `mawdu`, then anything else).
     */
    suspend fun getGrades(context: Context, hadithId: String): List<HadithGrading> =
        withContext(Dispatchers.IO) {
            ensureCoreDb(context)
            getGradesBlocking(context, hadithId)
        }

    private fun getGradesBlocking(context: Context, hadithId: String): List<HadithGrading> {
        if (!openBlocking(context)) return emptyList()
        val database = databaseOrNull() ?: return emptyList()

        val canonicalId = normalizeId(hadithId)

        return try {
            val out = ArrayList<HadithGrading>()
            database.rawQuery(SQL_GRADES, arrayOf(canonicalId)).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        HadithGrading(
                            grade = c.getString(0) ?: "",
                            grader = c.getString(1) ?: "",
                            source = c.getString(2) ?: "",
                            gradeType = c.getString(3) ?: "overall",
                            note = c.getString(4)
                        )
                    )
                }
            }
            out
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "getGrades($hadithId): ${t.message}")
            emptyList()
        }
    }

    /**
     * Normalizes an id from a language overlay (`eng-bukhari:1`, `urd-bukh:1`)
     * into the canonical form `core.db` uses (`bukhari:1`).
     */
    private fun normalizeId(rawId: String): String {
        var baseId = rawId
        // Strip the language prefix (e.g. "eng-", "urd-", "ara-").
        if (baseId.contains('-')) {
            baseId = baseId.substring(baseId.indexOf('-') + 1)
        }
        // Expand the collection alias.
        val parts = baseId.split(":")
        if (parts.size == 2) {
            val col = parts[0].lowercase()
            val num = parts[1]
            when (col) {
                "bukh" -> return "bukhari:$num"
                "musl" -> return "muslim:$num"
                "abud" -> return "abudawud:$num"
                "tirm" -> return "tirmidhi:$num"
                "nasa" -> return "nasai:$num"
                "ibnm" -> return "ibnmajah:$num"
                "mali" -> return "malik:$num"
            }
        }
        return baseId
    }
}
