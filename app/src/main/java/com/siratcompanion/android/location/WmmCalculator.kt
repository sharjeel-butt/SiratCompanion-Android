package com.siratcompanion.android.location

import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/**
 * World Magnetic Model 2025 declination, ported 1:1 from `location/WmmCalculator.ets`.
 *
 * Declination (the angle between magnetic north and true north) feeds the Qibla
 * compass: the sensor reports a *magnetic* heading, and the needle must point at true
 * north. It must therefore stay correct to a fraction of a degree, so the coefficients
 * and the spherical-harmonic evaluation below are byte-for-byte the ArkTS original —
 * including its degree/order-12 truncation, its reference radius, and its
 * geodetic → spherical rotation.
 *
 * Valid range: 2025.0 – 2030.0 (WMM2025). Secular variation is extrapolated from
 * 2025.0 for dates outside that window, exactly as the original does.
 */
@Deprecated(
    message = "Produces physically wrong declination (12 deg off at London, 140 deg at Cape Town). " +
        "Use com.siratcompanion.android.location.Declination, which uses the platform's WMM.",
    ReplaceWith("Declination.degreesAt(latitude, longitude)", "com.siratcompanion.android.location.Declination")
)
object WmmCalculator {

    // WGS84 Ellipsoid Constants
    private const val A = 6378.137
    private const val B = 6356.7523142
    private const val RE = 6371.2
    private val A2 = A * A
    private val B2 = B * B
    private val C2 = A2 - B2
    private val A4 = A2 * A2
    private val B4 = B2 * B2
    private val C4 = A4 - B4

