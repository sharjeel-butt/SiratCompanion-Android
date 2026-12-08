
// app/src/main/java/com/siratcompanion/android/prayer/HomeController.kt
//
// Ported 1:1 from entry/src/main/ets/prayer/HomeController.ets.
//
// ============================================================================
// TIMEZONE — THE ONE DEPENDENCY SHAPE THAT CHANGED
// ============================================================================
//
// The ArkTS original calls `PrayerTimeCalculator.calculateWithDeviceTimezone()`
// for every calculation. Despite the name, that wrapper resolved the
// **location's** offset — `TimezoneResolver.effectiveOffsetForLocation(lat, lng,
// date)` — and passed it into `calculate()`. The already-ported Kotlin
// `calculateWithDeviceTimezone()` documents that it cannot honour that (the
// location tables were out of its slice) and uses the device zone instead; the
// port brief is explicit that the device timezone must never be used for prayer
// times.
//
// Every call site below therefore does what the ArkTS wrapper did, explicitly:
//
//     PrayerTimeCalculator.calculate(
//         date, latitude, longitude,
//         TimezoneResolver.effectiveOffsetForLocation(latitude, longitude, date),
//         method, asrRule, highLatRule, advanced)
//
// so the engine's input is the location's effective offset for that day,
// including the day's DST phase. `calculateWithDeviceTimezone` is deliberately
// not called anywhere in this port.
//
// ============================================================================
// LOCALIZATION
// ============================================================================
//
// `L.get('manual_location')`, `L.get('default_location')` and
// `L.get('set_manual_location')` are the only localized strings this file needs,
// and `L.current()` is only used to pick a city-name translation. Following the
// port brief, no localization helper is imported: [loadLocationForMode] and
// [loadTodaySnapshot] take
//
//     language: String = "en"          // L.current() equivalent
//     localize: (String) -> String = { it }
//
// A screen passes `language = L.current(), localize = { key -> L.get(key) }`.
// The default returns the key (`manual_location`), which is the documented
// no-catalogue fallback and is never a crash.
//
// ============================================================================
// OTHER NOTES
// ============================================================================
//
//  * Nothing here imports `android.*` or Compose; the file is unit-testable on
//    the JVM with only `java.util.*` plus the ported modules.
//  * [loadTodaySnapshot] is an Android-only convenience added for the deliverable
//    "one call from a screen to today's snapshot". It composes the ported steps
//    in the same order `HomePage`/`Prayer` used them and changes no rule; every
//    individual function below is the exact ArkTS port and remains callable on
//    its own.

package com.siratcompanion.android.prayer

import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.location.FALLBACK_LOCATION
import com.siratcompanion.android.location.LocationCache
import com.siratcompanion.android.location.OfflineCityLookup
import com.siratcompanion.android.location.TimezoneResolver
import com.siratcompanion.android.settings.LoadedSettings
import com.siratcompanion.android.settings.LocationMode
import com.siratcompanion.android.settings.PrayerOffsets
import com.siratcompanion.android.settings.SettingsHelper
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The five prayer rows plus the extra-timing rows for one day, ported from the
 * ArkTS `HomePrayerSnapshot` interface.
 *
 * `buildPrayersForDate` always returns an empty `extras` list (the ArkTS original
 * allocated `emptyExtras`), because the Home screen renders the two lists from
 * separate calls.
 */
data class HomePrayerSnapshot(
    val prayers: List<PrayerModel>,
    val extras: List<ExtraTiming>
)

/**
 * The current/next pair shown in the Home header, ported from the ArkTS
 * `HomeHeaderSnapshot` interface.
 *
 * The em-dash / `--:--` sentinels are the ArkTS fallbacks for "no current" and
 * "no next".
 */
data class HomeHeaderSnapshot(
    val currentName: String,
    val currentTime: String,

    val nextName: String,
    val nextTime: String,

    val currentPrayerValidUntil: String,
    val currentPrayerPreferredUntil: String,
    val currentPrayerValidUntilTomorrow: Boolean
)


/**
 * The resolved display location, ported from the ArkTS `HomeLocationSnapshot`
 * interface.
 */
data class HomeLocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val displayName: String,
    val isManual: Boolean
)

