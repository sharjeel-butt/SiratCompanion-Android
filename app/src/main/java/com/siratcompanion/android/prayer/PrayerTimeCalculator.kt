// app/src/main/java/com/siratcompanion/android/prayer/PrayerTimeCalculator.kt
//
// Ported 1:1 from entry/src/main/ets/prayer/PrayerTimeCalculator.ets.
//
// Deliberately pure JVM Kotlin: no `android.*` imports, no Compose, no
// coroutines. The ArkTS class is entirely synchronous and so is this object, so
// every value here can be asserted from a plain JVM unit test.

package com.siratcompanion.android.prayer

import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

// ---- Enums ----

/**
 * The 24 calculation conventions.
 *
 * ArkTS stores the enum *value* (e.g. `'Karachi'`) in preferences under
 * [StorageKeys.CALC_METHOD]; [value] keeps those exact strings so an existing
 * HarmonyOS preference dump maps across field for field.
 */
enum class CalculationMethod(val value: String) {
    KARACHI("Karachi"),
    JAFARI("Jafari"),
    ISNA("ISNA"),
    MWL("MWL"),
    UMM_AL_QURA("UmmAlQura"),
    EGYPTIAN("Egyptian"),
    SUNNI_IRAQ("SunniIraq"),
    QATAR("Qatar"),
    SINGAPORE("Singapore"),
    FRANCE("France"),
    TURKEY("Turkey"),
    RUSSIA("Russia"),
    UAE("UAE"),

    // ---- Adhan-parity additions ----
    MOONSIGHTING_COMMITTEE("MoonsightingCommittee"),
    DUBAI("Dubai"),
    KUWAIT("Kuwait"),
    FRANCE_15("France15"),
    FRANCE_18("France18"),
    TURKEY_EUROPE("TurkeyEurope"),
    TEHRAN("Tehran"),
    INDONESIA("Indonesia"),
    ALGERIA("Algeria"),
    BRUNEI("Brunei");

    companion object {
        /** Parses a persisted method name, falling back to [KARACHI]. */
        fun fromValue(value: String?): CalculationMethod =
            entries.firstOrNull { it.value == value } ?: KARACHI
    }
}

/**
 * Asr shadow length rule.
 *
 * The ArkTS enum is numeric (`STANDARD = 1`, `HANAFI = 2`) and is persisted with
 * `PreferencesHelper.setNumber`, so [value] keeps the integer.
 */
enum class AsrShadowRule(val value: Int) {
    STANDARD(1),
    HANAFI(2);

    companion object {
        /** Parses the persisted number, falling back to [STANDARD]. */
        fun fromValue(value: Int): AsrShadowRule =
            entries.firstOrNull { it.value == value } ?: STANDARD
    }
}

enum class PrayerValidityPolicy(val value: String) {
    STANDARD("Standard"),
    EXTENDED_TO_FAJR("ExtendedToFajr")
}

/** How to derive Fajr/Isha at latitudes where the sun never reaches the angle. */
enum class HighLatitudeRule(val value: String) {
    NONE("None"),
    MIDDLE_OF_NIGHT("MiddleOfNight"),
    ONE_SEVENTH("OneSeventh"),
    ANGLE_BASED("AngleBased"),
    PROPORTIONAL_DEPRESSION("ProportionalDepression");

    companion object {
        /** Parses a persisted rule name, falling back to [NONE]. */
        fun fromValue(value: String?): HighLatitudeRule =
            entries.firstOrNull { it.value == value } ?: NONE
    }
}

// ---- Interfaces ----

data class HighLatRuleOption(
    val value: HighLatitudeRule,
    val label: String
)

/**
 * One day's computed timings.
 *
 * Every time field is already formatted for display (`5:23 AM`); [date] is a
 * copy of the requested day. Times are local to the requested `timezoneOffset`,
 * not necessarily to the device.
 */
data class DailyPrayerTimes(
    val fajr: String,
    val dhuhr: String,
    val asr: String,
    val maghrib: String,
    val isha: String,
    val sunrise: String,
    val sunset: String,
    val imsak: String,
    val firstThird: String,
    val midnight: String,
    val lastThird: String,
    val date: Date,
    val methodUsed: String,
    val asrRuleUsed: String,
    val fajrPreferredUntil: String,
    val dhuhrPreferredUntil: String,
    val asrPreferredUntil: String,
    val maghribPreferredUntil: String,
    val ishaPreferredUntil: String,

    val fajrValidUntil: String,
    val dhuhrValidUntil: String,
    val asrValidUntil: String,
    val maghribValidUntil: String,
    val ishaValidUntilMidnight: String,
    val ishaValidUntilFajr: String
)

/** Solar declination (degrees) and equation of time (minutes). */
private data class SolarPosition(
    val declination: Double,
    val equationOfTime: Double
)

data class CalculationParameters(
    val fajrAngle: Double,
    val ishaAngle: Double,
    val ishaInterval: Int,
    val methodName: String
)

data class MethodOption(
    val value: CalculationMethod,
    val label: String
)

// ---- Astronomical Constants ----

private object Astronomy {
    val J2000 = 2451545.0
    val OBLIQUITY_2000 = 23.439291
    val MEAN_ANOMALY_2000 = 357.5291
    val MEAN_LONGITUDE_2000 = 280.4665
    val MEAN_LONGITUDE_RATE = 360 / 365.2422
    val MEAN_ANOMALY_RATE = 360 / 365.2596
}

// ---- Main Calculator support ----


// ---- Main Calculator ----

