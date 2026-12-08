package com.siratcompanion.android.bootstrap

import android.content.Context
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.RawPaths
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.GZIPInputStream

/**
 * Eager extraction of the bundled canonical databases.
 *
 * Ported from `bootstrap/BundleBootstrap.ets`. Behaviour is intentionally
 * identical:
 *
 *  - version-gated: the bundled `VERSION` file is compared with the value
 *    persisted at last extraction;
 *  - size-gated: an existing database smaller than [MIN_VALID_BYTES] is
 *    treated as corrupt and re-extracted;
 *  - atomic: extract to `*.extracttmp`, validate the SQLite header, then
 *    rename, so a failed run never destroys a working database;
 *  - non-fatal: a failure leaves any existing database in place and is only
 *    logged.
 *
 * Per-language hadith databases stay lazy — they are extracted by
 * [ensureHadithDb] the first time the Hadith section opens.
 */
object BundleBootstrap {

    private const val MIN_VALID_BYTES = 10_240L
    private const val SQLITE_HEADER = "SQLite format 3"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Completion signal for callers that need the databases to exist.
     *
     * Extraction runs on a background thread at process start; a screen that
     * opens immediately (Home, Quran, Hadith) would otherwise race it and see
     * "database not found" as an empty result. Content loaders await [awaitReady]
     * instead of failing silently on the first frame.
     */
    private val readyState = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** `true` once core.db and quran.db have been materialised (or failed once). */
    val isReady: kotlinx.coroutines.flow.StateFlow<Boolean> get() = readyState