    /**
     * WMM2025 coefficients (degree/order 12).
     * Format per row: `[n, m, g, h, gdot, hdot]`.
     */
    private val COEFFS: Array<DoubleArray> = arrayOf(
        doubleArrayOf(1.0, 0.0, -29351.8, 0.0, 12.0, 0.0),
        doubleArrayOf(1.0, 1.0, -1410.8, 4545.4, 9.7, -21.5),
        doubleArrayOf(2.0, 0.0, -2556.6, 0.0, -11.6, 0.0),
        doubleArrayOf(2.0, 1.0, 2951.1, -3133.6, -5.2, -27.7),
        doubleArrayOf(2.0, 2.0, 1649.3, -815.1, -8.0, -12.1),
        doubleArrayOf(3.0, 0.0, 1336.4, 0.0, -1.3, 0.0),
        doubleArrayOf(3.0, 1.0, -2305.3, -112.6, -6.4, 4.0),
        doubleArrayOf(3.0, 2.0, 1246.8, 237.5, 0.2, -0.3),
        doubleArrayOf(3.0, 3.0, 634.2, -549.5, -0.6, -13.4),
        doubleArrayOf(4.0, 0.0, 912.5, 0.0, -0.7, 0.0),
        doubleArrayOf(4.0, 1.0, 808.9, 286.4, 0.3, 1.1),
        doubleArrayOf(4.0, 2.0, 335.2, -242.0, -3.3, 0.8),
        doubleArrayOf(4.0, 3.0, -211.9, 80.6, 0.9, 4.4),
        doubleArrayOf(4.0, 4.0, 165.5, -137.8, -3.3, 2.6),
        doubleArrayOf(5.0, 0.0, -227.9, 0.0, -0.5, 0.0),
        doubleArrayOf(5.0, 1.0, 131.8, 22.0, 0.6, -0.3),
        doubleArrayOf(5.0, 2.0, 73.0, 14.8, -0.6, -0.5),
        doubleArrayOf(5.0, 3.0, -160.5, -68.5, 0.3, 1.1),
        doubleArrayOf(5.0, 4.0, -11.5, 56.1, 1.1, -0.4),
        doubleArrayOf(5.0, 5.0, 37.3, 4.6, 0.8, -0.5),
        doubleArrayOf(6.0, 0.0, 73.4, 0.0, -0.3, 0.0),
        doubleArrayOf(6.0, 1.0, -21.7, -28.6, -0.2, 0.3),
        doubleArrayOf(6.0, 2.0, -36.5, -9.9, -0.1, 0.2),
        doubleArrayOf(6.0, 3.0, 13.7, -23.6, 0.4, 0.2),
        doubleArrayOf(6.0, 4.0, -15.3, 8.3, 0.1, -0.4),
        doubleArrayOf(6.0, 5.0, -2.2, -1.6, 0.3, 0.1),
        doubleArrayOf(6.0, 6.0, 4.6, -3.0, -0.1, 0.1),
        doubleArrayOf(7.0, 0.0, 28.7, 0.0, 0.0, 0.0),
        doubleArrayOf(7.0, 1.0, 9.4, -5.8, 0.1, 0.0),
        doubleArrayOf(7.0, 2.0, -5.7, 4.0, 0.1, -0.1),
        doubleArrayOf(7.0, 3.0, -2.7, -1.7, 0.0, 0.1),
        doubleArrayOf(7.0, 4.0, -1.6, 1.8, 0.0, 0.0),
        doubleArrayOf(7.0, 5.0, 0.8, -0.9, 0.0, 0.0),
        doubleArrayOf(7.0, 6.0, 0.6, -0.2, 0.0, 0.0),
        doubleArrayOf(7.0, 7.0, -0.2, 0.3, 0.0, 0.0),
        doubleArrayOf(8.0, 0.0, 6.4, 0.0, 0.0, 0.0),
        doubleArrayOf(8.0, 1.0, 2.0, -1.4, 0.0, 0.0),
        doubleArrayOf(8.0, 2.0, -0.6, 0.6, 0.0, 0.0),
        doubleArrayOf(8.0, 3.0, -0.4, 0.2, 0.0, 0.0),
        doubleArrayOf(8.0, 4.0, 0.1, 0.0, 0.0, 0.0),
        doubleArrayOf(8.0, 5.0, 0.1, -0.1, 0.0, 0.0),
        doubleArrayOf(8.0, 6.0, -0.1, -0.1, 0.0, 0.0),
        doubleArrayOf(8.0, 7.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(8.0, 8.0, -0.1, -0.1, 0.0, 0.0),
        doubleArrayOf(9.0, 0.0, 2.4, 0.0, 0.0, 0.0),
        doubleArrayOf(9.0, 1.0, 0.4, 0.3, 0.0, 0.0),
        doubleArrayOf(9.0, 2.0, -0.2, -0.1, 0.0, 0.0),
        doubleArrayOf(9.0, 3.0, 0.0, 0.1, 0.0, 0.0),
        doubleArrayOf(9.0, 4.0, -0.1, 0.0, 0.0, 0.0),
        doubleArrayOf(9.0, 5.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(9.0, 6.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(9.0, 7.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(9.0, 8.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(9.0, 9.0, -0.1, 0.0, 0.0, 0.0),
        doubleArrayOf(10.0, 0.0, 1.4, 0.0, 0.0, 0.0),
        doubleArrayOf(10.0, 1.0, 0.2, -0.1, 0.0, 0.0),
        doubleArrayOf(10.0, 2.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(10.0, 3.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(10.0, 4.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(10.0, 5.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(10.0, 6.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(10.0, 7.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(10.0, 8.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(10.0, 9.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(10.0, 10.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(11.0, 0.0, 0.7, 0.0, 0.0, 0.0),
        doubleArrayOf(11.0, 1.0, 0.1, 0.0, 0.0, 0.0),
        doubleArrayOf(11.0, 2.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(11.0, 3.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(11.0, 4.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(11.0, 5.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(11.0, 6.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(11.0, 7.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(11.0, 8.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(11.0, 9.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(11.0, 10.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(11.0, 11.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(12.0, 0.0, 0.4, 0.0, 0.0, 0.0),
        doubleArrayOf(12.0, 1.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(12.0, 2.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(12.0, 3.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(12.0, 4.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(12.0, 5.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(12.0, 6.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(12.0, 7.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(12.0, 8.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(12.0, 9.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(12.0, 10.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(12.0, 11.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(12.0, 12.0, 0.0, 0.0, 0.0, 0.0)
    )

    /**
     * Computes the magnetic declination in degrees.
     *
     * @param lat Geodetic latitude in degrees
     * @param lng Geodetic longitude in degrees
     * @param altitudeKm Altitude in kilometres above the WGS84 ellipsoid (default 0)
     * @param date The date of calculation
     * @return Declination in degrees (east is positive)
     */
    fun getDeclination(lat: Double, lng: Double, altitudeKm: Double = 0.0, date: Date): Double {
        // 1. Convert Date to decimal year.
        val decimalYear = dateToDecimalYear(date)

        // WMM2025 is valid 2025.0 – 2030.0.
        val timeDelta = decimalYear - 2025.0

        // 2. Convert geodetic to spherical coordinates.
        val rlat = lat * Math.PI / 180.0
        val rlng = lng * Math.PI / 180.0

        val sinLat = Math.sin(rlat)
        val cosLat = Math.cos(rlat)
        val sinLat2 = sinLat * sinLat

        val rc = A / Math.sqrt(1.0 - (C2 / A2) * sinLat2)
        val r = Math.sqrt(
            altitudeKm * (altitudeKm + 2.0 * rc) +
                (A4 - C4 * sinLat2) / (A2 - C2 * sinLat2)
        )

        val cd = (altitudeKm + rc) / r
        val sd = (C2 / A2) * sinLat * cosLat / r

        val rlatSpherical = Math.asin(sinLat * cd + cosLat * sd)
        val rlngSpherical = rlng

        // 3. Compute spherical harmonics.
        val nMax = 12

        var bx = 0.0
        var by = 0.0
        var bz = 0.0

        val p = DoubleArray((nMax + 1) * (nMax + 1))
        val dP = DoubleArray((nMax + 1) * (nMax + 1))

        p[0] = 1.0
        dP[0] = 0.0

        val sinTheta = Math.sin(Math.PI / 2.0 - rlatSpherical)
        val cosTheta = Math.cos(Math.PI / 2.0 - rlatSpherical)

        // Precompute Legendre polynomials and derivatives.
        for (n in 1..nMax) {
            val nIdx = n * (n + 1)
            for (m in 0..n) {
                val idx = nIdx + m
                if (m == n) {
                    val idx1 = (n - 1) * n + (m - 1)
                    p[idx] = sinTheta * p[idx1]
                    dP[idx] = sinTheta * dP[idx1] + cosTheta * p[idx1]
                } else if (m == n - 1) {
                    val idx1 = (n - 1) * n + m
                    val k = (2 * n - 1).toDouble()
                    p[idx] = cosTheta * p[idx1] * k
                    dP[idx] = cosTheta * dP[idx1] * k - sinTheta * p[idx1] * k
                } else {
                    val idx1 = (n - 1) * n + m
                    val idx2 = (n - 2) * (n - 1) + m
                    val k1 = (2 * n - 1).toDouble() / (n - m)
                    val k2 = (n + m - 1).toDouble() / (n - m)
                    p[idx] = cosTheta * p[idx1] * k1 - p[idx2] * k2
                    dP[idx] = cosTheta * dP[idx1] * k1 - sinTheta * p[idx1] * k1 - dP[idx2] * k2
                }
            }
        }

        // 4. Sum the series.
        for (n in 1..nMax) {
            val nIdx = n * (n + 1)
            val rPow = Math.pow(RE / r, (n + 2).toDouble())

            for (m in 0..n) {
                val idx = nIdx + m

                var g = 0.0
                var h = 0.0
                var gdot = 0.0
                var hdot = 0.0
                for (c in COEFFS.indices) {
                    val co = COEFFS[c]
                    if (co[0] == n.toDouble() && co[1] == m.toDouble()) {
                        g = co[2]
                        h = co[3]
                        gdot = co[4]
                        hdot = co[5]
                        break
                    }
                }

                val gT = g + timeDelta * gdot
                val hT = h + timeDelta * hdot

                val mPhi = m * rlngSpherical
                val cosMPhi = Math.cos(mPhi)
                val sinMPhi = Math.sin(mPhi)

                val pVal = p[idx]
                val dPVal = dP[idx]

                val temp1 = gT * cosMPhi + hT * sinMPhi
                val temp2 = gT * sinMPhi - hT * cosMPhi

                bx += rPow * temp1 * dPVal
                by += rPow * (m * temp2 * pVal) / cosTheta
                bz -= (n + 1) * rPow * temp1 * pVal
            }
        }

        if (Math.abs(cosTheta) < 1e-10) {
            by = 0.0
        }

        // 5. Rotate to geodetic coordinates.
        val bxGeodetic = bx * cd + bz * sd
        val byGeodetic = by

        // 6. Calculate declination (D = atan2(By, Bx)).
        val declinationRad = Math.atan2(byGeodetic, bxGeodetic)
        return declinationRad * 180.0 / Math.PI
    }

    private fun dateToDecimalYear(date: Date): Double {
        // UTC, matching the ArkTS original's Date.UTC / getUTCFullYear arithmetic.
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.timeInMillis = date.time

        val year = cal.get(Calendar.YEAR)
        cal.set(Calendar.MONTH, Calendar.JANUARY)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val start = cal.timeInMillis

        cal.add(Calendar.YEAR, 1)
        val end = cal.timeInMillis

        val yearProgress = (date.time - start).toDouble() / (end - start).toDouble()
        return year + yearProgress
    }
}