/**
 * Java's [Date] is the closest analogue of the ArkTS/JS `Date`: same epoch
 * millisecond storage, same lenient local-time setters (`setMinutes(1470)` rolls
 * into the next day, `setDate(32)` into the next month). The ArkTS build used
 * those setters throughout, so this port uses them too; the JDK deprecated them
 * in favour of `Calendar`, but swapping in `Calendar` would have changed the
 * rounding/overflow behaviour the prayer times depend on.
 */
@Suppress("DEPRECATION")
object PrayerTimeCalculator {

    // ============================================================
    // PREDEFINED METHODS (Conventions)
    // ============================================================

    val KARACHI = CalculationParameters(
        fajrAngle = 18.0,
        ishaAngle = 18.0,
        ishaInterval = 0,
        methodName = "University of Islamic Sciences, Karachi"
    )
    val JAFARI = CalculationParameters(
        fajrAngle = 16.0,
        ishaAngle = 14.0,
        ishaInterval = 0,
        methodName = "Shia Ithna Ashari, Leva Institute, Qum"
    )
    val ISNA = CalculationParameters(
        fajrAngle = 15.0,
        ishaAngle = 15.0,
        ishaInterval = 0,
        methodName = "Islamic Society of North America"
    )
    val MWL = CalculationParameters(
        fajrAngle = 18.0,
        ishaAngle = 17.0,
        ishaInterval = 0,
        methodName = "Muslim World League"
    )
    val UMM_AL_QURA = CalculationParameters(
        fajrAngle = 18.5,
        ishaAngle = 0.0,
        ishaInterval = 90,
        methodName = "Umm al-Qura University, Makkah"
    )
    val EGYPTIAN = CalculationParameters(
        fajrAngle = 19.5,
        ishaAngle = 17.5,
        ishaInterval = 0,
        methodName = "Egyptian General Authority of Survey"
    )
    val SUNNI_IRAQ = CalculationParameters(
        fajrAngle = 18.0,
        ishaAngle = 18.0,
        ishaInterval = 0,
        methodName = "Sunni Endowment, Iraq"
    )
    val QATAR = CalculationParameters(
        fajrAngle = 18.0,
        ishaAngle = 0.0,
        ishaInterval = 90,
        methodName = "Qatar Awqaf"
    )
    val SINGAPORE = CalculationParameters(
        fajrAngle = 20.0,
        ishaAngle = 18.0,
        ishaInterval = 0,
        methodName = "Majlis Ugama Islam Singapura"
    )
    val FRANCE = CalculationParameters(
        fajrAngle = 12.0,
        ishaAngle = 12.0,
        ishaInterval = 0,
        methodName = "Union des Organisations Islamiques de France"
    )
    val TURKEY = CalculationParameters(
        fajrAngle = 18.0,
        ishaAngle = 17.0,
        ishaInterval = 0,
        methodName = "Diyanet İşleri Başkanlığı, Turkey"
    )
    val RUSSIA = CalculationParameters(
        fajrAngle = 16.0,
        ishaAngle = 15.0,
        ishaInterval = 0,
        methodName = "Spiritual Administration of Muslims of Russia"
    )
    val UAE = CalculationParameters(
        fajrAngle = 18.2,
        ishaAngle = 18.2,
        ishaInterval = 0,
        methodName = "General Authority of Islamic Affairs & Endowments, UAE"
    )
    val MOONSIGHTING_COMMITTEE = CalculationParameters(
        fajrAngle = 18.0,
        ishaAngle = 18.0,
        ishaInterval = 0,
        methodName = "Moonsighting Committee Worldwide"
    )
    val DUBAI = CalculationParameters(
        fajrAngle = 18.2,
        ishaAngle = 18.2,
        ishaInterval = 0,
        methodName = "The Gulf Region (Dubai)"
    )
    val KUWAIT = CalculationParameters(
        fajrAngle = 18.0,
        ishaAngle = 17.5,
        ishaInterval = 0,
        methodName = "Kuwait"
    )
    val FRANCE_15 = CalculationParameters(
        fajrAngle = 15.0,
        ishaAngle = 15.0,
        ishaInterval = 0,
        methodName = "France angle 15"
    )
    val FRANCE_18 = CalculationParameters(
        fajrAngle = 18.0,
        ishaAngle = 18.0,
        ishaInterval = 0,
        methodName = "France angle 18"
    )
    val TURKEY_EUROPE = CalculationParameters(
        fajrAngle = 18.0,
        ishaAngle = 17.0,
        ishaInterval = 0,
        methodName = "Diyanet İşleri Başkanlığı, Europe"
    )
    val TEHRAN = CalculationParameters(
        fajrAngle = 17.7,
        ishaAngle = 14.0,
        ishaInterval = 0,
        methodName = "Shia, Institute of Geophysics, University of Tehran, Iran"
    )
    val INDONESIA = CalculationParameters(
        fajrAngle = 20.0,
        ishaAngle = 18.0,
        ishaInterval = 0,
        methodName = "Kementrian Agama Republik Indonesia (KEMENAG)"
    )
    val ALGERIA = CalculationParameters(
        fajrAngle = 18.0,
        ishaAngle = 17.0,
        ishaInterval = 0,
        methodName = "Ministry of Religious Affairs and Wakfs, Algeria"
    )
    val BRUNEI = CalculationParameters(
        fajrAngle = 20.0,
        ishaAngle = 18.0,
        ishaInterval = 0,
        methodName = "Kementrian Hal Ehwal Ugama (Brunei Darussalam)"
    )