/** The next upcoming prayer or timing, ported from the ArkTS `NextEventInfo`. */
data class NextEventInfo(
    val name: String,
    val time: String
)

/**
 * Everything the Home dashboard needs for today, produced by
 * [HomeController.loadTodaySnapshot].
 *
 * Android-only aggregate: each field is the output of a ported ArkTS function, in
 * the order the Home page composed them.
 *
 * @param dateKey the device-local `YYYY-MM-DD` whose check state was applied.
 * @param location the coordinates and label currently in effect.
 * @param prayers the five rows with times, Friday naming, persisted checkmarks
 *   and computed statuses.
 * @param extras the extra-timing rows with times (imsak, sunrise, sunset, first
 *   third, midnight, last third).
 * @param header current/next pair; `null` when no location is resolved.
 * @param offsets the offsets that were applied, for the settings sheet.
 * @param settings method / Asr rule / source / visibility flags.
 * @param highLatRule the high-latitude rule that was applied.
 * @param advanced rounding / midnight / polar / shafaq settings that were applied.
 */
data class HomeTodaySnapshot(
    val dateKey: String,
    val location: HomeLocationSnapshot,
    val prayers: List<PrayerModel>,
    val extras: List<ExtraTiming>,
    val header: HomeHeaderSnapshot?,
    val offsets: PrayerOffsets,
    val settings: LoadedSettings,
    val highLatRule: HighLatitudeRule,
    val advanced: AdvancedCalcSettings
)

/** One dated point on the -1/0/+1-day timeline. */
private data class TimelineEvent(
    val name: String,
    val time: Date
)

private const val MS_PER_DAY = 86_400_000L

/** Language tag used when a caller does not pass one (`L.DEFAULT_LANGUAGE`). */
private const val DEFAULT_LANGUAGE = "en"

/**
 * Builds every snapshot the prayer screens and the Home dashboard render.
 *
 * ArkTS `class HomeController { static ... }` → Kotlin `object HomeController`.
 */
object HomeController {

    // ============================================================
    // TEMPLATES
    // ============================================================
    //
    // Android-only: the ArkTS Home page built these two arrays inline in
    // `aboutToAppear`/`refreshHeader`, and `Prayer.ets` held them as `@State`
    // initialisers. Lifting them here lets a screen call [loadTodaySnapshot]
    // with no arguments while keeping the exact ids, names and Arabic labels
    // from the original. `icon` stays null: the ArkTS values were ArkUI
    // `Resource` handles, and drawable ids are the UI layer's concern.

    /** The five obligatory prayers, in order, with `--:--` placeholder times. */
    val DEFAULT_PRAYER_TEMPLATE: List<PrayerModel> = listOf(
        PrayerModel(
            id = "fajr",
            name = "Fajr",
            arabicName = "الفجر",
            time = "--:--",
            status = PrayerStatus.ABBREVIATION,
            checked = false
        ),
        PrayerModel(
            id = "dhuhr",
            name = "Dhuhr",
            arabicName = "الظهر",
            time = "--:--",
            status = PrayerStatus.ABBREVIATION,
            checked = false
        ),
        PrayerModel(
            id = "asr",
            name = "Asr",
            arabicName = "العصر",
            time = "--:--",
            status = PrayerStatus.ABBREVIATION,
            checked = false
        ),
        PrayerModel(
            id = "maghrib",
            name = "Maghrib",
            arabicName = "المغرب",
            time = "--:--",
            status = PrayerStatus.ABBREVIATION,
            checked = false
        ),
        PrayerModel(
            id = "isha",
            name = "Isha",
            arabicName = "العشاء",
            time = "--:--",
            status = PrayerStatus.ABBREVIATION,
            checked = false
        )
    )

