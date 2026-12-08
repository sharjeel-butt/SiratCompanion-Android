package com.siratcompanion.android.qibla

/**
 * Qibla direction calculator, ported 1:1 from `qibla/QiblaCalculator.ets`.
 *
 * Uses the great-circle **initial bearing** formula (not the average/rhumb bearing) to
 * determine the direction from any point on Earth to the Kaaba in Makkah. The initial
 * bearing is what a compass must show: it is the direction to start walking, and across
 * a few thousand kilometres it differs from the final bearing by several degrees.
 *
 * The Kaaba coordinates and every intermediate step are identical to the ArkTS original,
 * so a bearing computed here matches the HarmonyOS build to floating-point precision.
 */
object QiblaCalculator {

    // Kaaba coordinates (Makkah)
    private const val KAABA_LAT = 21.4225
    private const val KAABA_LNG = 39.8262

    /** Earth radius in kilometres, as used by the original. */
    private const val EARTH_RADIUS_KM = 6371.0

    /**
     * Calculate the Qibla bearing (0–360°) from true North.
     *
     * @param latitude User's latitude in decimal degrees
     * @param longitude User's longitude in decimal degrees
     * @return Bearing in degrees (0 = North, 90 = East, 180 = South, 270 = West)
     */
    fun calculateBearing(latitude: Double, longitude: Double): Double {
        val phi1 = toRadians(latitude)
        val phi2 = toRadians(KAABA_LAT)
        val deltaL = toRadians(KAABA_LNG - longitude)

        val y = Math.sin(deltaL)
        val x = Math.cos(phi1) * Math.tan(phi2) - Math.sin(phi1) * Math.cos(deltaL)

        var bearing = Math.atan2(y, x)
        bearing = toDegrees(bearing)

        // Normalize to 0–360
        return (bearing + 360) % 360
    }

    /** Distance to the Kaaba in kilometres (great-circle / haversine). */
    fun calculateDistance(latitude: Double, longitude: Double): Double {
        val phi1 = toRadians(latitude)
        val phi2 = toRadians(KAABA_LAT)
        val deltaPhi = toRadians(KAABA_LAT - latitude)
        val deltaL = toRadians(KAABA_LNG - longitude)

        val a = Math.sin(deltaPhi / 2) * Math.sin(deltaPhi / 2) +
            Math.cos(phi1) * Math.cos(phi2) *
            Math.sin(deltaL / 2) * Math.sin(deltaL / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))

        return EARTH_RADIUS_KM * c
    }

    private fun toRadians(deg: Double): Double = deg * Math.PI / 180

    private fun toDegrees(rad: Double): Double = rad * 180 / Math.PI
}