    fun getParameters(method: CalculationMethod): CalculationParameters = when (method) {
        CalculationMethod.KARACHI -> KARACHI
        CalculationMethod.JAFARI -> JAFARI
        CalculationMethod.ISNA -> ISNA
        CalculationMethod.MWL -> MWL
        CalculationMethod.UMM_AL_QURA -> UMM_AL_QURA
        CalculationMethod.EGYPTIAN -> EGYPTIAN
        CalculationMethod.SUNNI_IRAQ -> SUNNI_IRAQ
        CalculationMethod.QATAR -> QATAR
        CalculationMethod.SINGAPORE -> SINGAPORE
        CalculationMethod.FRANCE -> FRANCE
        CalculationMethod.TURKEY -> TURKEY
        CalculationMethod.RUSSIA -> RUSSIA
        CalculationMethod.UAE -> UAE
        CalculationMethod.MOONSIGHTING_COMMITTEE -> MOONSIGHTING_COMMITTEE
        CalculationMethod.DUBAI -> DUBAI
        CalculationMethod.KUWAIT -> KUWAIT
        CalculationMethod.FRANCE_15 -> FRANCE_15
        CalculationMethod.FRANCE_18 -> FRANCE_18
        CalculationMethod.TURKEY_EUROPE -> TURKEY_EUROPE
        CalculationMethod.TEHRAN -> TEHRAN
        CalculationMethod.INDONESIA -> INDONESIA
        CalculationMethod.ALGERIA -> ALGERIA
        CalculationMethod.BRUNEI -> BRUNEI
    }

    /**
     * Computes one day of prayer times for a named convention.
     *
     * @param timezoneOffset hours east of UTC for the *location* (e.g. `5.0` for
     *   Karachi, `-4.0` for New York in summer). The value offsets the UTC solar
     *   times onto the location's wall clock, as in the ArkTS implementation.
     */
    fun calculate(
        date: Date,
        latitude: Double,
        longitude: Double,
        timezoneOffset: Double,
        method: CalculationMethod,
        asrRule: AsrShadowRule = AsrShadowRule.STANDARD,
        highLatRule: HighLatitudeRule = HighLatitudeRule.NONE,
        advanced: AdvancedCalcSettings = DEFAULT_ADVANCED_CALC
    ): DailyPrayerTimes = calculateCore(
        date = date,
        latitude = latitude,
        longitude = longitude,
        timezoneOffset = timezoneOffset,
        method = method,
        params = getParameters(method),
        asrRule = asrRule,
        highLatRule = highLatRule,
        advanced = advanced
    )

    /**
     * Same engine, but driven by explicit [CalculationParameters] instead of a
     * named convention.
     *
     * This overload exists for the custom-angle surface (`calc_custom_fajr`,
     * `calc_custom_isha`, `calc_custom_isha_interval`). In the shipping ArkTS
     * build the `Custom` convention has been removed from [CalculationMethod]
     * and the calculator only ever reads `getParameters(method)`; the three
     * preferences keys are retained for forward compatibility and are never
     * read by the engine itself. Nothing here changes behaviour for a named
     * method: the method-specific rules (Diyanet temkin, Jafari maghrib,
     * Umm al-Qura Ramadan extension, Moonsighting shafaq) only fire for a
     * [CalculationMethod].
     *
     * Callers that want user-defined angles read the three
     * [StorageKeys.CUSTOM_FAJR_ANGLE] / [StorageKeys.CUSTOM_ISHA_ANGLE] /
     * [StorageKeys.CUSTOM_ISHA_INTERVAL] preferences, build a
     * [CalculationParameters] and call this function.
     */
    fun calculateWithParameters(
        date: Date,
        latitude: Double,
        longitude: Double,
        timezoneOffset: Double,
        params: CalculationParameters,
        asrRule: AsrShadowRule = AsrShadowRule.STANDARD,
        highLatRule: HighLatitudeRule = HighLatitudeRule.NONE,
        advanced: AdvancedCalcSettings = DEFAULT_ADVANCED_CALC
    ): DailyPrayerTimes = calculateCore(
        date = date,
        latitude = latitude,
        longitude = longitude,
        timezoneOffset = timezoneOffset,
        method = null,
        params = params,
        asrRule = asrRule,
        highLatRule = highLatRule,
        advanced = advanced
    )

    /**
     * The ArkTS convenience wrapper used by `HomeController`.
     *
     * Deviation from HarmonyOS: the original resolved the *location's* zone via
     * `TimezoneResolver.effectiveOffsetForLocation(lat, lng, date)`, which looks
     * the coordinates up in `OfflineCityLookup` / `CountryTimezoneTable` and
     * falls back to the device zone when the two agree to within 15 minutes.
     * Those tables belong to the location module, which is not part of this
     * port, so this overload uses the device zone only.
     *
     * When the Android location module lands, callers should compute the offset
     * with it and call [calculate] directly (that is exactly what the original
     * did for every other path); this function then becomes redundant but stays
     * behaviourally defined for the device's own zone.
     */
    fun calculateWithDeviceTimezone(
        date: Date,
        latitude: Double,
        longitude: Double,
        method: CalculationMethod,
        asrRule: AsrShadowRule = AsrShadowRule.STANDARD,
        highLatRule: HighLatitudeRule = HighLatitudeRule.NONE,
        advanced: AdvancedCalcSettings = DEFAULT_ADVANCED_CALC
    ): DailyPrayerTimes {
        val effectiveOffset = deviceTimezoneOffsetHours(date)
        return calculate(
            date = date,
            latitude = latitude,
            longitude = longitude,
            timezoneOffset = effectiveOffset,
            method = method,
            asrRule = asrRule,
            highLatRule = highLatRule,
            advanced = advanced
        )
    }

    /**
     * UTC offset of the device's current zone, in hours east, for [date].
     *
     * ArkTS equivalent: `-date.getTimezoneOffset() / 60`.
     */
    private fun deviceTimezoneOffsetHours(date: Date): Double {
        val millisEast = TimeZone.getDefault().getOffset(date.time)
        return millisEast.toDouble() / 3_600_000.0
    }