    /** The six extra timings, in the order the prayer timeline shows them. */
    val DEFAULT_EXTRA_TIMINGS: List<ExtraTiming> = listOf(
        ExtraTiming(
            id = "imsak",
            name = "Imsak",
            arabicName = "الإمساك",
            time = "--:--",
            status = PrayerStatus.ABBREVIATION
        ),
        ExtraTiming(
            id = "sunrise",
            name = "Sunrise",
            arabicName = "الشروق",
            time = "--:--",
            status = PrayerStatus.ABBREVIATION
        ),
        ExtraTiming(
            id = "sunset",
            name = "Sunset",
            arabicName = "المغرب",
            time = "--:--",
            status = PrayerStatus.ABBREVIATION
        ),
        ExtraTiming(
            id = "firstThird",
            name = "First Third",
            arabicName = "الثلث الأول",
            time = "--:--",
            status = PrayerStatus.ABBREVIATION
        ),
        ExtraTiming(
            id = "midnight",
            name = "Midnight",
            arabicName = "منتصف الليل",
            time = "--:--",
            status = PrayerStatus.ABBREVIATION
        ),
        ExtraTiming(
            id = "lastThird",
            name = "Last Third",
            arabicName = "الثلث الأخير",
            time = "--:--",
            status = PrayerStatus.ABBREVIATION
        )
    )

    // ============================================================
    // PRAYER TIME COMPUTATION
    // ============================================================

    /**
     * Compute one day's five prayers for a location, apply the user's offsets,
     * the Friday naming and the current/next statuses.
     *
     * Returns `null` when the location is the `(0, 0)` "not set" sentinel or the
     * engine throws — the ArkTS contract the Home page branches on.
     *
     * @param template the five rows to fill; ids select which computed time each
     *   row receives. `checked` on the template is ignored by the status pass
     *   (call [PrayerManager.loadStateForDate] afterwards for real checkmarks).
     */
    fun buildPrayersForDate(
        date: Date,
        latitude: Double,
        longitude: Double,
        method: CalculationMethod,
        asrRule: AsrShadowRule,
        highLatRule: HighLatitudeRule,
        offsets: PrayerOffsets,
        template: List<PrayerModel>,
        advanced: AdvancedCalcSettings = DEFAULT_ADVANCED_CALC
    ): HomePrayerSnapshot? {
        if (latitude == 0.0 && longitude == 0.0) {
            return null
        }

        return try {
            val anchor = getLocationAnchor(latitude, longitude, date)

            val times: DailyPrayerTimes = PrayerTimeCalculator.calculate(
                date = anchor,
                latitude = latitude,
                longitude = longitude,
                timezoneOffset = TimezoneResolver.effectiveOffsetForLocation(latitude, longitude, anchor),
                method = method,
                asrRule = asrRule,
                highLatRule = highLatRule,
                advanced = advanced
            )

            // Pick the day-of-week source for applyDayNames:
            //
            //   • "Today" (device day) → `anchor`, so the Jummah label reflects
            //     the location's current Gregorian day, not the device's.
            //   • Explicit past/future date → `date` unchanged, so the user's
            //     date selection wins.
            val todayMidnight = startOfDay(Date())
            val dateMidnight = startOfDay(date)
            val isViewingToday = dateMidnight.time == todayMidnight.time
            val dayNameSource = if (isViewingToday) anchor else date

            val withOffsets: List<PrayerModel> = PrayerManager.applyTimesToPrayers(
                template, times, offsets, dayNameSource
            )
            val offsetHours = TimezoneResolver.effectiveOffsetForLocation(latitude, longitude, date)
            val withStatus: List<PrayerModel> = PrayerManager.updateStatuses(
                withOffsets, date, offsetHours
            )

            HomePrayerSnapshot(
                prayers = withStatus,
                extras = emptyList()
            )
        } catch (error: Exception) {
            AppLogger.error("HomeController", "build failed: ${error.message}", error)
            null
        }
    }

    /**
     * Compute the six extra timings for a location, applying the Fajr offset to
     * Imsak only.
     *
     * Returns [template] unchanged when the location is unset or the engine
     * throws — the ArkTS fallback.
     */
    fun buildExtraTimings(
        date: Date,
        latitude: Double,
        longitude: Double,
        method: CalculationMethod,
        asrRule: AsrShadowRule,
        highLatRule: HighLatitudeRule,
        offsets: PrayerOffsets,
        template: List<ExtraTiming>,
        advanced: AdvancedCalcSettings = DEFAULT_ADVANCED_CALC
    ): List<ExtraTiming> {
        if (latitude == 0.0 && longitude == 0.0) {
            return template
        }
        return try {
            val anchor = getLocationAnchor(latitude, longitude, date)
            val times: DailyPrayerTimes = PrayerTimeCalculator.calculate(
                date = anchor,
                latitude = latitude,
                longitude = longitude,
                timezoneOffset = TimezoneResolver.effectiveOffsetForLocation(latitude, longitude, anchor),
                method = method,
                asrRule = asrRule,
                highLatRule = highLatRule,
                advanced = advanced
            )
            PrayerManager.applyTimesToExtraTimings(template, times, offsets)
        } catch (error: Exception) {
            template
        }
    }