    /** Suspends until extraction has been attempted, or [timeoutMs] elapses. */
    suspend fun awaitReady(timeoutMs: Long = 20_000L): Boolean {
        if (readyState.value) return true
        return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            readyState.first { it }
            true
        } ?: false
    }

    @Volatile
    private var extractJob: kotlinx.coroutines.Job? = null

    /** Directory holding extracted databases, mirroring `databaseDir/rdb`. */
    fun rootDir(context: Context): File = File(context.filesDir, "rdb").apply { mkdirs() }

    fun dbFile(context: Context, relative: String): File = File(rootDir(context), relative)

    /** Fire-and-forget extraction of core.db and quran.db. */
    fun extractAllAsync(context: Context) {
        if (extractJob?.isActive == true) return
        extractJob = scope.launch { extractAll(context.applicationContext) }
    }

    suspend fun extractAll(context: Context) = withContext(Dispatchers.IO) {
        try {
            extractCoreAndQuran(context)
        } finally {
            // Signal even on failure: a screen must render its empty state rather
            // than wait forever for a database that will never appear.
            readyState.value = true
        }
    }

    private fun extractCoreAndQuran(context: Context) {
        extractIfNeeded(context, RawPaths.CORE_DZ, RawPaths.CORE_DB, StorageKeys.CORE_DB_VERSION, RawPaths.CORE_VERSION)
        extractIfNeeded(context, RawPaths.QURAN_DZ, RawPaths.QURAN_DB, StorageKeys.QURAN_DB_VERSION, RawPaths.QURAN_VERSION)
        extractRenderingIfNeeded(context)
    }


    /**
     * Materialise the regional Quran rendering database. Android packaging may
     * expose a .gz asset either as the original gzip stream or as an already
     * expanded SQLite stream, so both forms are accepted and validated.
     */
    private fun extractRenderingIfNeeded(context: Context) {
        val target = dbFile(context, RawPaths.QURAN_RENDERING_DB)
        if (isValidDb(target)) return
        val dir = target.parentFile?.apply { mkdirs() }
        val tmp = File(dir, target.name + ".extracttmp")
        try {
            tmp.delete()
            context.assets.open(RawPaths.QURAN_RENDERING_DZ).use { raw ->
                val buffered = java.io.BufferedInputStream(raw, BUFFER_SIZE)
                buffered.mark(16)
                val first = buffered.read()
                val second = buffered.read()
                buffered.reset()
                val input: java.io.InputStream = if (first == 0x1f && second == 0x8b) {
                    GZIPInputStream(buffered, BUFFER_SIZE)
                } else {
                    buffered
                }
                input.use { source ->
                    FileOutputStream(tmp).use { out ->
                        source.copyTo(out, BUFFER_SIZE)
                        out.flush()
                        out.fd.sync()
                    }
                }
            }
            if (tmp.length() <= MIN_VALID_BYTES || !hasSqliteHeader(tmp)) {
                throw IOException("Invalid quran rendering database")
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            if (!isValidDb(target)) throw IOException("Rendering database replacement failed validation")
            AppLogger.info("BundleBootstrap", "Extracted ${RawPaths.QURAN_RENDERING_DB}")
        } catch (t: Throwable) {
            AppLogger.warn("BundleBootstrap", "Rendering DB extraction failed: ${t.message}")
            tmp.delete()
        }
    }

    /** Lazy per-language hadith database. Returns the file or null on failure. */
    fun ensureHadithDb(context: Context, lang: String): File? {
        val rel = RawPaths.hadithDbRelative(lang)
        val key = StorageKeys.HADITH_DB_VERSION_PREFIX + lang
        extractIfNeeded(context, RawPaths.hadithDb(lang), rel, key, RawPaths.DATABASE_VERSION)
        val file = dbFile(context, rel)
        return if (isValidDb(file)) file else null
    }

    private fun readBundledVersion(context: Context, versionAsset: String): String =
        runCatching {
            context.assets.open(versionAsset).bufferedReader().use { it.readText().trim() }
        }.getOrDefault("").ifEmpty { "0" }

    private fun extractIfNeeded(
        context: Context,
        assetPath: String,
        targetRelative: String,
        versionKey: String,
        versionAsset: String
    ) {
        val bundledVersion = readBundledVersion(context, versionAsset)
        val storedVersion = PreferencesHelper.getString(versionKey, "0")

        val target = dbFile(context, targetRelative)
        val dir = target.parentFile?.apply { mkdirs() }
        val tmp = File(dir, target.name + ".extracttmp")

        val hasValidExisting = isValidDb(target)
        val versionMatches = storedVersion == bundledVersion
        if (hasValidExisting && versionMatches) return

        AppLogger.info("BundleBootstrap", "Extracting $targetRelative (v$storedVersion -> v$bundledVersion)")

        try {
            tmp.delete()
            context.assets.open(assetPath).use { input ->
                GZIPInputStream(input, BUFFER_SIZE).use { gz ->
                    FileOutputStream(tmp).use { out ->
                        val buf = ByteArray(BUFFER_SIZE)
                        var read: Int
                        while (gz.read(buf).also { read = it } > 0) {
                            out.write(buf, 0, read)
                        }
                        out.flush()
                        out.fd.sync()
                    }
                }
            }

            if (tmp.length() <= MIN_VALID_BYTES) {
                throw IOException("Decompressed db too small: ${tmp.length()} bytes")
            }
            if (!hasSqliteHeader(tmp)) {
                throw IOException("Invalid SQLite header")
            }

            // Keep the last known-good database until replacement is validated.
            val backup = File(dir, target.name + ".replacebak")
            backup.delete()
            if (hasValidExisting && !target.renameTo(backup)) {
                throw IOException("Cannot stage existing ${target.name}")
            }
            try {
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = false)
                    tmp.delete()
                }
                if (!isValidDb(target)) throw IOException("Replacement failed validation")
                backup.delete()
            } catch (replaceError: Throwable) {
                target.delete()
                if (backup.exists() && !backup.renameTo(target)) {
                    AppLogger.error("BundleBootstrap", "Could not restore ${target.name}")
                }
                throw replaceError
            }

            PreferencesHelper.setString(versionKey, bundledVersion)
            PreferencesHelper.flushNow()
            AppLogger.info("BundleBootstrap", "Extracted $targetRelative at v$bundledVersion")
        } catch (t: Throwable) {
            AppLogger.warn("BundleBootstrap", "Extraction failed for $targetRelative: ${t.message}")
            tmp.delete()
            if (!hasValidExisting) {
                AppLogger.warn("BundleBootstrap", "No usable $targetRelative available")
            } else {
                AppLogger.info("BundleBootstrap", "Using existing $targetRelative (v$storedVersion)")
            }
        }
    }

    private fun hasSqliteHeader(file: File): Boolean = runCatching {
        file.inputStream().use { input ->
            val header = ByteArray(15)
            if (input.read(header) != header.size) return@use false
            String(header, Charsets.US_ASCII) == SQLITE_HEADER
        }
    }.getOrDefault(false)

    fun isValidDb(file: File): Boolean =
        file.exists() && file.length() > MIN_VALID_BYTES && runCatching {
            java.io.RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(15)
                raf.readFully(header)
                String(header, Charsets.US_ASCII) == SQLITE_HEADER
            }
        }.getOrDefault(false)

    private const val BUFFER_SIZE = 131_072
}