    // ============================================================
    // CORE
    // ============================================================

    /**
     * @param method `null` means "custom parameters": no convention-specific
     *   adjustment (temkin, Jafari maghrib, Ramadan interval, shafaq) applies.
     */
    private fun calculateCore(
        date: Date,
        latitude: Double,
        longitude: Double,
        timezoneOffset: Double,
        method: CalculationMethod?,
        params: CalculationParameters,
        asrRule: AsrShadowRule,
        highLatRule: HighLatitudeRule,
        advanced: AdvancedCalcSettings
    ): DailyPrayerTimes {
        // --- Diyanet (Turkey) Temkin Offsets & Constraints ---
        var effectiveAsrRule = asrRule
        var sunriseAdjust = 0
        var dhuhrAdjust = 0
        var asrAdjust = 0
        var maghribAdjust = 0

        if (method == CalculationMethod.TURKEY || method == CalculationMethod.TURKEY_EUROPE) {
            effectiveAsrRule = AsrShadowRule.STANDARD
            sunriseAdjust = -7
            dhuhrAdjust = 5
            asrAdjust = 4
            maghribAdjust = 7
        }

        // --- Jafari / Tehran Maghrib Rule ---
        val isJafari = method == CalculationMethod.JAFARI || method == CalculationMethod.TEHRAN

        // --- Umm al-Qura Ramadan Rule ---
        var effectiveIshaInterval = params.ishaInterval
        if (method == CalculationMethod.UMM_AL_QURA) {
            // The user's Hijri offset shifts their entire Hijri calendar.
            // Apply it here so that the "Ramadan" window during which Isha
            // is extended matches the month the user actually sees on the
            // Home header and the calendar page. Without this, a user who
            // has offset +2 would see Isha at 90 min for 2–3 days after
            // their own 1 Ramadan, until Umm al-Qura catches up.
            var offsetDays = 0
            try {
                // ArkTS read this from AppStorage; on Android the in-memory
                // value lives in the SharedPreferences-backed PreferencesHelper.
                val stored = PreferencesHelper.getNumber(StorageKeys.HIJRI_OFFSET, 0f)
                if (!stored.isNaN()) {
                    offsetDays = stored.toInt()
                }
            } catch (ignored: Throwable) {
                // PreferencesHelper unavailable (e.g. a pure-JVM unit test that
                // never called init()) — default to zero.
            }

            val shifted = Date(date.time)
            shifted.setDate(shifted.getDate() + offsetDays)

            if (hijriMonthFor(shifted) == 9) {
                effectiveIshaInterval = 120 // 90 + 30 min
            }
        }

        val solarPos = getSolarPosition(date)
        val dec = solarPos.declination
        val eot = solarPos.equationOfTime

        val dhuhrUTC = 12 - (longitude / 15) - (eot / 60)
        val dhuhr = dateFromUTCHours(date, dhuhrUTC + timezoneOffset)

        val sunHorizonAltitude = -0.833
        val sunriseUTC = calculateTimeForAltitude(
            date, latitude, longitude, dec, eot, sunHorizonAltitude, false
        )
        val sunrise = dateFromUTCHours(date, sunriseUTC + timezoneOffset)

        val sunsetUTC = calculateTimeForAltitude(
            date, latitude, longitude, dec, eot, sunHorizonAltitude, true
        )
        val sunset = dateFromUTCHours(date, sunsetUTC + timezoneOffset)

        var effectiveIshaAngle = params.ishaAngle
        if (method == CalculationMethod.MOONSIGHTING_COMMITTEE) {
            if (advanced.shafaq == Shafaq.AHMER) {
                effectiveIshaAngle -= 1
            } else if (advanced.shafaq == Shafaq.ABYAD) {
                effectiveIshaAngle += 1
            }
        }

        val fajrReachable = isAngleReachable(latitude, dec, -params.fajrAngle)
        val ishaReachable = if (effectiveIshaInterval == 0) {
            isAngleReachable(latitude, dec, -effectiveIshaAngle)
        } else {
            false
        }

        // Tomorrow's solar position
        val tomorrow = Date(date.time)
        tomorrow.setDate(tomorrow.getDate() + 1)
        val tomorrowSolarPos = getSolarPosition(tomorrow)
        val tomorrowSunriseUTC = calculateTimeForAltitude(
            tomorrow, latitude, longitude, tomorrowSolarPos.declination, tomorrowSolarPos.equationOfTime,
            sunHorizonAltitude, false
        )
        val tomorrowSunrise = dateFromUTCHours(tomorrow, tomorrowSunriseUTC + timezoneOffset)

        // Night length is from today's standard sunset to tomorrow's standard sunrise
        val nightMs = tomorrowSunrise.time - sunset.time

        val tomorrowFajr: Date
        if (fajrReachable) {
            val tomorrowFajrUTC = calculateTimeForAltitude(
                tomorrow, latitude, longitude, tomorrowSolarPos.declination, tomorrowSolarPos.equationOfTime,
                -params.fajrAngle, false
            )
            tomorrowFajr = dateFromUTCHours(tomorrow, tomorrowFajrUTC + timezoneOffset)
        } else {
            tomorrowFajr = applyHighLatFallback(tomorrowSunrise, nightMs, params.fajrAngle, highLatRule, true)
        }

        // ---- Fajr ----
        val fajr: Date
        val fajrPolarUTC = if (fajrReachable) {
            null
        } else {
            calculatePolarFallback(
                date, latitude, longitude, -params.fajrAngle, false, dec, eot, advanced.polarResolution
            )
        }

        if (fajrPolarUTC != null) {
            fajr = dateFromUTCHours(date, fajrPolarUTC + timezoneOffset)
        } else if (fajrReachable) {
            val fajrUTC = calculateTimeForAltitude(
                date, latitude, longitude, dec, eot, -params.fajrAngle, false
            )
            fajr = dateFromUTCHours(date, fajrUTC + timezoneOffset)
        } else {
            // The sun never reaches the Fajr altitude today and no polar
            // resolution applies. Taking the raw (clamped) hour angle here would
            // put Fajr at solar noon, which then jumps by hours on the day the
            // angle becomes unreachable. Fall back to the middle of the night
            // when the user selected no rule; an explicit rule is used as-is.
            val rule = if (highLatRule == HighLatitudeRule.NONE) {
                HighLatitudeRule.MIDDLE_OF_NIGHT
            } else {
                highLatRule
            }
            fajr = applyHighLatFallback(sunrise, nightMs, params.fajrAngle, rule, true)
        }

        // ---- Asr ----
        //
        // Unlike Fajr and Isha, Asr's target altitude is derived from
        // the shadow rule and the day's declination, so its reachability
        // varies with latitude and season. When the sun never climbs to
        // the Asr altitude (extreme latitudes in winter), the raw
        // calculateTimeForAltitude() clamps cosHA to ±1 and returns a
        // meaningless time near sunrise or noon. Guard the same way Fajr
        // and Isha do.
        val asrAltitude = calculateAsrAltitude(latitude, dec, effectiveAsrRule)
        val asrReachable = isAngleReachable(latitude, dec, asrAltitude)

        val asr: Date
        if (asrReachable) {
            val asrUTC = calculateTimeForAltitude(
                date, latitude, longitude, dec, eot, asrAltitude, true
            )
            asr = dateFromUTCHours(date, asrUTC + timezoneOffset)
        } else {
            // 1. Preferred fallback — use the user's polar resolution
            //    (Aqrab al-Balad or Aqrab al-Yaum) to find a reference
            //    latitude/day where the Asr altitude is reachable.
            val asrPolarUTC = calculatePolarFallback(
                date, latitude, longitude, asrAltitude, true, dec, eot, advanced.polarResolution
            )

            if (asrPolarUTC != null) {
                asr = dateFromUTCHours(date, asrPolarUTC + timezoneOffset)
            } else {
                // 2. Last resort — place Asr at two-thirds of the
                //    Dhuhr → sunset interval. This preserves the correct
                //    ordering (Dhuhr < Asr < Maghrib) at every latitude
                //    without requiring a "night" quantity for the
                //    afternoon prayer.
                val dhuhrMs = dhuhr.time
                val sunsetMs = sunset.time
                asr = Date((dhuhrMs + (sunsetMs - dhuhrMs) * (2.0 / 3.0)).toLong())
            }
        }

        // ---- Maghrib ----
        val maghrib: Date
        val maghribReachable = isAngleReachable(latitude, dec, -4.0)
        if (isJafari) {
            if (maghribReachable) {
                val maghribUTC = calculateTimeForAltitude(
                    date, latitude, longitude, dec, eot, -4.0, true
                )
                maghrib = dateFromUTCHours(date, maghribUTC + timezoneOffset)
            } else {
                maghrib = applyHighLatFallback(sunset, nightMs, 4.0, highLatRule, false)
            }
        } else {
            maghrib = Date(sunset.time)
        }

        // Apply Diyanet Temkin offsets to sunset-side timings FIRST so
        // that any interval-based Isha (Umm al-Qura, Qatar, custom)
        // measures from the *adjusted* maghrib. Ordering matters here:
        // a Turkey-style temkin adds `maghribAdjust` minutes to
        // maghrib, and Isha should track that shift if the user has
        // additionally chosen an interval-based method.
        sunrise.setMinutes(sunrise.getMinutes() + sunriseAdjust)
        dhuhr.setMinutes(dhuhr.getMinutes() + dhuhrAdjust)
        asr.setMinutes(asr.getMinutes() + asrAdjust)
        maghrib.setMinutes(maghrib.getMinutes() + maghribAdjust)

        // ---- Isha ----
        // Now maghrib already carries any temkin adjustment, so
        // maghrib + interval produces the correct Isha for
        // interval-based methods.
        val isha: Date
        if (effectiveIshaInterval > 0) {
            isha = Date(maghrib.time + effectiveIshaInterval * 60L * 1000L)
        } else {
            val ishaPolarUTC = if (ishaReachable) {
                null
            } else {
                calculatePolarFallback(
                    date, latitude, longitude, -effectiveIshaAngle, true, dec, eot,
                    advanced.polarResolution
                )
            }

            if (ishaPolarUTC != null) {
                isha = dateFromUTCHours(date, ishaPolarUTC + timezoneOffset)
            } else if (ishaReachable) {
                val ishaUTC = calculateTimeForAltitude(
                    date, latitude, longitude, dec, eot, -effectiveIshaAngle, true
                )
                isha = dateFromUTCHours(date, ishaUTC + timezoneOffset)
            } else {
                // Same guard as Fajr: the clamped hour angle would place Isha at
                // solar midnight. Fall back to the middle of the night when the
                // user selected no high-latitude rule.
                val rule = if (highLatRule == HighLatitudeRule.NONE) {
                    HighLatitudeRule.MIDDLE_OF_NIGHT
                } else {
                    highLatRule
                }
                isha = applyHighLatFallback(maghrib, nightMs, effectiveIshaAngle, rule, false)
            }
        }

        // ---- Imsak (Fajr − 10 min) ----
        val imsak = Date(fajr.time)
        imsak.setMinutes(imsak.getMinutes() - 10)

        // ---- Night divisions ----
        val isJafariMidnight = advanced.midnight == MidnightMethod.JAFARI || isJafari
        val nightEnd: Date = if (isJafariMidnight) tomorrowFajr else tomorrowSunrise

        val maghribMin = maghrib.getHours() * 60 + maghrib.getMinutes()
        var nightEndMin = nightEnd.getHours() * 60 + nightEnd.getMinutes()
        if (nightEndMin < maghribMin) {
            nightEndMin += 24 * 60
        }

        val nightDuration = nightEndMin - maghribMin
        val firstThirdMin = Math.round(maghribMin + nightDuration / 3.0).toInt()
        val midnightMin = Math.round(maghribMin + nightDuration / 2.0).toInt()
        val lastThirdMin = Math.round(maghribMin + (2 * nightDuration) / 3.0).toInt()

        val firstThird = minutesToDate(date, firstThirdMin)
        val midnight = minutesToDate(date, midnightMin)
        val lastThird = minutesToDate(date, lastThirdMin)

        // ---- Rounding ----
        val roundFn = rounderFor(advanced.rounding)

        return DailyPrayerTimes(
            fajr = roundFn(fajr),
            dhuhr = roundFn(dhuhr),
            asr = roundFn(asr),
            maghrib = roundFn(maghrib),
            isha = roundFn(isha),
            sunrise = roundFn(sunrise),
            sunset = roundFn(sunset),
            imsak = roundFn(imsak),
            firstThird = roundFn(firstThird),
            midnight = roundFn(midnight),
            lastThird = roundFn(lastThird),
            fajrPreferredUntil = roundFn(sunrise),

            dhuhrPreferredUntil = roundFn(asr),

            asrPreferredUntil = roundFn(maghrib),

            maghribPreferredUntil = roundFn(isha),

            ishaPreferredUntil = roundFn(midnight),

            fajrValidUntil = roundFn(sunrise),

            dhuhrValidUntil = roundFn(maghrib),

            asrValidUntil = roundFn(maghrib),

            maghribValidUntil = roundFn(isha),

            ishaValidUntilMidnight = roundFn(midnight),

            ishaValidUntilFajr = roundFn(tomorrowFajr),
            date = Date(date.time),
            methodUsed = params.methodName,
            asrRuleUsed = if (effectiveAsrRule == AsrShadowRule.STANDARD) "Standard" else "Hanafi"
        )
    }