    // ============================================================
    // TODAY HEADER
    // ============================================================

    /**
     * Resolve the Home header's "current" and "next" for now.
     *
     * Before Fajr there is no current prayer for today, so the logical current
     * prayer is the **previous day's Isha**, whose window runs from Maghrib
     * through to the next Fajr.
     *
     * Returns `null` when the location is unset or the engine throws.
     */
    fun buildTodayHeader(
        latitude: Double,
        longitude: Double,
        method: CalculationMethod,
        asrRule: AsrShadowRule,
        highLatRule: HighLatitudeRule,
        offsets: PrayerOffsets,
        template: List<PrayerModel>,
        advanced: AdvancedCalcSettings = DEFAULT_ADVANCED_CALC
    ): HomeHeaderSnapshot? {
        if (latitude == 0.0 && longitude == 0.0) {
            return null
        }
        val today = Date()
        val anchor = getLocationAnchor(latitude, longitude, today)
        return try {
            val times: DailyPrayerTimes = PrayerTimeCalculator.calculate(
                date = anchor,
                latitude = latitude,
                longitude = longitude,
                timezoneOffset = TimezoneResolver.effectiveOffsetForLocation(latitude, longitude, anchor),
                method = method,
                asrRule = asrRule,
                highLatRule = highLatRule,
                advanced = advanced
            )

            // Pass the location anchor, not the device `today`: applyDayNames
            // reads the day of week, and in a cross-timezone setup the device and
            // the location can be on different Gregorian days.
            val withOffsets: List<PrayerModel> = PrayerManager.applyTimesToPrayers(
                template, times, offsets, anchor
            )
            val offsetHours = TimezoneResolver.effectiveOffsetForLocation(latitude, longitude, today)

            // Log the offsets actually used so a "wrong times" report can be
            // traced to a specific device/location pair without guessing.
            try {
                val deviceOffset = TimeZone.getDefault().getOffset(today.time) / 3_600_000.0
                AppLogger.info(
                    "HomeController",
                    "Header offsets: device=${deviceOffset}h, " +
                        "location=${offsetHours}h, " +
                        "lat=${formatFixed(latitude, 4)}, lng=${formatFixed(longitude, 4)}"
                )
            } catch (_: Exception) {
                // Never let diagnostics affect the calculation path.
            }

            val withStatus: List<PrayerModel> = PrayerManager.updateStatuses(
                withOffsets, today, offsetHours
            )

            var current: PrayerModel? = PrayerManager.getCurrentPrayer(withStatus, offsetHours)

            // Before Fajr, no prayer has occurred yet today.
            if (current == null) {
                current = buildPreviousIsha(
                    today, latitude, longitude, method, asrRule, highLatRule, offsets, advanced
                )
            }

            val prayerId = current?.id.orEmpty()

            val preferredUntil =
                if (prayerId.isNotEmpty()) {
                    PrayerTimeCalculator.getPreferredPrayerWindowEnd(
                        prayerId,
                        times
                    )
                } else {
                    ""
                }

            val validUntil =
                if (prayerId.isNotEmpty()) {
                    PrayerTimeCalculator.getPrayerWindowEnd(
                        prayerId,
                        times,
                        PrayerValidityPolicy.STANDARD
                    )
                } else {
                    ""
                }

            val validUntilTomorrow =
                prayerId.equals("isha", ignoreCase = true) &&
                        advanced.midnight == MidnightMethod.JAFARI


            val nextEvent: NextEventInfo? = computeNextEvent(
                today, latitude, longitude, method, asrRule, highLatRule, offsets, advanced
            )

            HomeHeaderSnapshot(
                currentName = current?.name ?: "—",
                currentTime = current?.time ?: "--:--",

                nextName = nextEvent?.name ?: "—",
                nextTime = nextEvent?.time ?: "--:--",

                currentPrayerPreferredUntil =
                    preferredUntil,

                currentPrayerValidUntil =
                    validUntil,

                currentPrayerValidUntilTomorrow =
                    validUntilTomorrow
            )
        } catch (error: Exception) {
            null
        }
    }


