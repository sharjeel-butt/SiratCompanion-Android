// app/src/main/java/com/siratcompanion/android/hijricalendar/CustomEventStorage.kt

package com.siratcompanion.android.hijricalendar

import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistence for user-created calendar events.
 *
 * Ported 1:1 from `hijricalendar/CustomEventStorage.ets`:
 *
 * - the whole list is one JSON string under the preference key
 *   `custom_events` (kept verbatim so a HarmonyOS backup imports unchanged);
 * - [load] migrates events written before `recurrence` existed, deriving
 *   `yearly` from the `hijriYear === -1` sentinel and `none` otherwise;
 * - every [save] bumps [StorageKeys.CUSTOM_EVENTS_VERSION] so anything bound
 *   to that counter (the Home events card) re-reads immediately instead of
 *   waiting for the next foreground tick.
 *
 * The HarmonyOS class had no queue: callers read the list, mutate it and save
 * it back synchronously from the UI thread. Writes here are serialized by
 * [PreferencesHelper] itself (one shared [android.content.SharedPreferences]
 * editor), so the same caller pattern stays correct.
 */
object CustomEventStorage {

    private const val TAG = "CustomEventStorage"

    /** Prefixed `custom_events` in the ArkTS build; the value is the JSON array. */
    private const val KEY_CUSTOM_EVENTS = "custom_events"

    /**
     * Load every custom event.
     *
     * Never throws — a missing key, malformed JSON or a non-array value all
     * degrade to an empty list, exactly like the ArkTS `catch` branch.
     */
    suspend fun load(): List<CustomEvent> = withContext(Dispatchers.IO) {
        try {
            val json = PreferencesHelper.getString(KEY_CUSTOM_EVENTS, "[]")
            val array = JSONArray(json)
            val out = ArrayList<CustomEvent>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                out.add(parseEvent(obj))
            }
            out
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "load failed: ${t.message}")
            emptyList()
        }
    }

    /**
     * Persist [events], then bump [StorageKeys.CUSTOM_EVENTS_VERSION].
     *
     * The bump happens after the write, matching the ArkTS order: pages read
     * the new value when they re-render on the counter change.
     */
    suspend fun save(events: List<CustomEvent>): Unit = withContext(Dispatchers.IO) {
        val array = JSONArray()
        for (event in events) {
            array.put(toJson(event))
        }
        PreferencesHelper.setString(KEY_CUSTOM_EVENTS, array.toString())
        AppState.bump(StorageKeys.CUSTOM_EVENTS_VERSION)
    }

    /**
     * Stable identifier in the ArkTS format `evt_<epochMillis>_<0..9999>`.
     *
     * Kept in the original format (prefix included) because ids are persisted
     * and referenced by calendar-reminder records.
     */
    fun generateId(): String =
        "evt_${System.currentTimeMillis()}_${(Math.random() * 10000).toInt()}"

    // ============================================================
    // JSON mapping — keys are the ArkTS field names.
    // ============================================================

    private fun toJson(event: CustomEvent): JSONObject = JSONObject().apply {
        put("id", event.id)
        put("title", event.title)
        put("hijriYear", event.hijriYear)
        put("hijriMonth", event.hijriMonth)
        put("hijriDay", event.hijriDay)
        put("notificationEnabled", event.notificationEnabled)
        event.inputType?.let { put("inputType", it) }
        event.recurrence?.let { put("recurrence", it.value) }
        event.gregorianDayOfWeek?.let { put("gregorianDayOfWeek", it) }
    }

    private fun parseEvent(obj: JSONObject): CustomEvent {
        val hijriYear = obj.optInt("hijriYear", 0)
        val rawRecurrence = optString(obj, "recurrence")

        // Migration: an absent (or empty) recurrence is derived from the
        // hijriYear sentinel — `-1` meant "repeats every year", anything else
        // "one specific year". A recurrence value we do not recognise is left
        // unmapped rather than overwritten, mirroring the ArkTS check `if
        // (!ev.recurrence)`, which only treated a falsy value as missing.
        val recurrence: RecurrenceType? = if (rawRecurrence.isNullOrEmpty()) {
            if (hijriYear == -1) RecurrenceType.YEARLY else RecurrenceType.NONE
        } else {
            RecurrenceType.fromValue(rawRecurrence)
        }

        return CustomEvent(
            id = optString(obj, "id") ?: "",
            title = optString(obj, "title") ?: "",
            hijriYear = hijriYear,
            hijriMonth = obj.optInt("hijriMonth", 0),
            hijriDay = obj.optInt("hijriDay", 0),
            notificationEnabled = boolOf(obj, "notificationEnabled"),
            inputType = optString(obj, "inputType"),
            recurrence = recurrence,
            gregorianDayOfWeek = optIntOrNull(obj, "gregorianDayOfWeek")
        )
    }

    /** `optString` that maps an absent or explicit JSON `null` to `null`. */
    private fun optString(obj: JSONObject, key: String): String? =
        if (!obj.has(key) || obj.isNull(key)) null else obj.optString(key)

    /** `optInt` that maps an absent or explicit JSON `null` to `null`. */
    private fun optIntOrNull(obj: JSONObject, key: String): Int? =
        if (!obj.has(key) || obj.isNull(key)) null else obj.optInt(key, 0)

    /** Strict boolean read: only a JSON `true` is `true`. */
    private fun boolOf(obj: JSONObject, key: String): Boolean =
        obj.opt(key) as? Boolean ?: false
}
