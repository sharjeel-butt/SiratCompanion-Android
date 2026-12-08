package com.siratcompanion.android.location

import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper

/**
 * Fallback coordinates used when neither GPS nor a stored location is available.
 *
 * Ported verbatim from `location/LocationCache.ets`: Makkah-adjacent defaults are
 * *not* used — the original pins Karachi and labels it `DEFAULT LOCATION` so the UI
 * can tell the user the position is a placeholder.
 */
data class FallbackLocation(
    val latitude: Double,
    val longitude: Double,
    val cityName: String
)

/** A cached, previously resolved location plus the epoch-ms of its last refresh. */
data class CachedLocation(
    val latitude: Double,
    val longitude: Double,
    val cityName: String,
    val lastRefreshTime: Long
)

/** Default coordinates (Karachi), identical to the ArkTS `FALLBACK_LOCATION`. */
val FALLBACK_LOCATION: FallbackLocation = FallbackLocation(
    latitude = 33.6844,
    longitude = 73.0479,
    cityName = "DEFAULT LOCATION"
)

/**
 * Persisted location cache, ported from `location/LocationCache.ets`.
 *
 * ## What changed on Android (and why it is still 1:1)
 *
 * Every mutation bumps `StorageKeys.LOCATION_VERSION`, the same global counter the
 * HarmonyOS build writes through `AppStorage.setOrCreate(...)`. On Android the counter
 * is persisted through [PreferencesHelper], and — because `@StorageLink` has no
 * Android equivalent — the write also bumps [PreferencesHelper.revision], the Compose
 * state value screens observe. So the counter's contract is preserved: any screen that
 * watches "location version" reloads its state after [save] or [clear].
 *
 * The four raw preference keys (`gps_lat`, `gps_lng`, `gps_city`, `gps_refresh`) are
 * private to this file in the original and stay private here; they are not part of
 * [StorageKeys].
 *
 * `lastRefreshTime` is stored as a `Long` (epoch ms) rather than ArkTS's `number`:
 * `SharedPreferences` has no double, and a `Float` cannot represent epoch milliseconds
 * exactly (24-bit mantissa ⇒ ~15 s granularity at 2026 timestamps). Coordinates stay
 * on [PreferencesHelper.getNumber] / [PreferencesHelper.setNumber] as in the original;
 * a `Float` holds a latitude to ~0.5 m, which is far below GPS noise.
 */
object LocationCache {

    private const val TAG = "LocationCache"

    private const val KEY_LAT = "gps_lat"
    private const val KEY_LNG = "gps_lng"
    private const val KEY_CITY = "gps_city"
    private const val KEY_REFRESH = "gps_refresh"

    /**
     * Load the cached location, or null when it was never saved / was invalidated.
     *
     * Absent coordinates read back as `NaN`, exactly like the original's
     * `PreferencesHelper.getNumber(KEY_LAT, NaN)`; an empty city name also fails the
     * load, so a half-written cache can never be used.
     */
    suspend fun load(): CachedLocation? {
        val lat = PreferencesHelper.getNumber(KEY_LAT, Float.NaN)
        val lng = PreferencesHelper.getNumber(KEY_LNG, Float.NaN)
        val city = PreferencesHelper.getString(KEY_CITY, "")
        val refresh = PreferencesHelper.getLong(KEY_REFRESH, 0L)

        if (!lat.isNaN() && !lng.isNaN() && city.isNotEmpty()) {
            return CachedLocation(
                latitude = lat.toDouble(),
                longitude = lng.toDouble(),
                cityName = city,
                lastRefreshTime = refresh
            )
        }
        return null
    }

    /** Persist the cache and bump the global location-version counter. */
    suspend fun save(lat: Double, lng: Double, city: String) {
        PreferencesHelper.setNumber(KEY_LAT, lat.toFloat())
        PreferencesHelper.setNumber(KEY_LNG, lng.toFloat())
        PreferencesHelper.setString(KEY_CITY, city)
        PreferencesHelper.setLong(KEY_REFRESH, System.currentTimeMillis())
        bumpVersion()
    }

    /**
     * Invalidate the cached location. Called when the device's timezone changes so
     * stale coordinates are not reused with the wrong clock; after clearing, the next
     * resolve falls through to the fallback or a fresh fix.
     *
     * Deletes the keys rather than writing `NaN` — preferences do not reliably accept
     * NaN, and a deleted key is unambiguously absent to the next [load].
     */
    suspend fun clear() {
        PreferencesHelper.remove(KEY_LAT)
        PreferencesHelper.remove(KEY_LNG)
        PreferencesHelper.remove(KEY_CITY)
        PreferencesHelper.remove(KEY_REFRESH)
        bumpVersion()
    }

    /**
     * Increment `location_version` (the AppStorage counter in the ArkTS original).
     * The persisted value survives process death; [PreferencesHelper.revision] gives
     * Compose the same observable poke `@StorageLink` provided.
     */
    private fun bumpVersion() {
        val previous = PreferencesHelper.getInt(StorageKeys.LOCATION_VERSION, 0)
        PreferencesHelper.setInt(StorageKeys.LOCATION_VERSION, previous + 1)
        AppLogger.debug(TAG, "location_version -> ${previous + 1}")
    }
}
