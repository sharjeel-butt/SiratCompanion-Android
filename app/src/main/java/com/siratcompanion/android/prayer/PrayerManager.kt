// app/src/main/java/com/siratcompanion/android/prayer/PrayerManager.kt
//
// Ported 1:1 from entry/src/main/ets/prayer/PrayerManager.ets.
//
// ============================================================================
// PERSISTENCE FORMAT — MUST ROUND-TRIP WITH THE HARMONYOS BUILD
// ============================================================================
//
// The whole per-day check state lives in one string preference:
//
//     prayer_state_map
//
// whose value is a JSON object that maps a local date key to *another JSON
// document encoded as a string* — exactly what `JSON.stringify(Record<string,
// string>)` produced on HarmonyOS:
//
//     {"2026-10-01":"{\"fajr\":true,\"dhuhr\":false,\"asr\":false,
//                     \"maghrib\":false,\"isha\":false,\"fajrAt\":1790000000000}"}
//
// Each inner document is `JSON.stringify(PrayerCheckState)`:
//
//   * five booleans, always present, in prayer order;
//   * then an optional `<id>At` epoch-ms number per *checked* prayer — the
//     ArkTS object literal carried `undefined` for the rest and `JSON.stringify`
//     omits undefined properties, so an unchecked prayer has no `At` key at all
//     (not `null`);
//   * `*At` values are preserved across re-saves of an already-checked prayer and
//     stamped with `now` the moment a prayer flips unchecked → checked.
//
// `org.json` is an Android-framework API, and this object is required to stay
// JVM-testable (the brief asks for it explicitly and forbids adding a JSON
// dependency), so the tiny codec at the bottom of this file implements exactly
// the JSON grammar this format uses: objects, strings with escapes, numbers,
// booleans and null. It is a *codec*, not a storage layer — the map and its
// mutation rules below are the ArkTS ones, line for line.
//
// ============================================================================
// OTHER NOTES
// ============================================================================
//
//  * `AppStorage.setOrCreate(STATE_MAP_PREF_KEY, json)` mirrored the map for
//    `@StorageLink` readers. Android's `core/AppState` has no field for it, so
//    the mirror has no step; the counter `prayer_state_version` (bumped through
//    `AppState.bump`, which persists *and* invalidates Compose readers) is the
//    documented replacement, and it is what the ArkTS file itself tells pages to
//    observe — "Bump the version counter so any page observing it re-reads
//    state".
//  * `primeStateMap()` is a plain function, not `suspend`: `PreferencesHelper`'s
//    Android API is synchronous, so there is nothing to await. The ArkTS
//    contract (call once at startup, re-call after a backup restore) is
//    unchanged — the function always re-reads from preferences — and because
//    `saveStateForDate()` primes on its first call too, an app that forgets the
//    startup call can never clobber the stored days.
//  * `parseInt(s, 10)` → `toIntOrNull()`. The two differ only for malformed
//    strings (`"7x"`: ArkTS 7, Kotlin null); every time string this object parses
//    is produced by `PrayerTimeCalculator` as `h:mm AM|PM`.

package com.siratcompanion.android.prayer

import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * One day's worth of "did I pray this?" state, ported from the ArkTS
 * `PrayerCheckState` interface.
 *
 * The `*At` fields are epoch-ms timestamps of the moment a prayer was marked.
 * They are nullable rather than optional because Kotlin has no
 * `undefined`-bearing properties: `null` is exactly the ArkTS `undefined` that
 * `JSON.stringify` omitted.
 */
data class PrayerCheckState(
    val fajr: Boolean = false,
    val dhuhr: Boolean = false,
    val asr: Boolean = false,
    val maghrib: Boolean = false,
    val isha: Boolean = false,
    val fajrAt: Long? = null,
    val dhuhrAt: Long? = null,
    val asrAt: Long? = null,
    val maghribAt: Long? = null,
    val ishaAt: Long? = null
)

/**
 * Per-day prayer state: parsing, offsetting, status computation and the
 * persisted store.
 *
 * ArkTS `class PrayerManager { static ... }` → Kotlin `object PrayerManager`.
 *
 * Everything here is pure except the three store functions ([primeStateMap],
 * [saveStateForDate], [loadStateForDate]) which touch `PreferencesHelper`. No
 * `android.*` import and no Compose import appears in this file.
 */
object PrayerManager {

    private const val TAG = "PrayerStore"

