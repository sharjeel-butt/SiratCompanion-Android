package com.siratcompanion.android.location

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.siratcompanion.android.SiratApplication
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Result of a successful fix, mirroring the ArkTS `LocationData` interface.
 * Field names are unchanged so call sites port one-for-one.
 */
data class LocationData(
    val latitude: Double,
    val longitude: Double,
    val cityName: String
)

/**
 * The original passed `'interactive' | 'silent'`; the string values are preserved so
 * persisted/analytics-facing spellings never drift.
 */
enum class LocationRequestMode(val value: String) {
    /** Prompts for permissions if they are not granted. */
    INTERACTIVE("interactive"),

    /** Checks permission state only — never prompts. Used for silent refreshes. */
    SILENT("silent")
}

/**
 * Failure raised by [LocationProvider.requestCurrentLocation].
 *
 * [code] uses the *exact* strings the ArkTS original threw (`'GPS_OFF'`,
 * `'PERMISSION_DENIED'`), so the UI's dialog routing keeps working, plus two Android
 * cases the platform forces us to distinguish: an absolute timeout, and "no location
 * provider is enabled at all".
 */
class LocationException(
    val code: String,
    message: String = code
) : Exception(message) {

    companion object {
        /** Device location is switched off, or no provider is enabled. */
        const val GPS_OFF = "GPS_OFF"

        /** Required runtime permission is not granted. */
        const val PERMISSION_DENIED = "PERMISSION_DENIED"

        /** No fix arrived within the requested timeout. */
        const val TIMEOUT = "TIMEOUT"
    }
}

/**
 * Location plumbing, ported from `location/LocationUtils.ets` (`LocationHelper`).
 *
 * ## What replaces what
 *
 * | HarmonyOS | Android |
 * |---|---|
 * | `abilityAccessCtrl.requestPermissionsFromUser` | `activityResultRegistry` + `RequestMultiplePermissions` |
 * | `atManager.checkAccessToken` | `ContextCompat.checkSelfPermission` |
 * | `geoLocationManager.isLocationEnabled` | `LocationManager.isLocationEnabled` (API 28+) / provider probe |
 * | `geoLocationManager.getCurrentLocation` | `LocationManager.requestLocationUpdates` wrapped in a suspending single-shot |
 * | `geoLocationManager.getAddressesFromLocation` | `Geocoder.getFromLocation` (blocking, on `Dispatchers.IO`) |
 *
 * **No Google Play Services**: fixes come from [LocationManager] (GPS / network
 * providers), not `FusedLocationProviderClient`.
 *
 * ## Permission model
 *
 * HarmonyOS granted `APPROXIMATELY_LOCATION` and `LOCATION` together. Android 12+
 * lets the user grant *only* approximate location, which is sufficient for prayer
 * times (the original's own permission table lists `ACCESS_COARSE_LOCATION` for
 * prayer times and `ACCESS_FINE_LOCATION` for precise ones). [checkLocationPermission]
 * therefore reports granted when **either** coarse or fine is held, while
 * [requestLocationPermission] still asks for both so a user can opt into precise.
 *
 * ## Threading
 *
 * [requestCurrentLocation] suspends until the first acceptable fix or the timeout; the
 * listener and its timeout handler are bound to the main looper, matching
 * `getCurrentLocation`'s callback contract. Blocking geocoding runs on `Dispatchers.IO`.
 */
object LocationProvider {

    private const val TAG = "LocationProvider"

    /** Same request shape as the original: 10 s budget, 1 km accuracy ceiling. */
    const val DEFAULT_TIMEOUT_MS: Long = 10_000L
    const val DEFAULT_MAX_ACCURACY_M: Float = 1_000f

    /** String the original localised as `unknown_location`; localisation is a separate slice. */
    const val UNKNOWN_LOCATION: String = "UNKNOWN LOCATION"

    private const val PERMISSION_REQUEST_KEY_PREFIX = "sirat.location.permissions."