    // ============================================================
    // TIMELINE — next event including extras after Isha
    // ============================================================

    /**
     * Return the next upcoming prayer or timing relative to [now].
     *
     * ## Timezone handling (critical)
     *
     * Event times are in the **location's wall-clock space** (the raw hours a
     * clock on the wall in the location would show, held against the device's
     * epoch). `now` is shifted into that same space through
     * [getLocationAnchor] before comparison, so a Karachi device with a New York
     * manual location does not see Fajr and Dhuhr as "already past".
     *
     * ## Ordering
     *
     * The timeline continues past Isha into First Third → Midnight → Last Third
     * → tomorrow's Fajr: the six extras are appended per day and the whole
     * -1/0/+1-day set is sorted by instant, exactly as the ArkTS original did.
     */
    fun computeNextEvent(
        now: Date,
        latitude: Double,
        longitude: Double,
        method: CalculationMethod,
        asrRule: AsrShadowRule,
        highLatRule: HighLatitudeRule,
        offsets: PrayerOffsets,
        advanced: AdvancedCalcSettings = DEFAULT_ADVANCED_CALC
    ): NextEventInfo? {
        val events = ArrayList<TimelineEvent>(27)

        val nowShifted = getLocationAnchor(latitude, longitude, now)
        val anchor = startOfDay(nowShifted)

        for (delta in -1..1) {
            val day = addDays(anchor, delta)

            try {
                val times: DailyPrayerTimes = PrayerTimeCalculator.calculate(
                    date = day,
                    latitude = latitude,
                    longitude = longitude,
                    timezoneOffset = TimezoneResolver.effectiveOffsetForLocation(latitude, longitude, day),
                    method = method,
                    asrRule = asrRule,
                    highLatRule = highLatRule,
                    advanced = advanced
                )
                appendDayEvents(events, day, times, offsets)
            } catch (_: Exception) {
                // Skip this day silently; the other two days cover "next".
            }
        }

        events.sortBy { it.time.time }

        val nowMs = nowShifted.time
        for (event in events) {
            if (event.time.time > nowMs) {
                return NextEventInfo(
                    name = event.name,
                    time = formatEventTime(event.time)
                )
            }
        }
        return null
    }

    // ============================================================
    // LOCATION
    // ============================================================

    /**
     * Resolve the coordinates and display label for [mode].
     *
     * Manual mode falls back to the `(0, 0)` sentinel and the
     * `set_manual_location` prompt when no coordinates have been saved yet; GPS
     * mode falls back to the cached fix, then to `FALLBACK_LOCATION` (Karachi,
     * labelled `default_location`).
     *
     * @param language language tag for the city-name translation
     *   (`OfflineCityLookup.translateCityName`), the ArkTS `L.current()`.
     * @param localize resolves the three labels used here.
     */
    suspend fun loadLocationForMode(
        mode: LocationMode,
        language: String = DEFAULT_LANGUAGE,
        localize: (String) -> String = { it }
    ): HomeLocationSnapshot {
        val manualLabel = localize("manual_location")

        if (mode == LocationMode.MANUAL) {
            val coords = SettingsHelper.getManualCoords()
            if (coords.lat != 0.0 || coords.lng != 0.0) {
                var rawCity = coords.cityName
                rawCity = if (rawCity == "DEFAULT LOCATION" || rawCity.isEmpty()) {
                    localize("default_location")
                } else {
                    OfflineCityLookup.translateCityName(rawCity, language)
                }

                return HomeLocationSnapshot(
                    latitude = coords.lat,
                    longitude = coords.lng,
                    displayName = "$rawCity ($manualLabel)",
                    isManual = true
                )
            }
            return HomeLocationSnapshot(
                latitude = 0.0,
                longitude = 0.0,
                displayName = localize("set_manual_location"),
                isManual = true
            )
        }

        val cached = LocationCache.load()
        if (cached != null) {
            var rawCity = cached.cityName
            rawCity = if (rawCity == "DEFAULT LOCATION" || rawCity.isEmpty()) {
                localize("default_location")
            } else {
                OfflineCityLookup.translateCityName(rawCity, language)
            }

            return HomeLocationSnapshot(
                latitude = cached.latitude,
                longitude = cached.longitude,
                displayName = rawCity,
                isManual = false
            )
        }

        return HomeLocationSnapshot(
            latitude = FALLBACK_LOCATION.latitude,
            longitude = FALLBACK_LOCATION.longitude,
            displayName = localize("default_location"),
            isManual = false
        )
    }

