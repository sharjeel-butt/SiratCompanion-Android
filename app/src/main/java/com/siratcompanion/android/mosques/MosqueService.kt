package com.siratcompanion.android.mosques

import android.content.Context
import com.siratcompanion.android.bootstrap.BundleBootstrap
import com.siratcompanion.android.core.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.cancellation.CancellationException

/**
 * Offline mosque finder: on-demand per-country pack download plus a
 * distance-bounded lookup over the local file and the user's own entries.
 *
 * Ported 1:1 from `mosques/MosqueService.ets`.
 *
 * ## Download contract (faithful)
 *
 * 1. Ensure `filesDir/rdb/mosques/` exists (the original's corrected path).
 * 2. Delete, in order: the **legacy mis-placed** `filesDir/mosques/<CC>.db`
 *    (written by builds that omitted the `rdb/` segment), then `<CC>.db`, then
 *    its `-wal` and `-shm` siblings. Leaving a stale WAL next to a freshly
 *    downloaded file is what corrupted packs in the field.
 * 3. `GET <CDN_BASE_URL><CC>.db`, streamed to disk.
 * 4. Accept only HTTP 200.
 * 5. Reject a file smaller than [MIN_VALID_BYTES] (10 KiB) and delete it.
 * 6. Reject a file whose first 16 bytes are not exactly `"SQLite format 3\0"`,
 *    and delete it **plus** any `-wal`/`-shm` that appeared while it was open.
 * 7. On any exception, delete the partial file.
 *
 * ## Progress and cancellation
 *
 * The HarmonyOS original reported neither. Both are added without changing the
 * happy path: [downloadPack] takes an optional `onProgress` callback (invoked on
 * [Dispatchers.IO], throttled to one call per [PROGRESS_STEP_BYTES] and once at
 * completion) and honours coroutine cancellation — `ensureActive()` is checked
 * per chunk, and a cancelled download deletes its partial file before rethrowing
 * [CancellationException], so a cancelled download can never leave a truncated
 * pack behind. `expectedSize` (dead in the original signature) supplies the
 * progress total when the server sends no `Content-Length`.
 *
 * ## Networking
 *
 * `java.net.HttpURLConnection` — no OkHttp. Everything runs on [Dispatchers.IO];
 * `INTERNET` permission is the app manifest's responsibility.
 */
object MosqueService {

    private const val TAG = "MosqueService"

    private const val CDN_BASE_URL =
        "https://cdn.jsdelivr.net/gh/sharjeel-butt/SiratCompanion-Android@main/mosques-data/"

    /** Below this a downloaded pack is considered corrupt (original: `10240`). */
    private const val MIN_VALID_BYTES = 10_240L

    private const val MOSQUES_DIR = "mosques"

    /** First 16 bytes of every SQLite 3 database. */
    private const val SQLITE_HEADER = "SQLite format 3\u0000"

    private const val CONNECT_TIMEOUT_MS = 60_000
    private const val READ_TIMEOUT_MS = 60_000
    private const val BUFFER_SIZE = 64 * 1024
    private const val PROGRESS_STEP_BYTES = 256L * 1024L

    // Copied from the relationalStore predicate query in MosqueService.ets:
    //   between('lat', …) AND between('lng', …)
    private const val SQL_NEARBY =
        "SELECT id, osm_id, name, name_ar, name_ur, name_tr, name_id, name_bn, name_zh, " +
            "lat, lng, city_name, address, phone, website FROM mosques " +
            "WHERE lat BETWEEN ? AND ? AND lng BETWEEN ? AND ?"

    // ============================================================
    // Manifest
    // ============================================================