    fun getPreferredPrayerWindowEnd(
        prayerName: String,
        times: DailyPrayerTimes
    ): String {

        return when (prayerName.lowercase()) {

            "fajr" ->
                times.fajrPreferredUntil

            "dhuhr", "zuhr", "jummah", "jumuah" ->
                times.dhuhrPreferredUntil

            "asr" ->
                times.asrPreferredUntil

            "maghrib" ->
                times.maghribPreferredUntil

            "isha" ->
                times.ishaPreferredUntil

            else ->
                ""
        }
    }

    fun getPrayerWindowEnd(
        prayerName: String,
        times: DailyPrayerTimes,
        validityPolicy: PrayerValidityPolicy = PrayerValidityPolicy.STANDARD
    ): String {
        return when (prayerName.trim().lowercase()) {
            "fajr" -> times.fajrValidUntil
            "dhuhr", "zuhr", "jummah", "jumuah" -> times.dhuhrValidUntil
            "asr" -> times.asrValidUntil
            "maghrib" -> times.maghribValidUntil
            "isha" -> if (validityPolicy == PrayerValidityPolicy.EXTENDED_TO_FAJR) {
                times.ishaValidUntilFajr
            } else {
                times.ishaValidUntilMidnight
            }
            else -> ""
        }
    }