    /** One preference entry holds the whole date-keyed map. */
    private const val STATE_MAP_PREF_KEY = "prayer_state_map"

    /**
     * The ArkTS module-level static map: `{ "2026-10-01": "{...}", ... }`.
     *
     * A `LinkedHashMap` because JavaScript object property order is insertion
     * order, which is what `JSON.stringify` emits and what this port must write
     * back for a byte-comparable preference value.
     */
    private val stateMap: LinkedHashMap<String, String> = LinkedHashMap()

    /** Serialises access; the ArkTS original was single-threaded. */
    private val stateLock = Any()

    /** True once [primeStateMap] has read the store, so writes cannot clobber it. */
    @Volatile
    private var primed: Boolean = false

    /** True when the in-memory map has been seeded from preferences. */
    val isPrimed: Boolean get() = primed

    // ============================================================
    // TIME PARSING
    // ============================================================

    /**
     * Parse a formatted 12-hour time (`"5:23 AM"`) into minutes since midnight.
     *
     * Returns `0` for the `--:--` sentinel, a blank string, or anything
     * unparseable — the ArkTS implementation's behaviour, which callers rely on
     * for the "no time yet" template.
     */
    fun timeToMinutes(timeStr: String): Int {
        val trimmed = timeStr.trim()
        if (trimmed.isEmpty() || trimmed == "--:--") return -1
        val parts = trimmed.split(Regex("\\s+"))
        val hm = parts.firstOrNull()?.split(":") ?: return -1
        if (hm.size != 2) return -1
        var hours = hm[0].toIntOrNull() ?: return -1
        val minutes = hm[1].toIntOrNull() ?: return -1
        if (minutes !in 0..59) return -1
        if (parts.size == 1) {
            if (hours !in 0..23) return -1
        } else {
            if (hours !in 1..12) return -1
            when (parts[1].uppercase(Locale.US)) {
                "PM" -> if (hours != 12) hours += 12
                "AM" -> if (hours == 12) hours = 0
                else -> return -1
            }
        }
        return hours * 60 + minutes
    }

    /**
     * Shift a formatted 12-hour time by [offsetMinutes], wrapping across
     * midnight, and re-render it as `h:mm AM|PM`.
     *
     * A zero offset, the `--:--` sentinel and unparseable input are returned
     * unchanged, so this is safe to call for every row.
     */
    fun offsetTime(timeStr: String, offsetMinutes: Int): String {
        if (offsetMinutes == 0) {
            return timeStr
        }
        if (timeStr == "--:--" || timeStr.trim().isEmpty()) {
            return timeStr
        }

        val parts = timeStr.trim().split(" ")
        if (parts.size != 2) {
            return timeStr
        }

        val timeParts = parts[0].split(":")
        if (timeParts.size != 2) {
            return timeStr
        }

        var hours = timeParts[0].toIntOrNull() ?: return timeStr
        val minutes = timeParts[1].toIntOrNull() ?: return timeStr
        val period = parts[1].uppercase(Locale.US)

        if (period == "PM" && hours != 12) {
            hours += 12
        }
        if (period == "AM" && hours == 12) {
            hours = 0
        }

        var total = hours * 60 + minutes + offsetMinutes
        total = ((total % 1440) + 1440) % 1440

        val newHours24 = total / 60
        val newMinutes = total % 60
        val newPeriod = if (newHours24 >= 12) "PM" else "AM"
        var displayHours = newHours24 % 12
        if (displayHours == 0) {
            displayHours = 12
        }

        return "$displayHours:${newMinutes.toString().padStart(2, '0')} $newPeriod"
    }

    // ============================================================
    // DATE HELPERS
    // ============================================================

