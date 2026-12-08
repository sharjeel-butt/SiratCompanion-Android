package com.siratcompanion.android.mosques

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.siratcompanion.android.bootstrap.BundleBootstrap
import com.siratcompanion.android.core.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Connection manager for the downloaded per-country mosque databases.
 *
 * Ported 1:1 from `mosques/MosqueDbHelper.ets`.
 *
 * ## Path
 *
 * The HarmonyOS build pointed relationalStore at `customDir: 'mosques'` inside
 * `context.databaseDir/rdb`, i.e. `rdb/mosques/<CC>.db`. On Android that is
 * [BundleBootstrap.rootDir] + `mosques/<CC>.db` — the same relative location, so
 * [MosqueService.downloadPack] and this helper agree on where a cached pack
 * lives without either of them knowing about the other.
 *
 * ## Corruption threshold
 *
 * A cached file smaller than [MIN_VALID_BYTES] (10 KiB) is treated as truncated:
 * it is deleted together with its `-wal`/`-shm` siblings and reported as "not
 * downloaded", so the next visit re-offers the download. This is the same
 * threshold and the same cleanup the original performs.
 *
 * ## Connection reuse
 *
 * One connection per country per process, guarded by [lock]. Public entry points
 * are `suspend` on [Dispatchers.IO] except [getStore], which hands the live
 * handle to [MosqueService.searchNearby] (mirroring the original `getStore()`).
 */
object MosqueDbHelper {

    private const val TAG = "MosqueDbHelper"

    /** Below this the downloaded file is considered corrupt (original: `10240`). */
    private const val MIN_VALID_BYTES = 10_240L

    /** Sub-directory of [BundleBootstrap.rootDir] holding the downloaded packs. */
    private const val MOSQUES_DIR = "mosques"

    private val lock = Any()

    private var store: SQLiteDatabase? = null
    private var currentCountry: String = ""

    /** `filesDir/rdb/mosques/<CC>.db`. */
    fun dbFile(context: Context, countryCode: String): File =
        File(File(BundleBootstrap.rootDir(context), MOSQUES_DIR), "$countryCode.db")

    /** Open `<CC>.db` read-only; `false` when it is missing or unreadable. */
    suspend fun openDatabase(context: Context, countryCode: String): Boolean =
        withContext(Dispatchers.IO) { openDatabaseBlocking(context, countryCode) }

    private fun openDatabaseBlocking(context: Context, countryCode: String): Boolean {
        synchronized(lock) {
            val existing = store
            if (existing != null && existing.isOpen && currentCountry == countryCode) return true
        }
        closeDatabase()

        return try {
            val file = dbFile(context, countryCode)
            if (!file.exists()) {
                AppLogger.warn(TAG, "Cannot open ${countryCode}.db: file missing")
                return false
            }
            val database = SQLiteDatabase.openDatabase(
                file.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY // Prevents SQLite from modifying the download.
            )
            synchronized(lock) {
                store = database
                currentCountry = countryCode
            }
            true
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "Failed to open ${countryCode}.db: ${t.message}")
            synchronized(lock) {
                store = null
                currentCountry = ""
            }
            false
        }
    }

    /** Close the current country database, if any. */
    fun closeDatabase() {
        synchronized(lock) {
            val existing = store
            store = null
            currentCountry = ""
            existing?.let { runCatching { it.close() } }
        }
    }

    /** The live handle, or `null`. Used by [MosqueService.searchNearby]. */
    fun getStore(): SQLiteDatabase? = synchronized(lock) { store }

    /**
     * `true` when a usable pack for [countryCode] is cached.
     *
     * Side effect (as in the original): a file below the corruption threshold is
     * deleted, along with its `-wal`/`-shm` siblings.
     */
    suspend fun isDownloaded(context: Context, countryCode: String): Boolean =
        withContext(Dispatchers.IO) { isDownloadedBlocking(context, countryCode) }

    private fun isDownloadedBlocking(context: Context, countryCode: String): Boolean {
        val path = dbFile(context, countryCode)
        return try {
            if (!path.exists()) return false

            if (path.length() < MIN_VALID_BYTES) {
                AppLogger.warn(
                    TAG,
                    "${countryCode}.db is corrupted (${path.length()} bytes). Deleting."
                )
                runCatching { path.delete() }
                runCatching { File("${path.absolutePath}-wal").delete() }
                runCatching { File("${path.absolutePath}-shm").delete() }
                return false
            }
            true
        } catch (t: Throwable) {
            false
        }
    }
}