    fun isPrayerWindowExpired(
        prayerName: String,
        currentTime: String,
        times: DailyPrayerTimes,
        validityPolicy: PrayerValidityPolicy = PrayerValidityPolicy.STANDARD
    ): Boolean {
        val normalized = prayerName.trim().lowercase()
        val expiryTime = getPrayerWindowEnd(normalized, times, validityPolicy)
        if (expiryTime.isBlank()) return false

        val prayerStart = when (normalized) {
            "fajr" -> times.fajr
            "dhuhr", "zuhr", "jummah", "jumuah" -> times.dhuhr
            "asr" -> times.asr
            "maghrib" -> times.maghrib
            "isha" -> times.isha
            else -> return false
        }

        val start = timeToMinutes(prayerStart)
        var expiry = timeToMinutes(expiryTime)
        var current = timeToMinutes(currentTime)
        if (expiry < start) expiry += 24 * 60
        if (current < start) current += 24 * 60
        return current >= expiry
    }

    // ============================================================
    // HIJRI MONTH
    // ============================================================

    /**
     * Hijri month number for a Gregorian date.
     *
     * Uses the *user's selected Hijri engine* through `HijriEngineResolver`, which
     * is exactly what the ArkTS calculator does:
     *
     * ```
     * const hijri = HijriEngineResolver.current().toHijri(shifted);
     * if (hijri !== null && hijri.month === 9) effectiveIshaInterval = 120;
     * ```
     *
     * An earlier revision of this port inlined the arithmetical (tabular)
     * conversion because the Hijri module had not been ported yet. That made the
     * Ramadan window disagree with the user's own calendar by a day or two a year
     * — Isha 30 minutes off on those days — so it now resolves through the same
     * engine the calendar page shows.
     */
    private fun hijriMonthFor(date: Date): Int {
        val localDate = java.time.Instant.ofEpochMilli(date.time)
            .atZone(java.time.ZoneId.systemDefault())
            .toLocalDate()
        return com.siratcompanion.android.hijricalendar.HijriEngineResolver.current()
            .toHijri(localDate)
            ?.month
            ?: 0
    }

    // ============================================================
    // POLAR RESOLUTION
    // ============================================================