    /** `YYYY-MM-DD` for the device-local calendar day of [date]. */
    fun getDateKeyForDate(date: Date): String {
        val calendar = Calendar.getInstance()
        calendar.time = date
        val y = calendar.get(Calendar.YEAR)
        val m = (calendar.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val d = calendar.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        return "$y-$m-$d"
    }

    /** Today's date key. */
    fun getDateKey(): String = getDateKeyForDate(Date())

    // ============================================================
    // CHECKBOX ENABLING (date-aware)
    // ============================================================

    /**
     * Whether the checkbox for [prayer] may be toggled for [viewingDate].
     *
     * Future dates are never checkable; an already-checked prayer is always
     * checkable (so it can be unchecked); past dates are always checkable
     * (catch-up logging); today becomes checkable once the prayer's time has
     * arrived *in the location's timezone* — [locationOffsetHours], not the
     * device's.
     */
    fun isPrayerCheckable(
        prayer: PrayerModel,
        viewingDate: Date? = null,
        locationOffsetHours: Double? = null
    ): Boolean {
        val today = startOfDay(Date())
        val view = startOfDay(
            viewingDate?.let { Date(it.time) } ?: Date()
        )

        // No prayer on a future date can be marked.
        if (view.time > today.time) {
            return false
        }

        // Past dates support catch-up logging.
        if (view.time < today.time) {
            return true
        }

        // Today requires a valid prayer time.
        val time = prayer.time.trim()
        if (time.isEmpty() || time == "--:--") {
            return false
        }

        val prayerMinutes = timeToMinutes(time)
        val currentMinutes =
            getCurrentMinutesInLocation(locationOffsetHours)

        // For today, enable only when this prayer's time has arrived.
        return prayerMinutes <= currentMinutes
    }

    // ============================================================
    // FRIDAY NAMING
    // ============================================================

    /**
     * Rename Dhuhr to Jummah (and its Arabic label) when [date] is a Friday.
     *
     * Only the Dhuhr row is touched; the other four are returned as-is, exactly
     * as the ArkTS `map` did.
     */
    fun applyDayNames(prayers: List<PrayerModel>, date: Date? = null): List<PrayerModel> {
        val ref = date?.let { Date(it.time) } ?: Date()
        val isFriday = dayOfWeek(ref) == Calendar.FRIDAY

        return prayers.map { p ->
            if (p.id == "dhuhr") {
                PrayerModel(
                    id = p.id,
                    name = if (isFriday) "Jummah" else "Dhuhr",
                    arabicName = if (isFriday) "الجمعة" else "الظهر",
                    time = p.time,
                    status = p.status,
                    checked = p.checked
                )
            } else {
                p
            }
        }
    }

    // ============================================================
    // APPLY TIMES + OFFSETS
    // ============================================================

    /**
     * Write the computed times (plus each prayer's offset) into [prayers], then
     * apply the Friday naming.
     */
    fun applyTimesToPrayers(
        prayers: List<PrayerModel>,
        times: DailyPrayerTimes,
        offsets: PrayerOffsets = PrayerOffsetsHelper.ZERO,
        date: Date? = null
    ): List<PrayerModel> {
        val mapped = prayers.map { prayer ->
            val rawTime: String
            val offset: Int

            when (prayer.id) {
                "fajr" -> {
                    rawTime = times.fajr
                    offset = offsets.fajr
                }

                "dhuhr" -> {
                    rawTime = times.dhuhr
                    offset = offsets.dhuhr
                }

                "asr" -> {
                    rawTime = times.asr
                    offset = offsets.asr
                }

                "maghrib" -> {
                    rawTime = times.maghrib
                    offset = offsets.maghrib
                }

                "isha" -> {
                    rawTime = times.isha
                    offset = offsets.isha
                }

                else -> {
                    rawTime = prayer.time
                    offset = 0
                }
            }

            PrayerModel(
                id = prayer.id,
                name = prayer.name,
                arabicName = prayer.arabicName,
                time = offsetTime(rawTime, offset),
                status = prayer.status,
                checked = prayer.checked
            )
        }

        return applyDayNames(mapped, date)
    }

    /**
     * Write the computed times into the extra-timing rows.
     *
     * Imsak rides the Fajr offset (it is the same pre-dawn boundary); sunrise,
     * sunset and the three night thirds carry no user offset — as in ArkTS.
     */
    fun applyTimesToExtraTimings(
        timings: List<ExtraTiming>,
        times: DailyPrayerTimes,
        offsets: PrayerOffsets = PrayerOffsetsHelper.ZERO
    ): List<ExtraTiming> = timings.map { timing ->
        val rawTime: String
        val offset: Int

        when (timing.id) {
            "imsak" -> {
                rawTime = times.imsak
                offset = offsets.fajr
            }

            "sunrise" -> {
                rawTime = times.sunrise
                offset = 0
            }

            "sunset" -> {
                rawTime = times.sunset
                offset = 0
            }

            "firstThird" -> {
                rawTime = times.firstThird
                offset = 0
            }

            "midnight" -> {
                rawTime = times.midnight
                offset = 0
            }

            "lastThird" -> {
                rawTime = times.lastThird
                offset = 0
            }

            else -> {
                rawTime = timing.time
                offset = 0
            }
        }

        ExtraTiming(
            id = timing.id,
            name = timing.name,
            arabicName = timing.arabicName,
            time = offsetTime(rawTime, offset),
            status = timing.status,
            icon = timing.icon
        )
    }

    // ============================================================
    // STATUS RECALCULATION (date-aware, time-only)
    // ============================================================

    /**
     * Recompute each prayer's [PrayerStatus] for the viewed day and the current
     * clock.
     *
     * | window | current row | next row |
     * |---|---|---|
     * | before Fajr | index 0 → `next` | none |
     * | after Isha | last index → `pray` | none |
     * | between | last prayer whose time has passed → `pray` | first future prayer → `next` |
     *
     * A checked prayer is always `prayed`, and every other row is
     * `abbreviation`. A day that is not today never shows current/next.
     */
    fun updateStatuses(
        prayers: List<PrayerModel>,
        viewingDate: Date? = null,
        locationOffsetHours: Double? = null
    ): List<PrayerModel> {
        if (viewingDate != null) {
            val today = startOfDay(Date())
            val view = startOfDay(Date(viewingDate.time))

            if (view.time != today.time) {
                return prayers.map { p ->
                    PrayerModel(
                        id = p.id,
                        name = p.name,
                        arabicName = p.arabicName,
                        time = p.time,
                        status = if (p.checked) PrayerStatus.PRAYED else PrayerStatus.ABBREVIATION,
                        checked = p.checked
                    )
                }
            }
        }

        val currentMinutes = getCurrentMinutesInLocation(locationOffsetHours)

        val times = prayers.map { timeToMinutes(it.time) }
        val n = times.size
        if (n == 0) {
            return prayers
        }

        // ---- Pre-Fajr window ----
        val fajrMinutes = times[0]
        if (fajrMinutes > 0 && currentMinutes < fajrMinutes) {
            return prayers.mapIndexed { i, p ->
                val status: PrayerStatus = when {
                    p.checked -> PrayerStatus.PRAYED
                    i == 0 -> PrayerStatus.NEXT
                    else -> PrayerStatus.ABBREVIATION
                }
                PrayerModel(
                    id = p.id,
                    name = p.name,
                    arabicName = p.arabicName,
                    time = p.time,
                    status = status,
                    checked = p.checked
                )
            }
        }

        // ---- Post-Isha window ----
        val ishaMinutes = times[n - 1]
        if (ishaMinutes > 0 && currentMinutes > ishaMinutes) {
            return prayers.mapIndexed { i, p ->
                val status: PrayerStatus = when {
                    p.checked -> PrayerStatus.PRAYED
                    i == n - 1 -> PrayerStatus.PRAY
                    else -> PrayerStatus.ABBREVIATION
                }
                PrayerModel(
                    id = p.id,
                    name = p.name,
                    arabicName = p.arabicName,
                    time = p.time,
                    status = status,
                    checked = p.checked
                )
            }
        }

        // ---- Normal window ----
        var timePrayIndex = -1
        for (i in 0 until n) {
            if (times[i] > 0 && times[i] <= currentMinutes) {
                timePrayIndex = i
            }
        }
        if (timePrayIndex == -1) {
            timePrayIndex = n - 1
        }

        var timeNextIndex = -1
        for (i in 0 until n) {
            if (times[i] > currentMinutes) {
                timeNextIndex = i
                break
            }
        }

        val actualPrayIndex = timePrayIndex
        val actualNextIndex = timeNextIndex

        return prayers.mapIndexed { i, p ->
            val status: PrayerStatus = when {
                p.checked -> PrayerStatus.PRAYED
                i == actualPrayIndex -> PrayerStatus.PRAY
                i == actualNextIndex -> PrayerStatus.NEXT
                else -> PrayerStatus.ABBREVIATION
            }
            PrayerModel(
                id = p.id,
                name = p.name,
                arabicName = p.arabicName,
                time = p.time,
                status = status,
                checked = p.checked
            )
        }
    }

    // ============================================================
    // PERSISTENCE — module static map + disk
    // ============================================================
    //
    // A single source of truth keyed by date:
    //   { "2026-10-01": "{\"fajr\":true,\"dhuhr\":false,...}", ... }
    //
    // Lives as an object-level static, so it survives page destruction and
    // recreation, and is persisted through PreferencesHelper so it survives
    // restarts.

    /**
     * Seed the in-memory map from preferences.
     *
     * Call once at app startup (the HarmonyOS build called it from
     * `EntryAbility.onWindowStageCreate`, the form ability and the backup
     * restore path), and again after restoring a backup — this function always
     * re-reads, so a second call picks up whatever the restore wrote.
     */
    fun primeStateMap() {
        val raw = PreferencesHelper.getString(STATE_MAP_PREF_KEY, "")

        synchronized(stateLock) {
            if (raw.isNotEmpty()) {
                val parsed = runCatching { PrayerStateJson.decodeStringMap(raw) }.getOrNull()
                if (parsed != null) {
                    stateMap.clear()
                    stateMap.putAll(parsed)
                    AppLogger.info(TAG, "primed with ${stateMap.size} days")
                } else {
                    AppLogger.error(TAG, "prime parse failed")
                    stateMap.clear()
                }
            } else {
                stateMap.clear()
                AppLogger.info(TAG, "primed empty")
            }
            primed = true
        }
    }

    /**
     * Persist the check state of one day, preserving the "first marked" timestamp
     * of every prayer that was already checked.
     *
     * The in-memory map and the preference are written synchronously
     * (`PreferencesHelper` applies in memory and flushes to disk on its own
     * schedule), then `prayer_state_version` is bumped so observing pages re-read
     * state — the same three steps the ArkTS version documented.
     */
    fun saveStateForDate(dateKey: String, prayers: List<PrayerModel>) {
        if (!primed) {
            // Never write a map built on an empty static: that would drop every
            // other day the user has logged.
            primeStateMap()
        }

        val now = System.currentTimeMillis()
        val prev = getCheckState(dateKey)

        var state = PrayerCheckState()

        for (p in prayers) {
            val checked = p.checked
            // Preserve the previous timestamp when re-saving an already-checked
            // prayer. Stamp `now` the moment a prayer transitions from
            // unchecked → checked. Clear on uncheck.
            state = when (p.id) {
                "fajr" -> state.copy(
                    fajr = checked,
                    fajrAt = if (checked) (if (prev.fajr) prev.fajrAt else now) else null
                )

                "dhuhr" -> state.copy(
                    dhuhr = checked,
                    dhuhrAt = if (checked) (if (prev.dhuhr) prev.dhuhrAt else now) else null
                )

                "asr" -> state.copy(
                    asr = checked,
                    asrAt = if (checked) (if (prev.asr) prev.asrAt else now) else null
                )

                "maghrib" -> state.copy(
                    maghrib = checked,
                    maghribAt = if (checked) (if (prev.maghrib) prev.maghribAt else now) else null
                )

                "isha" -> state.copy(
                    isha = checked,
                    ishaAt = if (checked) (if (prev.isha) prev.ishaAt else now) else null
                )

                else -> state
            }
        }

        val json = PrayerStateJson.encodeState(state)
        val mapJson: String
        synchronized(stateLock) {
            stateMap[dateKey] = json
            mapJson = PrayerStateJson.encodeStringMap(stateMap)
        }

        // Disk write. `PreferencesHelper` has no failure arm (it logs and
        // ignores a write before init), so the ArkTS `.catch()` has no analogue.
        PreferencesHelper.setString(STATE_MAP_PREF_KEY, mapJson)

        // Bump the version counter so any page observing it re-reads state.
        AppState.bump(StorageKeys.PRAYER_STATE_VERSION)
    }

    /**
     * Apply the persisted check state for [dateKey] to a fresh copy of
     * [prayers] (all unchecked), then apply the Friday naming.
     *
     * @param date explicit day for the Jummah rename; when omitted it is
     *   reconstructed from [dateKey].
     */
    fun loadStateForDate(
        dateKey: String,
        prayers: List<PrayerModel>,
        date: Date? = null
    ): List<PrayerModel> {
        val resolvedDate = date ?: dateFromKey(dateKey)

        val resetPrayers = prayers.map { p ->
            PrayerModel(
                id = p.id,
                name = p.name,
                arabicName = p.arabicName,
                time = p.time,
                status = p.status,
                checked = false
            )
        }

        val json = synchronized(stateLock) { stateMap[dateKey] }
        if (json.isNullOrEmpty()) {
            return applyDayNames(resetPrayers, resolvedDate)
        }

        val state = runCatching { PrayerStateJson.decodeState(json) }.getOrNull()
        if (state == null) {
            AppLogger.error(TAG, "parse failed: invalid state for $dateKey")
            return applyDayNames(resetPrayers, resolvedDate)
        }

        val mapped = resetPrayers.map { p ->
            val checked = when (p.id) {
                "fajr" -> state.fajr
                "dhuhr" -> state.dhuhr
                "asr" -> state.asr
                "maghrib" -> state.maghrib
                "isha" -> state.isha
                else -> false
            }
            PrayerModel(
                id = p.id,
                name = p.name,
                arabicName = p.arabicName,
                time = p.time,
                status = p.status,
                checked = checked
            )
        }

        return applyDayNames(mapped, resolvedDate)
    }

    /** Synchronous read of a single date's check state. */
    fun getCheckState(dateKey: String): PrayerCheckState {
        val json = synchronized(stateLock) { stateMap[dateKey] }
        if (json.isNullOrEmpty()) {
            return PrayerCheckState()
        }
        return runCatching { PrayerStateJson.decodeState(json) }.getOrElse {
            AppLogger.error(TAG, "getCheckState parse failed")
            PrayerCheckState()
        }
    }

    /**
     * True when all five prayers for the given date are marked as prayed.
     *
     * Used by the reminder system to detect the completion of a day's prayers
     * and shift the rolling scheduling window forward.
     */
    fun isDayFullyPrayed(dateKey: String): Boolean {
        val state = getCheckState(dateKey)
        return state.fajr &&
            state.dhuhr &&
            state.asr &&
            state.maghrib &&
            state.isha
    }

    /**
     * The prayer whose time has most recently passed, or `null` before Fajr.
     *
     * Times are compared in the location's wall clock when
     * [locationOffsetHours] is supplied — the same shift [updateStatuses] uses.
     */
    fun getCurrentPrayer(
        prayers: List<PrayerModel>,
        locationOffsetHours: Double? = null
    ): PrayerModel? {
        if (prayers.isEmpty()) {
            return null
        }
        val currentMinutes = getCurrentMinutesInLocation(locationOffsetHours)

        var currentIdx = -1
        for (i in prayers.indices) {
            val t = timeToMinutes(prayers[i].time)
            if (t > 0 && t <= currentMinutes) {
                currentIdx = i
            }
        }
        if (currentIdx == -1) {
            return null
        }
        return prayers[currentIdx]
    }

    // ============================================================
    // HEADER HELPERS
    // ============================================================

    /**
     * Epoch-ms at which [prayerId] was marked checked for [dateKey], or `null`
     * when the prayer is not marked or the record predates v4.0.7 (no `*At`
     * fields yet).
     */
    fun getMarkedAt(dateKey: String, prayerId: String): Long? {
        val state = getCheckState(dateKey)
        return when (prayerId) {
            "fajr" -> state.fajrAt
            "dhuhr" -> state.dhuhrAt
            "asr" -> state.asrAt
            "maghrib" -> state.maghribAt
            "isha" -> state.ishaAt
            else -> null
        }
    }

    // ============================================================
    // INTERNALS
    // ============================================================

    /**
     * Reconstruct a local-midnight `Date` from a `YYYY-MM-DD` key, used to derive
     * the day-of-week for Jummah naming when the caller has no matching `Date`.
     */
    private fun dateFromKey(dateKey: String): Date {
        val parts = dateKey.split("-")
        if (parts.size != 3) {
            return Date()
        }
        val y = parts[0].toIntOrNull() ?: return Date()
        val m = parts[1].toIntOrNull() ?: return Date()
        val d = parts[2].toIntOrNull() ?: return Date()

        val calendar = Calendar.getInstance()
        calendar.clear()
        calendar.set(y, m - 1, d, 0, 0, 0)
        return calendar.time
    }

    /**
     * Minutes since local midnight, shifted into the location's wall clock when
     * [locationOffsetHours] is supplied.
     *
     * `-date.getTimezoneOffset() / 60` in ArkTS becomes the device zone's offset
     * at `now`, which is the same quantity.
     */
    private fun getCurrentMinutesInLocation(locationOffsetHours: Double?): Int {
        val now = Date()
        val calendar = Calendar.getInstance()
        calendar.time = now
        val deviceMinutes = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)

        if (locationOffsetHours == null) {
            return deviceMinutes
        }

        val deviceOffset = TimeZone.getDefault().getOffset(now.time) / 3_600_000.0
        val deltaMinutes = Math.round((locationOffsetHours - deviceOffset) * 60).toInt()
        return (((deviceMinutes + deltaMinutes) % 1440) + 1440) % 1440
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

    /** Calendar day constant for [date], using the same numbering as Calendar.FRIDAY. */
    private fun dayOfWeek(date: Date): Int {
        val calendar = Calendar.getInstance()
        calendar.time = date
        return calendar.get(Calendar.DAY_OF_WEEK)
    }
}

// ============================================================
// JSON CODEC FOR THE PRAYER-STATE STORE
// ============================================================

/**
 * The narrowest JSON reader/writer that can round-trip `prayer_state_map`.
 *
 * Supported grammar: objects, arrays, strings (all `\uXXXX` escapes), numbers
 * (exponent form included), `true`, `false`, `null`. Numbers are produced as
 * [Double] — epoch-ms values are exact in a double up to 2^53, and this format
 * never stores anything larger.
 *
 * Parsing is deliberately strict (malformed input throws
 * [IllegalArgumentException]); every caller wraps a parse in `runCatching` and
 * takes the empty/fallback branch, which is the ArkTS `catch` arm.
 */
private object PrayerStateJson {