    /** `mosques-data/manifest.json`, or `null` on any network/parse failure. */
    suspend fun fetchManifest(context: Context): ManifestData? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val conn = openConnection("${CDN_BASE_URL}manifest.json")
            connection = conn
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                AppLogger.error(TAG, "Manifest fetch failed: HTTP $code")
                return@withContext null
            }
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseManifest(text)
        } catch (t: Throwable) {
            AppLogger.error(TAG, "Manifest fetch failed: ${t.message}")
            null
        } finally {
            connection?.disconnect()
        }
    }

    // ============================================================
    // Download
    // ============================================================

    /**
     * Download and validate `<CC>.db`.
     *
     * @param expectedSize size advertised by the manifest; used for progress
     *   totals only (the original accepted it and never read it).
     * @param onProgress called on the IO dispatcher with
     *   `(bytesWritten, totalBytes)`; `totalBytes` is `0` when unknown.
     * @return `true` only when the file is present, large enough and carries a
     *   valid SQLite header.
     */
    suspend fun downloadPack(
        context: Context,
        countryCode: String,
        expectedSize: Long,
        onProgress: ((bytesRead: Long, totalBytes: Long) -> Unit)? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val directory = File(BundleBootstrap.rootDir(context), MOSQUES_DIR).apply { mkdirs() }
        val file = File(directory, "$countryCode.db")

        // 1 + 2. Correct directory already exists; clean every stale copy.
        cleanStaleFiles(context, countryCode, file)

        val jobContext = currentCoroutineContext()
        var connection: HttpURLConnection? = null

        try {
            // 3. Download.
            val conn = openConnection("${CDN_BASE_URL}$countryCode.db")
            connection = conn
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                AppLogger.error(TAG, "Download failed for $countryCode.db: HTTP $code")
                return@withContext false
            }

            val declaredLength = conn.contentLengthLong
            val totalBytes = when {
                declaredLength > 0 -> declaredLength
                expectedSize > 0 -> expectedSize
                else -> 0L
            }

            FileOutputStream(file).use { out ->
                conn.inputStream.use { input ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var bytesRead = 0L
                    var lastReported = 0L
                    while (true) {
                        jobContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        bytesRead += read
                        if (onProgress != null) {
                            val finished = totalBytes > 0 && bytesRead >= totalBytes
                            val stepped = bytesRead - lastReported >= PROGRESS_STEP_BYTES
                            if (finished || stepped) {
                                lastReported = bytesRead
                                runCatching { onProgress(bytesRead, totalBytes) }
                            }
                        }
                    }
                    out.flush()
                }
            }

            // 4a. Validate size.
            val size = file.length()
            if (size < MIN_VALID_BYTES) {
                AppLogger.error(TAG, "File too small ($size bytes). Deleting.")
                runCatching { file.delete() }
                return@withContext false
            }

            // 4b. Validate the SQLite header.
            if (!hasValidHeader(file)) {
                AppLogger.error(TAG, "Invalid SQLite header in $countryCode.db. Deleting.")
                deleteWithSidecars(file)
                return@withContext false
            }

            AppLogger.info(TAG, "Successfully downloaded and verified $countryCode.db")
            true
        } catch (cancellation: CancellationException) {
            deleteWithSidecars(file)
            throw cancellation
        } catch (t: Throwable) {
            AppLogger.error(TAG, "Download exception: ${t.message}")
            deleteWithSidecars(file)
            false
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * The legacy, mis-placed path: `databaseDir/mosques/<CC>.db`, i.e. the
     * `mosques/` directory *beside* `rdb/` rather than inside it.
     */
    private fun legacyDbFile(context: Context, countryCode: String): File =
        File(File(context.filesDir, MOSQUES_DIR), "$countryCode.db")

    private fun cleanStaleFiles(context: Context, countryCode: String, file: File) {
        runCatching { legacyDbFile(context, countryCode).delete() }
        runCatching { file.delete() }
        runCatching { File("${file.absolutePath}-wal").delete() }
        runCatching { File("${file.absolutePath}-shm").delete() }
    }

    private fun deleteWithSidecars(file: File) {
        runCatching { file.delete() }
        runCatching { File("${file.absolutePath}-wal").delete() }
        runCatching { File("${file.absolutePath}-shm").delete() }
    }

    /** `true` when the file starts with the 16-byte SQLite 3 magic. */
    private fun hasValidHeader(file: File): Boolean = try {
        file.inputStream().use { input ->
            val header = ByteArray(16)
            var read = 0
            while (read < header.size) {
                val chunk = input.read(header, read, header.size - read)
                if (chunk <= 0) break
                read += chunk
            }
            read == header.size && String(header, Charsets.US_ASCII) == SQLITE_HEADER
        }
    } catch (t: Throwable) {
        AppLogger.error(TAG, "Header read failed for ${file.name}: ${t.message}")
        false
    }

    private fun openConnection(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
        }

    // ============================================================
    // Lookup
    // ============================================================

    /**
     * Everything within [radiusKm] of the user, custom entries included,
     * nearest first.
     *
     * The bounding box is the original's flat-earth approximation
     * (`radiusKm / 111.0` for latitude, corrected by `cos(lat)` for longitude);
     * the true distance filter is then applied per row with [haversineKm].
     */
    suspend fun searchNearby(
        context: Context,
        countryCode: String,
        userLat: Double,
        userLng: Double,
        radiusKm: Double = 15.0
    ): List<MosqueModel> = withContext(Dispatchers.IO) {
        val results = ArrayList<MosqueModel>()

        // 1. Custom (user-added) mosques.
        val customMosques = MosqueStorage.load()
        for (custom in customMosques) {
            custom.distanceKm = haversineKm(userLat, userLng, custom.lat, custom.lng)
            if (custom.distanceKm <= radiusKm) {
                results.add(custom)
            }
        }

        // 2. OSM mosques — only when the pack is downloaded.
        if (MosqueDbHelper.isDownloaded(context, countryCode)) {
            if (MosqueDbHelper.openDatabase(context, countryCode)) {
                val store = MosqueDbHelper.getStore()
                if (store != null) {
                    try {
                        val latDelta = radiusKm / 111.0
                        val lngDelta = radiusKm / (111.0 * Math.cos(userLat * Math.PI / 180))

                        store.rawQuery(
                            SQL_NEARBY,
                            arrayOf(
                                (userLat - latDelta).toString(),
                                (userLat + latDelta).toString(),
                                (userLng - lngDelta).toString(),
                                (userLng + lngDelta).toString()
                            )
                        ).use { c ->
                            while (c.moveToNext()) {
                                val lat = c.getDouble(9)
                                val lng = c.getDouble(10)
                                results.add(
                                    MosqueModel(
                                        id = c.getLong(0),
                                        osmId = c.getString(1) ?: "",
                                        name = c.getString(2) ?: "",
                                        nameAr = c.getString(3) ?: "",
                                        nameUr = c.getString(4) ?: "",
                                        nameTr = c.getString(5) ?: "",
                                        nameId = c.getString(6) ?: "",
                                        nameBn = c.getString(7) ?: "",
                                        nameZh = c.getString(8) ?: "",
                                        lat = lat,
                                        lng = lng,
                                        cityName = c.getString(11) ?: "",
                                        address = c.getString(12) ?: "",
                                        phone = c.getString(13) ?: "",
                                        website = c.getString(14) ?: "",
                                        distanceKm = haversineKm(userLat, userLng, lat, lng),
                                        isCustom = false
                                    )
                                )
                            }
                        }
                    } catch (t: Throwable) {
                        AppLogger.error(TAG, "Query failed: ${t.message}")
                    }
                }
            }
        }

        // 3. Sort the combined list nearest first.
        results.sortedBy { it.distanceKm }
    }

    /**
     * The best name for [mosque] in [lang], falling back to its default name.
     *
     * Pure; no localization helper involved.
     */
    fun getLocalizedName(mosque: MosqueModel, lang: String): String {
        val localized = when (lang) {
            "ar" -> mosque.nameAr
            "ur" -> mosque.nameUr
            "tr" -> mosque.nameTr
            "id" -> mosque.nameId
            "bn" -> mosque.nameBn
            "zh" -> mosque.nameZh
            else -> ""
        }
        return if (localized.trim().isNotEmpty()) localized else mosque.name
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = (lat2 - lat1) * Math.PI / 180
        val dLon = (lon2 - lon1) * Math.PI / 180
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(lat1 * Math.PI / 180) * Math.cos(lat2 * Math.PI / 180) *
            Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return r * c
    }

    // ============================================================
    // Manifest parsing
    // ============================================================

    private fun parseManifest(text: String): ManifestData? {
        val root = JSONObject(text)
        val countriesObj = root.optJSONObject("countries")
        val countries = LinkedHashMap<String, ManifestCountryItem>()
        if (countriesObj != null) {
            val keys = countriesObj.keys()
            while (keys.hasNext()) {
                val code = keys.next()
                val item = countriesObj.optJSONObject(code) ?: continue
                countries[code] = ManifestCountryItem(
                    country = optString(item, "country") ?: "",
                    country_code = optString(item, "country_code") ?: "",
                    db = optString(item, "db") ?: "",
                    records = item.optLong("records", 0L),
                    size_bytes = item.optLong("size_bytes", 0L),
                    size_mb = item.optDouble("size_mb", 0.0),
                    dataset_version = optString(item, "dataset_version") ?: "",
                    schema_version = optString(item, "schema_version") ?: "",
                    generated_at = optString(item, "generated_at") ?: "",
                    checksum = optString(item, "checksum") ?: ""
                )
            }
        }
        return ManifestData(
            version = root.optInt("version", 0),
            schema_version = root.optInt("schema_version", 0),
            generated_at = optString(root, "generated_at") ?: "",
            total_records = root.optLong("total_records", 0L),
            country_count = root.optInt("country_count", 0),
            countries = countries
        )
    }

    /** `optString` that maps an explicit JSON `null` to `null` instead of `"null"`. */
    private fun optString(obj: JSONObject, key: String): String? =
        if (!obj.has(key) || obj.isNull(key)) null else obj.optString(key)
}