    private fun isAngleReachable(latitude: Double, declinationDeg: Double, altitudeDeg: Double): Boolean {
        val rad = PI / 180
        val cosHA = (sin(altitudeDeg * rad) - sin(latitude * rad) * sin(declinationDeg * rad)) /
            (cos(latitude * rad) * cos(declinationDeg * rad))
        return cosHA >= -1 && cosHA <= 1
    }

    private fun applyHighLatFallback(
        base: Date,
        nightMs: Long,
        angle: Double,
        rule: HighLatitudeRule,
        goBackward: Boolean
    ): Date {
        var factor = 0.0
        if (rule == HighLatitudeRule.MIDDLE_OF_NIGHT) {
            factor = 1.0 / 2.0
        } else if (rule == HighLatitudeRule.ONE_SEVENTH) {
            factor = 1.0 / 7.0
        } else if (rule == HighLatitudeRule.ANGLE_BASED || rule == HighLatitudeRule.PROPORTIONAL_DEPRESSION) {
            factor = angle / 60.0
        }

        val portionMs = nightMs * factor
        return Date((base.time + if (goBackward) -portionMs else portionMs).toLong())
    }

    private fun calculateAtAqrabBaladLatitude(
        date: Date,
        latitude: Double,
        longitude: Double,
        targetAltitudeDeg: Double,
        isAfternoon: Boolean,
        declinationDeg: Double,
        equationOfTimeMinutes: Double
    ): Double? {
        if (!isAngleReachable(0.0, declinationDeg, targetAltitudeDeg)) {
            return null
        }

        val equatorward = if (latitude >= 0) 1.0 else -1.0
        val step = 0.5
        var refLat = latitude - equatorward * step
        while (abs(refLat) > 0.001) {
            if (isAngleReachable(refLat, declinationDeg, targetAltitudeDeg)) {
                return calculateTimeForAltitude(
                    date, refLat, longitude, declinationDeg, equationOfTimeMinutes, targetAltitudeDeg, isAfternoon
                )
            }
            refLat -= equatorward * step
        }
        return null
    }

    private fun calculateAtAqrabYaum(
        date: Date,
        latitude: Double,
        longitude: Double,
        targetAltitudeDeg: Double,
        isAfternoon: Boolean
    ): Double? {
        val msPerDay = 86_400_000L
        val maxDays = 183
        for (offset in 1..maxDays) {
            for (direction in intArrayOf(1, -1)) {
                val probe = Date(date.time + direction * offset * msPerDay)
                val solar = getSolarPosition(probe)
                if (isAngleReachable(latitude, solar.declination, targetAltitudeDeg)) {
                    return calculateTimeForAltitude(
                        probe, latitude, longitude, solar.declination, solar.equationOfTime,
                        targetAltitudeDeg, isAfternoon
                    )
                }
            }
        }
        return null
    }

    private fun calculatePolarFallback(
        date: Date,
        latitude: Double,
        longitude: Double,
        targetAltitudeDeg: Double,
        isAfternoon: Boolean,
        declinationDeg: Double,
        equationOfTimeMinutes: Double,
        polarResolution: PolarResolution
    ): Double? {
        if (polarResolution == PolarResolution.AQRAB_BALAD) {
            return calculateAtAqrabBaladLatitude(
                date, latitude, longitude, targetAltitudeDeg, isAfternoon, declinationDeg, equationOfTimeMinutes
            )
        }
        if (polarResolution == PolarResolution.AQRAB_YAUM) {
            return calculateAtAqrabYaum(date, latitude, longitude, targetAltitudeDeg, isAfternoon)
        }
        return null
    }

    // ============================================================
    // HELPERS
    // ============================================================

    private fun rounderFor(method: RoundingMethod): (Date) -> String = when (method) {
        RoundingMethod.UP -> { d: Date -> formatTimeUp(d) }
        RoundingMethod.NONE -> { d: Date -> formatTimeExact(d) }
        RoundingMethod.NEAREST -> { d: Date -> formatTime(d) }
    }

    private fun formatTime(date: Date): String {
        val rounded = Date(date.time + 30000)
        var hours = rounded.getHours()
        val minutes = rounded.getMinutes()
        val ampm = if (hours >= 12) "PM" else "AM"
        hours %= 12
        if (hours == 0) {
            hours = 12
        }
        return "$hours:${minutes.toString().padStart(2, '0')} $ampm"
    }

    /**
     * Round up to the next full minute.
     *
     * A prayer time that landed at 5:23:00 stays 5:23; one that landed
     * at 5:23:01 becomes 5:24. The prior implementation bumped the
     * minute then handed the bumped Date back to formatTime(), which
     * adds a further 30 s — over-rounding to 5:25 for the 5:23:30 case.
     * Using formatTimeExact() prevents the double bump.
     */
    private fun formatTimeUp(date: Date): String {
        val d = Date(date.time)
        if (d.getSeconds() > 0) {
            d.setMinutes(d.getMinutes() + 1)
            d.setSeconds(0)
            // ArkTS `setSeconds(0, 0)` cleared seconds *and* milliseconds.
            // java.util.Date has no millisecond setter, so drop them from the
            // epoch value directly (floor-based, so it is safe for any sign).
            d.time = Math.floorDiv(d.time, 1000L) * 1000L
        }
        return formatTimeExact(d)
    }

    private fun formatTimeExact(date: Date): String {
        var hours = date.getHours()
        val minutes = date.getMinutes()
        val ampm = if (hours >= 12) "PM" else "AM"
        hours %= 12
        if (hours == 0) {
            hours = 12
        }
        return "$hours:${minutes.toString().padStart(2, '0')} $ampm"
    }