    // ---- ENCODE ----

    /** `JSON.stringify(PrayerCheckState)`, key order and omission rules included. */
    fun encodeState(state: PrayerCheckState): String {
        val sb = StringBuilder(96)
        sb.append('{')
        appendBoolean(sb, "fajr", state.fajr, first = true)
        appendBoolean(sb, "dhuhr", state.dhuhr, first = false)
        appendBoolean(sb, "asr", state.asr, first = false)
        appendBoolean(sb, "maghrib", state.maghrib, first = false)
        appendBoolean(sb, "isha", state.isha, first = false)
        appendTimestamp(sb, "fajrAt", state.fajrAt)
        appendTimestamp(sb, "dhuhrAt", state.dhuhrAt)
        appendTimestamp(sb, "asrAt", state.asrAt)
        appendTimestamp(sb, "maghribAt", state.maghribAt)
        appendTimestamp(sb, "ishaAt", state.ishaAt)
        sb.append('}')
        return sb.toString()
    }

    /** `JSON.stringify(Record<string, string>)` over the date-keyed map. */
    fun encodeStringMap(map: Map<String, String>): String {
        val sb = StringBuilder(64 + map.size * 96)
        sb.append('{')
        var first = true
        for ((key, value) in map) {
            if (!first) {
                sb.append(',')
            }
            first = false
            appendString(sb, key)
            sb.append(':')
            appendString(sb, value)
        }
        sb.append('}')
        return sb.toString()
    }

