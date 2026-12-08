package com.siratcompanion.android.location

import android.content.Context
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AssetReader
import com.siratcompanion.android.core.RawPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

/**
 * Daylight-saving rule attached to a city or country-box row.
 *
 * Ported 1:1 from `location/OfflineCityLookup.ets`. The [value] strings are the exact
 * literals stored in `locations/offline-cities.json` and in any exported backup, so
 * they must never be renamed. ArkTS string enums are represented as a Kotlin enum
 * carrying its wire value plus [fromValue].
 */
enum class DstRule(val value: String) {
    NONE("NONE"),
    US("US"),
    EU("EU"),
    AU("AU"),
    NZ("NZ"),
    EGYPT("EGYPT"),
    MOROCCO("MOROCCO"),
    PALESTINE("PALESTINE"),
    CHILE("CHILE"),
    LORD_HOWE("LORD_HOWE");

    companion object {
        /** Case-sensitive parse of the persisted value; unknown / missing → [NONE]. */
        fun fromValue(value: String?): DstRule =
            DstRule.entries.firstOrNull { it.value == value } ?: NONE
    }
}

/**
 * One row of `locations/offline-cities.json`.
 *
 * Field names and JSON keys match the ArkTS `City` interface exactly.
 * `standardOffsetMinutes` stays a [Double] because ArkTS `number` was a double and
 * fractional zones (e.g. +330, +345 for India / Nepal) must survive untouched.
 */
data class City(
    val name: String,
    val countryCode: String,
    val timezoneId: String,
    val lat: Double,
    val lng: Double,
    val standardOffsetMinutes: Double,
    val dstRule: DstRule
)

/**
 * Offline nearest-city lookup, ported from `location/OfflineCityLookup.ets`.
 *
 * Drives two independent behaviours:
 *  * [nearestCityForTimezone] — top rung of [TimezoneResolver]'s ladder (200 km cap).
 *  * [nearest] — reverse-geocode display name (300 km cap, looser on purpose).
 *
 * The datasets are ~1.3 MB and ~1.2 MB of JSON, parsed once on [init]. Both are read
 * through [AssetReader] (the Android replacement for `resourceManager.getRawFileContent`)
 * and cached for the process lifetime, matching the ArkTS `isInitialized` guard.
 */
object OfflineCityLookup {

    private const val TAG = "OfflineCityLookup"

    /** Tighter match for timezones — a city 250 km away may sit in another zone. */
    private const val MAX_MATCH_KM_TIMEZONE = 200.0

    /** Looser match for reverse-geocode display. */
    private const val MAX_MATCH_KM_NAME = 300.0

    private const val EARTH_RADIUS_KM = 6371.0
    private const val TO_RAD = Math.PI / 180.0

    @Volatile
    private var cities: List<City> = emptyList()

    @Volatile
    private var translations: Map<String, Map<String, String>> = emptyMap()

    @Volatile
    private var isInitialized: Boolean = false

    /**
     * Load both bundled datasets. Idempotent; safe to call from a background coroutine
     * on every cold start.
     *
     * The [context] parameter is retained only for call-site parity with the ArkTS
     * `init(context: common.Context)`: asset access goes through [AssetReader], which
     * reads from the application context.
     */
    @Suppress("UNUSED_PARAMETER")
    suspend fun init(context: Context): Unit = withContext(Dispatchers.IO) {
        if (isInitialized) return@withContext
        try {
            // 1. The 6,000+ city dataset.
            val cityJson = AssetReader.readJsonArray(RawPaths.OFFLINE_CITIES)
            if (cityJson == null) {
                AppLogger.error(TAG, "Failed to load city dataset: ${RawPaths.OFFLINE_CITIES} unreadable")
                return@withContext
            }
            val parsed = ArrayList<City>(cityJson.length())
            for (i in 0 until cityJson.length()) {
                val obj = cityJson.optJSONObject(i) ?: continue
                parsed.add(cityFrom(obj))
            }
            cities = parsed

            // 2. City translations (uppercase English name → locale → localised name).
            val transJson = AssetReader.readJsonObject(RawPaths.CITY_TRANSLATIONS)
            if (transJson == null) {
                AppLogger.error(
                    TAG,
                    "Failed to load city dataset: ${RawPaths.CITY_TRANSLATIONS} unreadable"
                )
                return@withContext
            }
            translations = translationsFrom(transJson)

            isInitialized = true
            AppLogger.info(
                TAG,
                "Loaded ${cities.size} cities and ${translations.size} translation entries"
            )
        } catch (e: Exception) {
            AppLogger.error(TAG, "Failed to load city dataset: ${e.message}", e)
        }
    }