    private fun getSolarPosition(date: Date): SolarPosition {
        val jd = calculateJulianDay(date)
        val daysSinceJ2000 = jd - Astronomy.J2000
        val meanAnomaly = normalizeAngle(
            Astronomy.MEAN_ANOMALY_2000 + Astronomy.MEAN_ANOMALY_RATE * daysSinceJ2000
        )
        val meanLongitude = normalizeAngle(
            Astronomy.MEAN_LONGITUDE_2000 + Astronomy.MEAN_LONGITUDE_RATE * daysSinceJ2000
        )
        val t = daysSinceJ2000 / 36525
        val mRad = meanAnomaly * PI / 180
        val eqCenter = (1.914602 - 0.004817 * t - 0.000014 * t * t) * sin(mRad) +
            (0.019993 - 0.000101 * t) * sin(2 * mRad) +
            0.000289 * sin(3 * mRad)
        val eclipticLongitude = meanLongitude + eqCenter
        val obliquity = Astronomy.OBLIQUITY_2000 - 0.0130042 * t
        val eclRad = eclipticLongitude * PI / 180
        val oblRad = obliquity * PI / 180
        val dec = asin(sin(eclRad) * sin(oblRad)) * 180 / PI
        val ra = atan2(sin(eclRad) * cos(oblRad), cos(eclRad)) * 180 / PI
        var diffDeg = meanLongitude - ra
        diffDeg -= 360 * Math.round(diffDeg / 360)
        return SolarPosition(declination = dec, equationOfTime = 4 * diffDeg)
    }

    private fun calculateJulianDay(date: Date): Double {
        // java.util.Date only exposes *local* field accessors, so the UTC year /
        // month / day / time-of-day the formula needs are read through a UTC
        // Calendar. (The ArkTS code used getUTC*().)
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        calendar.timeInMillis = date.time

        var year = calendar.get(Calendar.YEAR)
        var month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH) +
            calendar.get(Calendar.HOUR_OF_DAY) / 24.0 +
            calendar.get(Calendar.MINUTE) / 1440.0 +
            calendar.get(Calendar.SECOND) / 86400.0

        if (month <= 2) {
            year -= 1
            month += 12
        }
        val a = floor(year / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (year + 4716)) + floor(30.6001 * (month + 1)) + day + b - 1524.5
    }

    private fun normalizeAngle(degrees: Double): Double {
        var angle = degrees % 360
        if (angle < 0) {
            angle += 360
        }
        return angle
    }

    private fun calculateTimeForAltitude(
        date: Date,
        latitude: Double,
        longitude: Double,
        declinationDeg: Double,
        equationOfTimeMinutes: Double,
        targetAltitudeDeg: Double,
        isAfternoon: Boolean
    ): Double {
        val rad = PI / 180
        val cosHA = (sin(targetAltitudeDeg * rad) - sin(latitude * rad) * sin(declinationDeg * rad)) /
            (cos(latitude * rad) * cos(declinationDeg * rad))
        val clampedCosHA = maxOf(-1.0, minOf(1.0, cosHA))
        var haDeg = acos(clampedCosHA) * 180 / PI
        if (!isAfternoon) {
            haDeg = -haDeg
        }
        val solarNoonUTC = 12 - (longitude / 15) - (equationOfTimeMinutes / 60)
        return solarNoonUTC + (haDeg / 15)
    }

    private fun calculateAsrAltitude(
        latitude: Double,
        declinationDeg: Double,
        rule: AsrShadowRule
    ): Double {
        val rad = PI / 180
        val delta = abs(latitude * rad - declinationDeg * rad)
        return atan(1.0 / (rule.value.toDouble() + tan(delta))) * 180 / PI
    }

    private fun dateFromUTCHours(date: Date, utcHours: Double): Date {
        // Compute total minutes first so a rounding that lands on a
        // 60-minute boundary is handled by integer arithmetic rather
        // than by relying on the date setter's implicit hour overflow.
        // utcHours is bounded by the caller to roughly [0, 24], so
        // totalMinutes is [0, 1440]; setting the minute field to N >= 1440
        // rolls over into the next day, which matches the ArkTS
        // setHours(0, N, 0, 0) behaviour for the "solar noon spills past
        // midnight" case.
        val totalMinutes = Math.round(utcHours * 60).toInt()
        val result = Date(date.time)
        result.setHours(0)
        result.setMinutes(totalMinutes)
        result.setSeconds(0)
        // ArkTS setHours(0, minutes, 0, 0) also zeroed milliseconds.
        result.time = Math.floorDiv(result.time, 1000L) * 1000L
        return result
    }

    private fun minutesToDate(baseDate: Date, totalMinutes: Int): Date {
        val result = Date(baseDate.time)
        result.setHours(0)
        result.setMinutes(0)
        result.setSeconds(0)
        result.time = Math.floorDiv(result.time, 1000L) * 1000L
        result.setMinutes(totalMinutes)
        return result
    }

    fun timeToMinutes(time: String): Int {
        val value = time.trim()

        if (value.isBlank() || value == "--:--") {
            return 0
        }

        val parts = value.split(
            regex = Regex("\\s+"),
            limit = 2
        )

        val hourMinute = parts[0].split(":")

        if (hourMinute.size != 2) {
            return 0
        }

        var hour = hourMinute[0].toIntOrNull()
            ?: return 0

        val minute = hourMinute[1].toIntOrNull()
            ?: return 0

        if (minute !in 0..59) {
            return 0
        }

        if (parts.size == 2) {
            when (parts[1].uppercase(Locale.US)) {
                "PM" -> {
                    if (hour != 12) {
                        hour += 12
                    }
                }

                "AM" -> {
                    if (hour == 12) {
                        hour = 0
                    }
                }

                else -> return 0
            }
        }

        if (hour !in 0..23) {
            return 0
        }

        return hour * 60 + minute
    }
}