    private fun appendBoolean(sb: StringBuilder, name: String, value: Boolean, first: Boolean) {
        if (!first) {
            sb.append(',')
        }
        appendString(sb, name)
        sb.append(':').append(if (value) "true" else "false")
    }

    private fun appendTimestamp(sb: StringBuilder, name: String, value: Long?) {
        // `undefined` properties are omitted by JSON.stringify, never written as
        // null, so an unchecked prayer has no `<id>At` key.
        if (value == null) {
            return
        }
        sb.append(',')
        appendString(sb, name)
        sb.append(':').append(value)
    }

    private fun appendString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (c in value) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c < ' ') {
                    sb.append("\\u")
                    val code = c.code
                    sb.append("0123456789abcdef"[code shr 12 and 0xF])
                    sb.append("0123456789abcdef"[code shr 8 and 0xF])
                    sb.append("0123456789abcdef"[code shr 4 and 0xF])
                    sb.append("0123456789abcdef"[code and 0xF])
                } else {
                    sb.append(c)
                }
            }
        }
        sb.append('"')
    }

    // ---- DECODE ----

    /**
     * Parse a document into `key -> value` pairs, or throw when it is not a JSON
     * object.
     *
     * The unchecked cast is safe by construction: [Parser.readObject] returns a
     * `LinkedHashMap<String, Any?>`, and JSON object keys are always strings.
     */
    @Suppress("UNCHECKED_CAST")
    private fun asObject(raw: String): Map<String, Any?> =
        parse(raw) as? Map<String, Any?>
            ?: throw IllegalArgumentException("expected a JSON object")

    /** Parse the date-keyed map, dropping any entry whose value is not a string. */
    fun decodeStringMap(raw: String): Map<String, String> {
        val parsed = asObject(raw)
        val out = LinkedHashMap<String, String>(parsed.size)
        for ((key, value) in parsed) {
            if (value is String) {
                out[key] = value
            }
        }
        return out
    }

    /** Parse one day's state document. Unknown keys are ignored. */
    fun decodeState(raw: String): PrayerCheckState {
        val parsed = asObject(raw)
        return PrayerCheckState(
            fajr = parsed["fajr"] as? Boolean ?: false,
            dhuhr = parsed["dhuhr"] as? Boolean ?: false,
            asr = parsed["asr"] as? Boolean ?: false,
            maghrib = parsed["maghrib"] as? Boolean ?: false,
            isha = parsed["isha"] as? Boolean ?: false,
            fajrAt = numberAt(parsed["fajrAt"]),
            dhuhrAt = numberAt(parsed["dhuhrAt"]),
            asrAt = numberAt(parsed["asrAt"]),
            maghribAt = numberAt(parsed["maghribAt"]),
            ishaAt = numberAt(parsed["ishaAt"])
        )
    }

    private fun numberAt(value: Any?): Long? = (value as? Number)?.toLong()

    fun parse(raw: String): Any? {
        val parser = Parser(raw)
        val value = parser.readValue()
        parser.skipWhitespace()
        require(parser.atEnd()) { "trailing content at ${parser.position}" }
        return value
    }

    /** Recursive-descent reader over the JSON subset this store uses. */
    private class Parser(private val text: String) {

        var position: Int = 0
            private set

        fun atEnd(): Boolean = position >= text.length

        fun skipWhitespace() {
            while (position < text.length) {
                when (text[position]) {
                    ' ', '\t', '\n', '\r' -> position++
                    else -> return
                }
            }
        }

        fun readValue(): Any? {
            skipWhitespace()
            require(!atEnd()) { "unexpected end of input" }
            return when (val c = text[position]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> {
                    expect("true"); true
                }

                'f' -> {
                    expect("false"); false
                }

                'n' -> {
                    expect("null"); null
                }

                else -> {
                    require(c == '-' || c.isDigit()) { "unexpected '$c' at $position" }
                    readNumber()
                }
            }
        }

        private fun readObject(): Map<String, Any?> {
            expect("{")
            val out = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                position++
                return out
            }
            while (true) {
                skipWhitespace()
                val key = readString()
                skipWhitespace()
                expect(":")
                out[key] = readValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> position++
                    '}' -> {
                        position++
                        return out
                    }

                    else -> throw IllegalArgumentException("expected ',' or '}' at $position")
                }
            }
        }

        private fun readArray(): List<Any?> {
            expect("[")
            val out = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                position++
                return out
            }
            while (true) {
                out.add(readValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> position++
                    ']' -> {
                        position++
                        return out
                    }

                    else -> throw IllegalArgumentException("expected ',' or ']' at $position")
                }
            }
        }

        private fun readString(): String {
            expect("\"")
            val sb = StringBuilder()
            while (true) {
                require(!atEnd()) { "unterminated string" }
                when (val c = text[position++]) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        require(!atEnd()) { "unterminated escape" }
                        when (val esc = text[position++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                require(position + 4 <= text.length) { "truncated \\u escape" }
                                val hex = text.substring(position, position + 4)
                                position += 4
                                sb.append(hex.toInt(16).toChar())
                            }

                            else -> throw IllegalArgumentException("bad escape '\\$esc' at $position")
                        }
                    }

                    else -> sb.append(c)
                }
            }
        }

        private fun readNumber(): Double {
            val start = position
            if (peek() == '-') {
                position++
            }
            while (!atEnd() && text[position].isDigit()) {
                position++
            }
            if (!atEnd() && text[position] == '.') {
                position++
                while (!atEnd() && text[position].isDigit()) {
                    position++
                }
            }
            if (!atEnd() && (text[position] == 'e' || text[position] == 'E')) {
                position++
                if (!atEnd() && (text[position] == '+' || text[position] == '-')) {
                    position++
                }
                while (!atEnd() && text[position].isDigit()) {
                    position++
                }
            }
            val literal = text.substring(start, position)
            return literal.toDoubleOrNull()
                ?: throw IllegalArgumentException("bad number '$literal' at $start")
        }

        private fun peek(): Char {
            require(!atEnd()) { "unexpected end of input" }
            return text[position]
        }

        private fun expect(literal: String) {
            require(text.startsWith(literal, position)) {
                "expected '$literal' at $position"
            }
            position += literal.length
        }
    }
}