    // ============================================================
    // ONE-CALL TODAY SNAPSHOT
    // ============================================================

    /**
     * Everything the Home dashboard needs for today, in one call.
     *
     * Composition order matches the ArkTS Home page exactly:
     *
     *  1. [loadLocationForMode] — coordinates + label for the current mode.
     *  2. `SettingsHelper` — method, Asr rule, source, offsets, high-latitude
     *     rule, advanced settings.
     *  3. [buildPrayersForDate] — times, offsets, Friday naming, statuses.
     *  4. `PrayerManager.loadStateForDate` then `updateStatuses` — the persisted
     *     checkmarks, then statuses recomputed so a checked prayer reads
     *     `prayed` (this is the order `Prayer.ets` refreshes its list in).
     *  5. [buildExtraTimings] — the six extra timing rows.
     *  6. [buildTodayHeader] — current/next, including the pre-Fajr previous-Isha
     *     fallback.
     *
     * `PrayerManager` is primed here if the process has not primed it yet, so a
     * cold start cannot render every prayer unchecked (or, worse, let the first
     * save clobber the stored days).
     *
     * Call it from a coroutine (it suspends on the preference and location reads).
     */
    suspend fun loadTodaySnapshot(
        mode: LocationMode,
        prayerTemplate: List<PrayerModel> = DEFAULT_PRAYER_TEMPLATE,
        extraTemplate: List<ExtraTiming> = DEFAULT_EXTRA_TIMINGS,
        language: String = DEFAULT_LANGUAGE,
        localize: (String) -> String = { it }
    ): HomeTodaySnapshot {
        if (!PrayerManager.isPrimed) {
            PrayerManager.primeStateMap()
        }

        val location = loadLocationForMode(mode, language, localize)
        val settings = SettingsHelper.loadAll()
        val offsets = SettingsHelper.getPrayerOffsets()
        val highLatRule = SettingsHelper.getHighLatRule()
        val advanced = SettingsHelper.getAdvancedCalcSettings()

        val today = Date()
        val dateKey = PrayerManager.getDateKeyForDate(today)

        val base = buildPrayersForDate(
            date = today,
            latitude = location.latitude,
            longitude = location.longitude,
            method = settings.method,
            asrRule = settings.asr,
            highLatRule = highLatRule,
            offsets = offsets,
            template = prayerTemplate,
            advanced = advanced
        )

        val withState = PrayerManager.loadStateForDate(
            dateKey = dateKey,
            prayers = base?.prayers ?: prayerTemplate,
            date = today
        )

        val offsetHours = TimezoneResolver.effectiveOffsetForLocation(
            location.latitude, location.longitude, today
        )
        val prayers = PrayerManager.updateStatuses(withState, today, offsetHours)

        val extras = buildExtraTimings(
            date = today,
            latitude = location.latitude,
            longitude = location.longitude,
            method = settings.method,
            asrRule = settings.asr,
            highLatRule = highLatRule,
            offsets = offsets,
            template = extraTemplate,
            advanced = advanced
        )

        val header = buildTodayHeader(
            latitude = location.latitude,
            longitude = location.longitude,
            method = settings.method,
            asrRule = settings.asr,
            highLatRule = highLatRule,
            offsets = offsets,
            template = prayerTemplate,
            advanced = advanced
        )

        return HomeTodaySnapshot(
            dateKey = dateKey,
            location = location,
            prayers = prayers,
            extras = extras,
            header = header,
            offsets = offsets,
            settings = settings,
            highLatRule = highLatRule,
            advanced = advanced
        )
    }

