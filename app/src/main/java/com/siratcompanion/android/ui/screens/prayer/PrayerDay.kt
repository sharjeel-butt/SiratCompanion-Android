package com.siratcompanion.android.ui.screens.prayer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import com.siratcompanion.android.core.ClockFormatHelper
import com.siratcompanion.android.hijricalendar.HijriCalendarHelper
import com.siratcompanion.android.hijricalendar.HijriDate
import com.siratcompanion.android.location.CachedLocation
import com.siratcompanion.android.location.FALLBACK_LOCATION
import com.siratcompanion.android.location.LocationCache
import com.siratcompanion.android.location.TimezoneResolver
import com.siratcompanion.android.prayer.DailyPrayerTimes
import com.siratcompanion.android.prayer.ExtraTiming
import com.siratcompanion.android.prayer.HomeController
import com.siratcompanion.android.prayer.PrayerManager
import com.siratcompanion.android.prayer.PrayerModel
import com.siratcompanion.android.prayer.PrayerTimeCalculator
import com.siratcompanion.android.settings.SettingsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Date

/**
 * The UI-facing adapter between the calculation stack and the prayer screens.
 *
 * It exists so the screens contain no calculation wiring at all: they ask for a
 * [PrayerDay] and render it. The heavy lifting is delegated, not reimplemented:
 *
 * - settings come from [SettingsHelper] (so the *shipping* preference keys and
 *   defaults are respected — see the note on `StorageKeys.CALC_METHOD`);
 * - the time is built by [HomeController.buildPrayersForDate] /
 *   [HomeController.buildExtraTimings], which apply the per-prayer minute offsets;
 * - check-marks and statuses come from [PrayerManager], which owns the per-day
 *   persistence and the Jummah rename.
 *
 * Two rules it enforces, both of which matter for correctness:
 *
 * 1. **The timezone is the location's, never the device's.** It comes from
 *    [TimezoneResolver], which resolves nearest city → country box → longitude and
 *    applies the date's DST rule.
 * 2. **The offset is resolved per day**, so a DST transition mid-week is honoured.
 */
data class PrayerDay(
    val date: Date,
    val times: DailyPrayerTimes,
    val location: CachedLocation,
    val hijri: HijriDate,
    val offsetHours: Double,
    val isFriday: Boolean,
    /** The five obligatory prayers, already offset-adjusted and status-resolved. */
    val prayers: List<PrayerModel>,
    /** Extra astronomical timings, already offset-adjusted. */
    val extras: List<ExtraTiming>
) {
    /** Localized-or-Arabic display label for a prayer id. */
    fun labelFor(id: String): String =
        prayers.firstOrNull { it.id == id }?.name ?: id

    fun arabicFor(id: String): String =
        prayers.firstOrNull { it.id == id }?.arabicName.orEmpty()

    fun timeFor(id: String): String =
        prayers.firstOrNull { it.id == id }?.time.orEmpty()
}

/**
 * Observe a given day's prayer times.
 *
 * Recomputes when a calculation or location setting changes, because the caller
 * passes the version counters as keys — the same "bump a counter" contract the
 * ArkTS pages use with `@Watch`.
 */
@Composable
fun rememberPrayerDay(
    dayOffset: Int = 0,
    calcSettingsVersion: Int = 0,
    locationVersion: Int = 0,
    hijriOffset: Int = 0
): PrayerDay? = produceState<PrayerDay?>(
    initialValue = null,
    dayOffset, calcSettingsVersion, locationVersion, hijriOffset
) {
    value = withContext(Dispatchers.IO) {
        runCatching { buildPrayerDay(dayOffset, hijriOffset) }
            .onFailure { com.siratcompanion.android.core.AppLogger.warn("PrayerDay", "build failed: ${it.message}") }
            .getOrNull()
    }
}.value

/** Build one day of prayer data. Suspends only for the cached-location read. */
suspend fun buildPrayerDay(dayOffset: Int, hijriOffset: Int = 0): PrayerDay {
    val location = runCatching { LocationCache.load() }.getOrNull()
        ?.let { cached ->
            CachedLocation(
                latitude = cached.latitude,
                longitude = cached.longitude,
                cityName = cached.cityName.ifBlank { FALLBACK_LOCATION.cityName },
                lastRefreshTime = cached.lastRefreshTime
            )
        }
        ?: CachedLocation(
            latitude = FALLBACK_LOCATION.latitude,
            longitude = FALLBACK_LOCATION.longitude,
            cityName = FALLBACK_LOCATION.cityName,
            lastRefreshTime = 0L
        )

    val calendar = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, dayOffset)
        set(Calendar.HOUR_OF_DAY, 12)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val date = calendar.time

    // Location timezone for this specific day — never TimeZone.getDefault().
    val offsetHours = TimezoneResolver.effectiveOffsetForLocation(
        location.latitude, location.longitude, date
    )

    val settings = SettingsHelper.loadAll()
    val offsets = SettingsHelper.getPrayerOffsets()
    val advanced = SettingsHelper.getAdvancedCalcSettings()
    val highLat = SettingsHelper.getHighLatRule()

    val times = PrayerTimeCalculator.calculate(
        date = date,
        latitude = location.latitude,
        longitude = location.longitude,
        timezoneOffset = offsetHours,
        method = settings.method,
        asrRule = settings.asr,
        highLatRule = highLat,
        advanced = advanced
    )

    val dateKey = PrayerManager.getDateKeyForDate(date)

    // Order matters and mirrors the ArkTS flow: stamp times, restore the persisted
    // check-marks for this day, then derive current/next statuses.
    var prayers = HomeController.buildPrayersForDate(
        date = date,
        latitude = location.latitude,
        longitude = location.longitude,
        method = settings.method,
        asrRule = settings.asr,
        highLatRule = highLat,
        offsets = offsets,
        template = HomeController.DEFAULT_PRAYER_TEMPLATE,
        advanced = advanced
    )?.prayers ?: emptyList()

    prayers = PrayerManager.loadStateForDate(dateKey, prayers, date)
    prayers = PrayerManager.updateStatuses(prayers, date, offsetHours)

    val extras = HomeController.buildExtraTimings(
        date = date,
        latitude = location.latitude,
        longitude = location.longitude,
        method = settings.method,
        asrRule = settings.asr,
        highLatRule = highLat,
        offsets = offsets,
        template = HomeController.DEFAULT_EXTRA_TIMINGS,
        advanced = advanced
    )

    return PrayerDay(
        date = date,
        times = times,
        location = location,
        hijri = HijriCalendarHelper.getHijriDate(date.toLocalDate(), hijriOffset),
        offsetHours = offsetHours,
        isFriday = calendar.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY,
        prayers = prayers,
        extras = extras
    )
}

/**
 * Convert a formatted prayer time to minutes since midnight, accepting both
 * 12-hour and 24-hour formats.
 *
 * [PrayerManager.timeToMinutes] is the authoritative parser (it is the one the
 * engine's own ordering logic uses), so this delegates to it rather than keeping
 * a second parser in the UI layer.
 */
fun timeToMinutes(time: String?): Int? {
    if (time.isNullOrBlank() || time == "--:--") return null
    return runCatching { PrayerManager.timeToMinutes(ClockFormatHelper.reformat(time)) }
        .getOrNull()
        ?.takeIf { it in 0..(24 * 60) }
}

private fun Date.toLocalDate(): java.time.LocalDate =
    java.time.Instant.ofEpochMilli(this.time)
        .atZone(java.time.ZoneId.systemDefault())
        .toLocalDate()