    /**
     * Runtime permissions this provider needs. Both are already declared in
     * `AndroidManifest.xml`:
     * `android.permission.ACCESS_FINE_LOCATION`, `android.permission.ACCESS_COARSE_LOCATION`.
     */
    val REQUIRED_PERMISSIONS: List<String> = listOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )

    private val LOCATION_PERMISSIONS: Array<String> = REQUIRED_PERMISSIONS.toTypedArray()

    // ============================================================
    // PERMISSIONS
    // ============================================================

    /** True when at least one location permission is currently granted. Never prompts. */
    fun checkLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    /**
     * Request fine + coarse location permission, suspending until the user answers.
     *
     * Returns `true` when either grant landed (see the permission-model note above).
     * A non-[ComponentActivity] [activity] cannot host the activity-result registry, so
     * the call degrades to the current grant state instead of throwing — that is the
     * complete "cannot prompt" path, not a stub: [requestCurrentLocation] still reports
     * `PERMISSION_DENIED` to the caller exactly as before.
     */
    suspend fun requestLocationPermission(activity: Activity): Boolean {
        if (checkLocationPermission(activity)) return true

        val component = activity as? ComponentActivity
        if (component == null) {
            AppLogger.warn(
                TAG,
                "requestLocationPermission needs a ComponentActivity; using current grant state"
            )
            return false
        }

        return withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { continuation ->
                var launcherRef: ActivityResultLauncher<Array<String>>? = null
                val key = PERMISSION_REQUEST_KEY_PREFIX + System.identityHashCode(component)
                try {
                    val launcher = component.activityResultRegistry.register(
                        key,
                        ActivityResultContracts.RequestMultiplePermissions()
                    ) { _ ->
                        runCatching { launcherRef?.unregister() }
                        if (continuation.isActive) {
                            continuation.resume(checkLocationPermission(component))
                        }
                    }
                    launcherRef = launcher
                    launcher.launch(LOCATION_PERMISSIONS)
                } catch (e: Exception) {
                    AppLogger.error(TAG, "Permission request failed", e)
                    runCatching { launcherRef?.unregister() }
                    if (continuation.isActive) {
                        continuation.resume(checkLocationPermission(component))
                    }
                }
                continuation.invokeOnCancellation { runCatching { launcherRef?.unregister() } }
            }
        }
    }

    // ============================================================
    // PROVIDER STATE
    // ============================================================

    /** True when the device-wide location switch is on. Never throws. */
    fun isLocationEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return false
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                manager.isLocationEnabled
            } else {
                manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }
        } catch (e: Exception) {
            AppLogger.error(TAG, "Failed to check location status: ${e.message}", e)
            false
        }
    }

    /** Settings intent for the "location is off" dialog action (UI lives in another slice). */
    fun locationSettingsIntent(): Intent =
        Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Settings intent for the "permission denied" dialog action (app details page). */
    fun appSettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // ============================================================
    // FIX ACQUISITION
    // ============================================================

    /**
     * Fetch the current device location and its reverse-geocoded city label.
     *
     * Suspends until a fix arrives or [timeoutMs] elapses, then resolves the display
     * name through [reverseGeocode] (offline table first, platform geocoder second).
     *
     * @param context any context; used for services and permission checks
     * @param mode `INTERACTIVE` prompts for permission, `SILENT` only checks
     * @param activity required to prompt when [mode] is `INTERACTIVE` and the grant is
     *   missing; may be null for `SILENT` refreshes
     * @param timeoutMs total budget for a fresh fix (original: 10 000 ms)
     * @param maxAccuracyMeters accuracy ceiling in metres (original: 1 000 m)
     * @throws LocationException `GPS_OFF`, `PERMISSION_DENIED` or `TIMEOUT`
     */
    suspend fun requestCurrentLocation(
        context: Context,
        mode: LocationRequestMode = LocationRequestMode.INTERACTIVE,
        activity: Activity? = null,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        maxAccuracyMeters: Float = DEFAULT_MAX_ACCURACY_M
    ): LocationData {
        if (!isLocationEnabled(context)) {
            throw LocationException(LocationException.GPS_OFF)
        }

        val hasPermission = when (mode) {
            LocationRequestMode.INTERACTIVE ->
                if (activity != null) {
                    requestLocationPermission(activity)
                } else {
                    checkLocationPermission(context)
                }

            LocationRequestMode.SILENT -> checkLocationPermission(context)
        }
        if (!hasPermission) {
            throw LocationException(LocationException.PERMISSION_DENIED)
        }

        val fix = awaitFix(context, timeoutMs, maxAccuracyMeters)
            ?: throw LocationException(LocationException.TIMEOUT)

        val cityName = reverseGeocode(fix.latitude, fix.longitude)
        return LocationData(fix.latitude, fix.longitude, cityName)
    }

    /**
     * Convenience alias keeping the ArkTS entry-point name for call sites that port
     * `LocationHelper.fetchLocationData` verbatim.
     */
    suspend fun fetchLocationData(
        context: Context,
        mode: LocationRequestMode = LocationRequestMode.INTERACTIVE,
        activity: Activity? = null
    ): LocationData = requestCurrentLocation(context, mode, activity)

    /**
     * Most recent known position from any provider, or null when there is none (or the
     * permission is missing). Cheap and non-blocking — safe to call during composition.
     *
     * This is the "instant seed" the HarmonyOS build got from its cached location: it
     * lets the UI paint a Qibla bearing before a fresh fix lands.
     */
    fun lastKnown(): GeoPoint? {
        val context = runCatching { SiratApplication.instance }.getOrNull() ?: return null
        if (!checkLocationPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null

        var best: Location? = null
        for (provider in listOfNotNull(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )) {
            val candidate = try {
                manager.getLastKnownLocation(provider)
            } catch (e: SecurityException) {
                AppLogger.warn(TAG, "lastKnown($provider) denied: ${e.message}")
                null
            } catch (e: Exception) {
                AppLogger.warn(TAG, "lastKnown($provider) failed: ${e.message}")
                null
            }
            if (candidate != null) {
                val current = best
                if (current == null || candidate.time > current.time) {
                    best = candidate
                }
            }
        }
        return best?.let { GeoPoint(it.latitude, it.longitude) }
    }

    /**
     * Single-shot fix: registers on every enabled provider, resolves with the first
     * location that meets [maxAccuracyMeters], and — so a marginal fix is never wasted —
     * resolves with the best fix seen when the budget is nearly spent.
     *
     * Returns null only on a genuine miss; [requestCurrentLocation] turns that into
     * `TIMEOUT`. Throws [LocationException] with `GPS_OFF` when no provider is enabled.
     */
    private suspend fun awaitFix(
        context: Context,
        timeoutMs: Long,
        maxAccuracyMeters: Float
    ): Location? = withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine { continuation ->
            val manager: LocationManager = context.getSystemService(Context.LOCATION_SERVICE)
                as? LocationManager
                ?: run {
                    continuation.resumeWithException(LocationException(LocationException.GPS_OFF))
                    return@suspendCancellableCoroutine
                }

            val providers = enabledProviders(manager)
            if (providers.isEmpty()) {
                continuation.resumeWithException(LocationException(LocationException.GPS_OFF))
                return@suspendCancellableCoroutine
            }

            val mainHandler = Handler(Looper.getMainLooper())
            var best: Location? = null
            var done = false
            var listenerRef: LocationListener? = null

            fun stopListening() {
                mainHandler.removeCallbacksAndMessages(null)
                listenerRef?.let { runCatching { manager.removeUpdates(it) } }
            }

            fun finish(result: Location?) {
                if (done) return
                done = true
                stopListening()
                if (continuation.isActive) continuation.resume(result)
            }

            val settleTimer = Runnable { best?.let { finish(it) } }

            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (done) return
                    val current = best
                    if (current == null || location.accuracy < current.accuracy) {
                        best = location
                    }
                    if (location.accuracy <= maxAccuracyMeters) {
                        finish(location)
                    }
                }

                @Deprecated("Deprecated in API 29; still dispatched on older devices.")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

                override fun onProviderEnabled(provider: String) = Unit

                override fun onProviderDisabled(provider: String) = Unit
            }
            listenerRef = listener

            continuation.invokeOnCancellation {
                done = true
                stopListening()
            }

            try {
                for (provider in providers) {
                    manager.requestLocationUpdates(
                        provider,
                        0L,
                        0f,
                        listener,
                        Looper.getMainLooper()
                    )
                }
            } catch (e: SecurityException) {
                AppLogger.warn(TAG, "requestLocationUpdates denied: ${e.message}")
                done = true
                stopListening()
                if (continuation.isActive) {
                    continuation.resumeWithException(
                        LocationException(LocationException.PERMISSION_DENIED)
                    )
                }
                return@suspendCancellableCoroutine
            } catch (e: Exception) {
                AppLogger.warn(TAG, "requestLocationUpdates failed: ${e.message}")
                finish(null)
                return@suspendCancellableCoroutine
            }

            // Give up a little before the hard timeout so the best fix so far is used
            // instead of returning nothing at all.
            if (!done) {
                mainHandler.postDelayed(settleTimer, maxOf(timeoutMs - 500L, 500L))
            }
        }
    }

    private fun enabledProviders(manager: LocationManager?): List<String> {
        manager ?: return emptyList()
        return try {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter {
                manager.isProviderEnabled(it)
            }
        } catch (e: Exception) {
            AppLogger.warn(TAG, "provider probe failed: ${e.message}")
            emptyList()
        }
    }

    // ============================================================
    // REVERSE GEOCODING
    // ============================================================

    private enum class ReverseKind { CITY, COUNTRY }

    private data class ReverseResult(val kind: ReverseKind, val value: String)

    /**
     * Human-readable place name for a coordinate.
     *
     * Order is identical to `LocationHelper.reverseGeocode`: the bundled 300 km city
     * table first (works with no network and no geocoder), then the platform geocoder
     * in each locale candidate, preferring a city over a country, and only then the
     * `unknown_location` string.
     */
    suspend fun reverseGeocode(
        latitude: Double,
        longitude: Double,
        appLanguage: String = currentLanguage()
    ): String {
        val offline = OfflineCityLookup.nearest(latitude, longitude)
        if (offline != null) {
            AppLogger.info(TAG, "reverseGeocode offline match: $offline")
            return offline
        }

        val locales = buildLocaleCandidates(appLanguage)
        var lastCountry: String? = null

        for (locale in locales) {
            val result = tryReverseGeocode(latitude, longitude, locale) ?: continue
            when (result.kind) {
                ReverseKind.CITY -> return result.value
                ReverseKind.COUNTRY -> lastCountry = result.value
            }
        }

        if (lastCountry != null) {
            AppLogger.info(TAG, "reverseGeocode country-only fallback: $lastCountry")
            return lastCountry
        }

        AppLogger.warn(TAG, "reverseGeocode: no data at all")
        return UNKNOWN_LOCATION
    }

    /** Current app language, read from the same key the HarmonyOS build used. */
    fun currentLanguage(): String {
        val stored = PreferencesHelper.getString(StorageKeys.LANGUAGE, "")
        return if (stored.isEmpty()) "en" else stored
    }

    /**
     * In-app language first, then the system language, then `en`, `zh`, `ar` — the same
     * order and the same dedupe as the original.
     */
    private fun buildLocaleCandidates(appLanguage: String): List<String> {
        val out = ArrayList<String>(5)
        if (appLanguage.isNotEmpty()) out.add(appLanguage)

        try {
            val systemLanguage = Locale.getDefault().language
            if (systemLanguage.isNotEmpty() && !out.contains(systemLanguage)) {
                out.add(systemLanguage)
            }
        } catch (e: Exception) {
            // A locale probe must never break reverse geocoding.
            AppLogger.warn(TAG, "system locale probe failed: ${e.message}")
        }

        for (fallback in listOf("en", "zh", "ar")) {
            if (!out.contains(fallback)) out.add(fallback)
        }
        return out
    }

    private suspend fun tryReverseGeocode(
        latitude: Double,
        longitude: Double,
        locale: String
    ): ReverseResult? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        try {
            val geocoder = Geocoder(SiratApplication.instance, Locale.forLanguageTag(locale))
            @Suppress("DEPRECATION")
            val results = geocoder.getFromLocation(latitude, longitude, 1)
            if (results.isNullOrEmpty()) return@withContext null

            val address = results[0]

            // `placeName` is deliberately excluded on Android too: it usually carries a
            // formatted street address, which reads wrong in the Home header. Locality
            // and sub-administrative area cover the common case; administrative area is
            // the state/province fallback — the same candidate order as the original.
            val cityCandidates = listOf(
                address.locality,
                address.subLocality,
                address.subAdminArea,
                address.adminArea
            )
            for (candidate in cityCandidates) {
                if (!candidate.isNullOrEmpty()) {
                    return@withContext ReverseResult(
                        ReverseKind.CITY,
                        candidate.uppercase(Locale.ROOT)
                    )
                }
            }

            val countryName = address.countryName
            if (!countryName.isNullOrEmpty()) {
                return@withContext ReverseResult(
                    ReverseKind.COUNTRY,
                    countryName.uppercase(Locale.ROOT)
                )
            }
            null
        } catch (e: Exception) {
            AppLogger.warn(TAG, "reverseGeocode locale='$locale' failed: ${e.message}")
            null
        }
    }
}