    // ============================================================
    // INTERNALS
    // ============================================================

    /**
     * Before Fajr, the app has no current prayer for today. The correct display is
     * the previous day's Isha — its window runs from Maghrib through the next
     * Fajr.
     *
     * Returns a minimal [PrayerModel] carrying only the fields the header needs;
     * it is never added to any persistent state.
     *
     * `yesterday` is deliberately *not* passed through [getLocationAnchor]:
     * doing so shifted it by the offset delta and then let the calculator
     * re-resolve the offset from the shifted date — a double shift that could
     * flap across a DST boundary.
     */
    private fun buildPreviousIsha(
        today: Date,
        latitude: Double,
        longitude: Double,
        method: CalculationMethod,
        asrRule: AsrShadowRule,
        highLatRule: HighLatitudeRule,
        offsets: PrayerOffsets,
        advanced: AdvancedCalcSettings
    ): PrayerModel? {
        val yesterday = Date(today.time - MS_PER_DAY)

        return try {
            val yTimes: DailyPrayerTimes = PrayerTimeCalculator.calculate(
                date = yesterday,
                latitude = latitude,
                longitude = longitude,
                timezoneOffset = TimezoneResolver.effectiveOffsetForLocation(latitude, longitude, yesterday),
                method = method,
                asrRule = asrRule,
                highLatRule = highLatRule,
                advanced = advanced
            )
            val yIsha = PrayerManager.offsetTime(yTimes.isha, offsets.isha)

            PrayerModel(
                id = "isha",
                name = "Isha",
                arabicName = "العشاء",
                time = yIsha,
                status = PrayerStatus.PRAY,
                checked = false
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Append one day's nine timeline points: the five prayers, Imsak, and the
     * three night thirds.
     *
     * The thirds are night-time events, so they carry the Maghrib minute as their
     * day-boundary threshold: a "First Third" of 21:40 belongs to the prayer day,
     * while a "First Third" of 01:10 (which the engine can produce near the poles)
     * belongs to the following calendar day.
     */
    private fun appendDayEvents(
        events: MutableList<TimelineEvent>,
        prayerDay: Date,
        times: DailyPrayerTimes,
        offsets: PrayerOffsets
    ) {
        val isFriday = dayOfWeek(prayerDay) == Calendar.FRIDAY
        val dhuhrName = if (isFriday) "Jummah" else "Dhuhr"

        // Maghrib threshold for the evening events.
        val maghribStr = PrayerManager.offsetTime(times.maghrib, offsets.maghrib)
        val maghribMinutes = PrayerManager.timeToMinutes(maghribStr)

        events.add(
            TimelineEvent(
                name = "Fajr",
                time = parseToDate(PrayerManager.offsetTime(times.fajr, offsets.fajr), prayerDay, null)
            )
        )
        events.add(
            TimelineEvent(
                name = dhuhrName,
                time = parseToDate(PrayerManager.offsetTime(times.dhuhr, offsets.dhuhr), prayerDay, null)
            )
        )
        events.add(
            TimelineEvent(
                name = "Asr",
                time = parseToDate(PrayerManager.offsetTime(times.asr, offsets.asr), prayerDay, null)
            )
        )
        events.add(
            TimelineEvent(
                name = "Maghrib",
                time = parseToDate(PrayerManager.offsetTime(times.maghrib, offsets.maghrib), prayerDay, null)
            )
        )
        events.add(
            TimelineEvent(
                name = "Isha",
                time = parseToDate(PrayerManager.offsetTime(times.isha, offsets.isha), prayerDay, null)
            )
        )
        events.add(
            TimelineEvent(
                name = "First Third",
                time = parseToDate(times.firstThird, prayerDay, maghribMinutes)
            )
        )
        events.add(
            TimelineEvent(
                name = "Midnight",
                time = parseToDate(times.midnight, prayerDay, maghribMinutes)
            )
        )
        events.add(
            TimelineEvent(
                name = "Last Third",
                time = parseToDate(times.lastThird, prayerDay, maghribMinutes)
            )
        )
        events.add(
            TimelineEvent(
                name = "Imsak",
                time = parseToDate(PrayerManager.offsetTime(times.imsak, offsets.fajr), prayerDay, null)
            )
        )
    }

    /**
     * Parse a formatted time string (`"6:32 PM"` / `"17:23"`) into a [Date]
     * anchored to [prayerDay].
     *
     * @param minMinutes day-boundary threshold: an event whose parsed time is
     *   numerically earlier than this many minutes-since-midnight belongs to the
     *   *next* calendar day. `null` for events that are always same-day.
     */
    private fun parseToDate(
        timeStr: String,
        prayerDay: Date,
        minMinutes: Int?
    ): Date {
        val result = startOfDay(prayerDay)

        val trimmed = timeStr.trim()
        if (trimmed.isEmpty() || trimmed == "--:--") {
            return result
        }

        val parts = trimmed.split(" ")
        if (parts.size != 2) {
            return result
        }

        val timeParts = parts[0].split(":")
        if (timeParts.size != 2) {
            return result
        }

        var hours = timeParts[0].toIntOrNull() ?: return result
        val minutes = timeParts[1].toIntOrNull() ?: return result
        val period = parts[1].uppercase(Locale.US)

        if (period == "PM" && hours != 12) {
            hours += 12
        }
        if (period == "AM" && hours == 12) {
            hours = 0
        }

        val calendar = Calendar.getInstance()
        calendar.time = result
        calendar.set(Calendar.HOUR_OF_DAY, hours)
        calendar.set(Calendar.MINUTE, minutes)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)

        if (minMinutes != null && (hours * 60 + minutes) < minMinutes) {
            calendar.add(Calendar.DAY_OF_MONTH, 1)
        }
        return calendar.time
    }

    /**
     * Shift [now] into the location's wall-clock space.
     *
     * The returned `Date` carries the location's hours and minutes against the
     * device's epoch — the coordinate space every other function in this file and
     * in [PrayerManager] compares in.
     */
    private fun getLocationAnchor(
        latitude: Double,
        longitude: Double,
        now: Date
    ): Date {
        if (latitude == 0.0 && longitude == 0.0) {
            return Date(now.time)
        }

        val locationOffset = TimezoneResolver.effectiveOffsetForLocation(latitude, longitude, now)
        val deviceOffset = TimeZone.getDefault().getOffset(now.time) / 3_600_000.0
        val deltaMs = (locationOffset - deviceOffset) * 3_600.0 * 1_000.0
        return Date(now.time + deltaMs.toLong())
    }

    /** `h:mm AM|PM`, the same rendering the calculator emits. */
    private fun formatEventTime(date: Date): String {
        val calendar = Calendar.getInstance()
        calendar.time = date
        var hours = calendar.get(Calendar.HOUR_OF_DAY)
        val minutes = calendar.get(Calendar.MINUTE)
        val ampm = if (hours >= 12) "PM" else "AM"
        hours %= 12
        if (hours == 0) {
            hours = 12
        }
        val minutesStr = minutes.toString().padStart(2, '0')
        return "$hours:$minutesStr $ampm"
    }

    /** `lat.toFixed(4)` for the diagnostic log line. */
    private fun formatFixed(value: Double, decimals: Int): String {
        val factor = Math.pow(10.0, decimals.toDouble())
        val rounded = Math.round(value * factor).toDouble() / factor
        return rounded.toString()
    }

    /** Local midnight of [date]; ArkTS `date.setHours(0, 0, 0, 0)`. */
    private fun startOfDay(date: Date): Date {
        val calendar = Calendar.getInstance()
        calendar.time = date
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.time
    }

    /** Calendar-correct day arithmetic (ArkTS `setDate(getDate() + delta)`). */
    private fun addDays(date: Date, days: Int): Date {
        val calendar = Calendar.getInstance()
        calendar.time = date
        calendar.add(Calendar.DAY_OF_MONTH, days)
        return calendar.time
    }

    /** `date.getDay()` (0 = Sunday) via the calendar. */
    private fun dayOfWeek(date: Date): Int {
        val calendar = Calendar.getInstance()
        calendar.time = date
        return when (calendar.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> 0
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            else -> 6
        }
    }
}


