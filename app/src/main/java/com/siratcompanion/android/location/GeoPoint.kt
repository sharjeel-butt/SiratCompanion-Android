package com.siratcompanion.android.location

import java.util.Locale

/**
 * Shared immutable coordinate value type.
 *
 * The HarmonyOS build passed loose `{ latitude, longitude }` object literals around
 * (`LocationData`, `FallbackLocation`, `CachedLocation`); Android needs one concrete
 * type for the many places that only care about the point itself (Qibla bearing,
 * WMM declination, cache seeding, `lastKnown()`).
 *
 * Kept in `Double` degrees — the same representation ArkTS `number` used — so no
 * rounding creeps into the timezone / bearing math.
 */
data class GeoPoint(
    val latitude: Double,
    val longitude: Double
) {

    /** `true` when both components are exactly zero, i.e. "no fix yet". */
    val isNullIsland: Boolean
        get() = latitude == 0.0 && longitude == 0.0

    /** Human-readable, locale-independent form used only in diagnostics. */
    override fun toString(): String =
        String.format(Locale.US, "GeoPoint(%.6f, %.6f)", latitude, longitude)

    companion object {
        /** The zero point the original code treats as "unset" (`latitude === 0 && longitude === 0`). */
        @JvmField
        val ZERO: GeoPoint = GeoPoint(0.0, 0.0)
    }
}