    private fun cityFrom(obj: JSONObject): City = City(
        name = obj.optString("name", ""),
        countryCode = obj.optString("countryCode", ""),
        timezoneId = obj.optString("timezoneId", ""),
        lat = obj.optDouble("lat", 0.0),
        lng = obj.optDouble("lng", 0.0),
        standardOffsetMinutes = obj.optDouble("standardOffsetMinutes", 0.0),
        dstRule = DstRule.fromValue(obj.optString("dstRule", DstRule.NONE.value))
    )

    private fun translationsFrom(json: JSONObject): Map<String, Map<String, String>> {
        val out = HashMap<String, Map<String, String>>(json.length())
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val inner = json.optJSONObject(key) ?: continue
            val langs = HashMap<String, String>(inner.length())
            val langKeys = inner.keys()
            while (langKeys.hasNext()) {
                val lang = langKeys.next()
                langs[lang] = inner.optString(lang, "")
            }
            out[key] = langs
        }
        return out
    }

    /**
     * Localised display name for an uppercase English city name.
     * Returns [name] unchanged when there is no translation for [lang].
     */
    fun translateCityName(name: String, lang: String): String {
        if (name.isEmpty()) return name
        val upperName = name.uppercase(Locale.ROOT)
        val forCity = translations[upperName] ?: return name
        val translated = forCity[lang]
        return if (!translated.isNullOrEmpty()) translated else name
    }

    /**
     * Returns the uppercase English name of the nearest city for reverse-geocoding,
     * or null when nothing is within 300 km.
     */
    fun nearest(latitude: Double, longitude: Double): String? {
        val city = findNearest(latitude, longitude, MAX_MATCH_KM_NAME)
        return city?.name?.uppercase(Locale.ROOT)
    }

    /** Returns the exact city object for timezone resolution (within 200 km), or null. */
    fun nearestCityForTimezone(latitude: Double, longitude: Double): City? =
        findNearest(latitude, longitude, MAX_MATCH_KM_TIMEZONE)

    /**
     * Single-pass nearest-neighbour search.
     *
     * For ~6,000 cities one linear haversine sweep is well under 2 ms and avoids the
     * complexity (and cold-start cost) of an R-Tree or spatial grid — the same trade-off
     * the ArkTS implementation documents.
     */
    private fun findNearest(latitude: Double, longitude: Double, maxKm: Double): City? {
        val snapshot = cities
        if (snapshot.isEmpty()) return null

        var best: City? = null
        var bestDist = Double.MAX_VALUE

        for (city in snapshot) {
            val d = haversineKm(latitude, longitude, city.lat, city.lng)
            if (d < bestDist) {
                bestDist = d
                best = city
            }
        }

        return if (best != null && bestDist <= maxKm) best else null
    }

    private fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dLat = (lat2 - lat1) * TO_RAD
        val dLng = (lng2 - lng1) * TO_RAD
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(lat1 * TO_RAD) * Math.cos(lat2 * TO_RAD) *
            Math.sin(dLng / 2) * Math.sin(dLng / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return EARTH_RADIUS_KM * c
    }
}
