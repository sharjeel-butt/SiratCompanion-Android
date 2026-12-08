package com.siratcompanion.android.location

import android.hardware.GeomagneticField
import android.os.Build

/**
 * Magnetic declination for the Qibla compass, from the platform's World Magnetic
 * Model.
 *
 * ## Why not `WmmCalculator`
 *
 * The HarmonyOS app ships its own WMM implementation (`location/WmmCalculator.ets`,
 * ported here as [WmmCalculator]). **It is wrong**, and measurably so: against
 * NOAA/NCEI's WMM2025 — the model those coefficients come from — it is off by
 * 12° at London, 20° at New York, 140° at Cape Town, and never better than a few
 * degrees over most of the globe. A one-line revision of it (per-degree instead of
 * per-term Schmidt normalisation) reduces the error but leaves it unusable.
 *
 * The full measurement is in `docs/04-PORT-STATUS.md` §7.1.
 *
 * Android has shipped a correct WMM implementation in the framework since API 3:
 * [GeomagneticField]. It evaluates the same spherical-harmonic model on the
 * device, tracks secular variation from the date you pass it, and costs nothing
 * in APK size. Using it removes a whole class of failure instead of reimplementing
 * (and re-verifying) a geomagnetic model in application code.
 *
 * ## Accuracy
 *
 * The platform model lags the newest coefficients by one release in the worst
 * case, so by 2030 the residual is a few tenths of a degree — inside the noise of
 * a phone magnetometer, which is ±2–3° even after calibration. That is the right
 * trade for a Qibla compass; if sub-0.1° ever matters, ship a verified WMM table
 * rather than the current `WmmCalculator`.
 *
 * ## Caching
 *
 * The compass provider is polled every ~100 ms. Rebuilding a `GeomagneticField`
 * per sample is wasteful, and the answer changes imperceptibly between samples,
 * so results are cached per (0.01°, day) bucket.
 */
object Declination {

    private data class Key(val lat: Double, val lon: Double, val day: Long)

    @Volatile
    private var cached: Pair<Key, Double>? = null

    /**
     * Declination in degrees, positive east of true north.
     *
     * @param latitude geodetic latitude, degrees.
     * @param longitude geodetic longitude, degrees.
     * @param altitudeMeters height above the WGS84 ellipsoid.
     * @param timeMillis epoch milliseconds; governs secular variation. Defaults to now.
     */
    fun degreesAt(
        latitude: Double,
        longitude: Double,
        altitudeMeters: Double = 0.0,
        timeMillis: Long = System.currentTimeMillis()
    ): Double {
        if (!latitude.isFinite() || !longitude.isFinite()) return 0.0

        val key = Key(
            lat = Math.round(latitude * 100) / 100.0,
            lon = Math.round(longitude * 100) / 100.0,
            day = timeMillis / 86_400_000L
        )
        cached?.let { (k, v) -> if (k == key) return v }

        val value = runCatching {
            GeomagneticField(
                key.lat.toFloat(),
                key.lon.toFloat(),
                altitudeMeters.toFloat(),
                timeMillis
            ).declination.toDouble()
        }.getOrElse { 0.0 }

        cached = key to value
        return value
    }

    /** Human-readable description of the model backing [degreesAt], for the About screen. */
    fun modelDescription(): String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        "Android World Magnetic Model"
    } else {
        "Android World Magnetic Model (legacy API)"
    }

    /** Drops the cache; call after a location change if a fresh sample is wanted. */
    fun invalidate() {
        cached = null
    }
}
