// app/src/main/java/com/siratcompanion/android/tasbih/TasbihStorage.kt

package com.siratcompanion.android.tasbih

import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * What [TasbihStorage.load] returns: the whole state, rehydrated.
 *
 * @param activeDhikrIndex index into the active tasbih's `dhikrs`, clamped at
 *   load time so a deleted dhikr cannot leave a dangling index behind.
 */
data class TasbihLoadResult(
    val tasbihs: List<Tasbih>,
    val activeTasbihId: String,
    val activeDhikrIndex: Int
)

/**
 * Persistence for the Tasbih tracker.
 *
 * Ported 1:1 from `tasbih/TasbihStorage.ets`. The store is three preference
 * values, all kept under their ArkTS names so a HarmonyOS backup imports
 * unchanged:
 *
 * | key                    | value                                          |
 * |------------------------|------------------------------------------------|
 * | `tasbihs_data`         | JSON array of tasbihs                          |
 * | `tasbih_active_id`     | id of the selected tasbih                      |
 * | `tasbih_active_dhikr`  | index of the selected dhikr inside it          |
 *
 * ## Cache
 *
 * The ArkTS class kept a process-lifetime cache of the decoded list because
 * the indicator re-reads state on every count increment. [cachedTasbihs] and
 * friends are that cache, and [save] is the single write path that updates it.
 * A day rollover is scanned at most once per calendar day ([lastRolloverDateKey])
 * so a counting session never re-walks the state tree per tap.
 *
 * ## Version counter
 *
 * [save] bumps [StorageKeys.TASBIH_STATE_VERSION] *before* the disk write, even
 * when the write fails, because the in-memory cache (already updated) is what
 * the UI renders. The Android equivalent of the ArkTS `AppStorage` bump is
 * [AppState.bump], which persists the counter and invalidates its readers.
 *
 * ## Concurrency
 *
 * The original ran on a single JS thread and got its ordering for free. Here a
 * [Mutex] serializes [load] and [save] so a rollover triggered by two rapid
 * callers cannot interleave with a save and persist a half-applied list.
 */
object TasbihStorage {

    private const val TAG = "TasbihStorage"

    /**
     * Preference store name in the ArkTS build. The Android port keeps every
     * key in the app's single `PreferencesHelper` store instead of a dedicated
     * `tasbih_prefs` file; the *keys* and their value formats are unchanged, so
     * an importer only has to read `tasbihs_data` (plus the two selection keys)
     * regardless of which store it finds them in.
     */
    const val PREF_STORE = "tasbih_prefs"

    const val KEY_TASBIHS = "tasbihs_data"
    const val KEY_ACTIVE = "tasbih_active_id"
    const val KEY_ACTIVE_DHK = "tasbih_active_dhikr"

    private val mutex = Mutex()

    // ADD MEMORY CACHE to prevent UI freeze on fast flicking.
    @Volatile
    var cachedTasbihs: List<Tasbih>? = null

    @Volatile
    var cachedActiveTasbihId: String = ""

    @Volatile
    var cachedActiveDhikrIndex: Int = 0

    /**
     * The `YYYY-MM-DD` on which [TasbihManager.rollOverStaleCounts] last
     * completed for the current cache. Empty means "never run this session" —
     * the next [load] always scans.
     *
     * The rollover is O(tasbihs × dhikrs × history) and only has work to do
     * once per calendar day. Without this gate, every [load] call — including
     * the one fired by the indicator on every count increment — would re-walk
     * the entire state tree. Also invalidated implicitly by date comparison: if
     * the clock crosses midnight (or the device clock is changed), the next
     * `todayKey()` differs and the scan re-runs.
     */
    private var lastRolloverDateKey: String = ""

    // ============================================================
    // LOAD
    // ============================================================

    /**
     * Load the tracker state, preferring the in-memory cache.
     *
     * @param defaults seeded on first run, and whenever the persisted list is
     *   empty or unreadable — [TasbihManager.createDefaults] in the app.
     */
    suspend fun load(defaults: List<Tasbih>): TasbihLoadResult = mutex.withLock {
        withContext(Dispatchers.IO) { loadLocked(defaults) }
    }

    private suspend fun loadLocked(defaults: List<Tasbih>): TasbihLoadResult {
        val today = TasbihManager.todayKey()
        val needsRollover = lastRolloverDateKey != today

        // 1. Return from cache instantly.
        val cached = cachedTasbihs
        if (cached != null) {
            if (needsRollover) {
                val rolled = TasbihManager.rollOverStaleCounts(cached)
                lastRolloverDateKey = today
                if (rolled !== cached) {
                    cachedTasbihs = rolled
                    saveLocked(rolled, cachedActiveTasbihId, cachedActiveDhikrIndex)
                }
            }
            return TasbihLoadResult(
                tasbihs = cachedTasbihs ?: cached,
                activeTasbihId = cachedActiveTasbihId,
                activeDhikrIndex = cachedActiveDhikrIndex
            )
        }

        // 2. Load from disk if the cache is empty.
        try {
            val json = PreferencesHelper.getString(KEY_TASBIHS, "")
            var tasbihs: List<Tasbih> =
                if (json.isNotEmpty()) decodeTasbihs(json) else emptyList()
            if (tasbihs.isEmpty()) {
                tasbihs = defaults
            }

            tasbihs = tasbihs.map { normalizeNameKey(it) }

            if (needsRollover) {
                val rolled = TasbihManager.rollOverStaleCounts(tasbihs)
                if (rolled !== tasbihs) {
                    tasbihs = rolled
                }
                lastRolloverDateKey = today
            }

            // An empty default list means there is nothing to select; the ArkTS
            // code threw on `tasbihs[0].id` here and fell into its catch, which
            // returned the same empty result without populating the cache.
            if (tasbihs.isEmpty()) {
                return TasbihLoadResult(
                    tasbihs = defaults,
                    activeTasbihId = "",
                    activeDhikrIndex = 0
                )
            }

            val activeId = PreferencesHelper.getString(KEY_ACTIVE, "")
            val activeTasbihId =
                if (tasbihs.any { it.id == activeId }) activeId else tasbihs[0].id

            val rawIdx = PreferencesHelper.getInt(KEY_ACTIVE_DHK, 0)
            val tasbih = tasbihs.firstOrNull { it.id == activeTasbihId }
            val maxIdx = if (tasbih != null && tasbih.dhikrs.isNotEmpty()) {
                tasbih.dhikrs.size - 1
            } else {
                0
            }
            val activeDhikrIndex = minOf(maxOf(0, rawIdx), maxIdx)

            // 3. Save to cache.
            cachedTasbihs = tasbihs
            cachedActiveTasbihId = activeTasbihId
            cachedActiveDhikrIndex = activeDhikrIndex

            if (needsRollover) {
                // Cold load always persists the (possibly rolled) state so
                // migrations from older builds take effect even if the user
                // does nothing else today.
                saveLocked(tasbihs, activeTasbihId, activeDhikrIndex)
            }

            return TasbihLoadResult(
                tasbihs = tasbihs,
                activeTasbihId = activeTasbihId,
                activeDhikrIndex = activeDhikrIndex
            )
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "load failed: ${t.message}")
            return TasbihLoadResult(
                tasbihs = defaults,
                activeTasbihId = if (defaults.isNotEmpty()) defaults[0].id else "",
                activeDhikrIndex = 0
            )
        }
    }

    // ============================================================
    // SAVE
    // ============================================================

    /**
     * Persist the state and update the cache.
     *
     * Order is deliberate and matches the ArkTS method:
     *
     * 1. update the in-memory cache (the source of truth for every reader),
     * 2. bump the state-version counter (even if the write below fails),
     * 3. write to disk and flush.
     */
    suspend fun save(
        tasbihs: List<Tasbih>,
        activeTasbihId: String,
        activeDhikrIndex: Int
    ): Unit = mutex.withLock {
        withContext(Dispatchers.IO) {
            saveLocked(tasbihs, activeTasbihId, activeDhikrIndex)
        }
    }

    private suspend fun saveLocked(
        tasbihs: List<Tasbih>,
        activeTasbihId: String,
        activeDhikrIndex: Int
    ) {
        // 1. Update the in-memory cache.
        cachedTasbihs = tasbihs
        cachedActiveTasbihId = activeTasbihId
        cachedActiveDhikrIndex = activeDhikrIndex

        // 2. Bump the version counter BEFORE the disk write. It must fire even
        //    if the write fails: the UI is already showing the new state from
        //    the cache, and a silent divergence between the UI and memory is
        //    worse than a logged write failure.
        AppState.bump(StorageKeys.TASBIH_STATE_VERSION)

        // 3. Persist to disk.
        try {
            PreferencesHelper.setString(KEY_TASBIHS, encodeTasbihs(tasbihs))
            PreferencesHelper.setString(KEY_ACTIVE, activeTasbihId)
            PreferencesHelper.setInt(KEY_ACTIVE_DHK, activeDhikrIndex)
            PreferencesHelper.flushNow()
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "save failed — cache/disk may diverge: ${t.message}")
        }
    }

    // ============================================================
    // NORMALIZATION ON LOAD
    // ============================================================

    /**
     * Re-derive the localized name key for one tasbih, exactly as the ArkTS
     * `load()` did inline: a missing or empty key is recovered from the three
     * shipped default names, so data written before the keys existed (and a
     * nameKey dropped by a count, see [TasbihManager.increment]) localizes again
     * on the next cold load. Unknown names keep whatever key they had.
     */
    private fun normalizeNameKey(t: Tasbih): Tasbih {
        var nameKey = t.nameKey
        if (nameKey.isNullOrEmpty()) {
            nameKey = when (t.name) {
                "Classic 33" -> "tasbih_default_classic_name"
                "Tahlil 100" -> "tasbih_default_tahlil_name"
                "Istighfar" -> "tasbih_default_istighfar_name"
                else -> nameKey
            }
        }
        return t.copy(nameKey = nameKey)
    }

    // ============================================================
    // JSON — keys are the ArkTS field names, optional fields omitted when unset
    // ============================================================

    /** Serialize the list exactly as `JSON.stringify(tasbihs)` did. */
    private fun encodeTasbihs(tasbihs: List<Tasbih>): String {
        val array = JSONArray()
        for (t in tasbihs) {
            array.put(encodeTasbih(t))
        }
        return array.toString()
    }

    private fun encodeTasbih(t: Tasbih): JSONObject = JSONObject().apply {
        put("id", t.id)
        put("name", t.name)
        t.nameKey?.let { put("nameKey", it) }

        val dhikrsArray = JSONArray()
        for (d in t.dhikrs) {
            dhikrsArray.put(encodeDhikr(d))
        }
        put("dhikrs", dhikrsArray)

        put("createdAt", t.createdAt)
        put("lifetimeCount", t.lifetimeCount)
        t.theme?.let { theme ->
            put(
                "theme",
                JSONObject()
                    .put("color", theme.color.value)
                    .put("finish", theme.finish.value)
            )
        }
        t.themePresetId?.let { put("themePresetId", it) }

        val historyArray = JSONArray()
        for (log in t.history) {
            val dhikrCounts = JSONArray()
            for (dc in log.dhikrCounts) {
                dhikrCounts.put(
                    JSONObject()
                        .put("dhikrId", dc.dhikrId)
                        .put("count", dc.count)
                )
            }
            historyArray.put(
                JSONObject()
                    .put("dateKey", log.dateKey)
                    .put("dhikrCounts", dhikrCounts)
            )
        }
        put("history", historyArray)

        val boundArray = JSONArray()
        for (prayerId in t.boundPrayerIds) {
            boundArray.put(prayerId)
        }
        put("boundPrayerIds", boundArray)

        val completions = JSONObject()
        for ((prayerId, dateKey) in t.prayerCompletions) {
            completions.put(prayerId, dateKey)
        }
        put("prayerCompletions", completions)
    }

    private fun encodeDhikr(d: Dhikr): JSONObject = JSONObject().apply {
        put("id", d.id)
        put("arabic", d.arabic)
        put("transliteration", d.transliteration)
        put("translation", d.translation)
        d.transliterationKey?.let { put("transliterationKey", it) }
        d.translationKey?.let { put("translationKey", it) }
        put("target", d.target)
        put("count", d.count)
        d.lastCountDate?.let { put("lastCountDate", it) }
        d.dailyTotal?.let { put("dailyTotal", it) }
        d.liveCounts?.let { counts ->
            val obj = JSONObject()
            for ((prayerId, count) in counts) {
                obj.put(prayerId, count)
            }
            put("liveCounts", obj)
        }
    }

    /** Parse the persisted array; a malformed element is skipped. */
    private fun decodeTasbihs(json: String): List<Tasbih> {
        val array = JSONArray(json)
        val out = ArrayList<Tasbih>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            out.add(decodeTasbih(obj))
        }
        return out
    }

    private fun decodeTasbih(o: JSONObject): Tasbih {
        val dhikrs = ArrayList<Dhikr>()
        val dhikrsArray = o.optJSONArray("dhikrs")
        if (dhikrsArray != null) {
            for (i in 0 until dhikrsArray.length()) {
                val d = dhikrsArray.optJSONObject(i) ?: continue
                dhikrs.add(decodeDhikr(d))
            }
        }

        val history = ArrayList<TasbihDayLog>()
        val historyArray = o.optJSONArray("history")
        if (historyArray != null) {
            for (i in 0 until historyArray.length()) {
                val log = historyArray.optJSONObject(i) ?: continue
                val counts = ArrayList<DhikrDayCount>()
                val countsArray = log.optJSONArray("dhikrCounts")
                if (countsArray != null) {
                    for (j in 0 until countsArray.length()) {
                        val dc = countsArray.optJSONObject(j) ?: continue
                        counts.add(
                            DhikrDayCount(
                                dhikrId = dc.optString("dhikrId", ""),
                                count = dc.optInt("count", 0)
                            )
                        )
                    }
                }
                history.add(
                    TasbihDayLog(
                        dateKey = log.optString("dateKey", ""),
                        dhikrCounts = counts
                    )
                )
            }
        }

        val boundPrayerIds = ArrayList<String>()
        val boundArray = o.optJSONArray("boundPrayerIds")
        if (boundArray != null) {
            for (i in 0 until boundArray.length()) {
                val value = boundArray.opt(i)
                if (value is String) {
                    boundPrayerIds.add(value)
                }
            }
        }

        val prayerCompletions = LinkedHashMap<String, String>()
        val completionsObj = o.optJSONObject("prayerCompletions")
        if (completionsObj != null) {
            val keys = completionsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (!completionsObj.isNull(key)) {
                    prayerCompletions[key] = completionsObj.optString(key, "")
                }
            }
        }

        // `typeof t.lifetimeCount === 'number'` — a non-numeric value (or a
        // missing one) becomes 0 rather than being coerced from a string.
        val lifetimeCount = (o.opt("lifetimeCount") as? Number)?.toInt() ?: 0

        val presetIdRaw = optString(o, "themePresetId")
        val themePresetId = if (!presetIdRaw.isNullOrEmpty()) presetIdRaw else null

        return Tasbih(
            id = o.optString("id", ""),
            name = o.optString("name", ""),
            nameKey = optString(o, "nameKey"),
            dhikrs = dhikrs,
            createdAt = (o.opt("createdAt") as? Number)?.toLong() ?: 0L,
            lifetimeCount = lifetimeCount,
            theme = decodeTheme(o.optJSONObject("theme")),
            themePresetId = themePresetId,
            history = history,
            boundPrayerIds = boundPrayerIds,
            prayerCompletions = prayerCompletions
        )
    }

    private fun decodeDhikr(o: JSONObject): Dhikr {
        val transliteration = o.optString("transliteration", "")
        val translation = o.optString("translation", "")

        var transliterationKey = optString(o, "transliterationKey")
        if (transliterationKey.isNullOrEmpty()) {
            transliterationKey = when (transliteration) {
                "SubhanAllah" -> "dhikr_subhanallah_translit"
                "Alhamdulillah" -> "dhikr_alhamdulillah_translit"
                "Allahu Akbar" -> "dhikr_allahuakbar_translit"
                "La ilaha illallahu wahdahu la sharika lah" ->
                    "dhikr_tahlil_translit"
                "Astaghfirullah" -> "dhikr_istighfar_translit"
                else -> transliterationKey
            }
        }

        var translationKey = optString(o, "translationKey")
        if (translationKey.isNullOrEmpty()) {
            translationKey = when (translation) {
                "Glory be to Allah" -> "dhikr_subhanallah_trans"
                "All praise is for Allah" -> "dhikr_alhamdulillah_trans"
                "Allah is the Greatest" -> "dhikr_allahuakbar_trans"
                "There is no god but Allah, alone, without partner" ->
                    "dhikr_tahlil_trans"
                "I seek forgiveness from Allah" -> "dhikr_istighfar_trans"
                else -> translationKey
            }
        }

        val liveCountsObj = o.optJSONObject("liveCounts")
        val liveCounts = if (liveCountsObj == null) {
            null
        } else {
            val map = LinkedHashMap<String, Int>()
            val keys = liveCountsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                map[key] = liveCountsObj.optInt(key, 0)
            }
            map
        }

        return Dhikr(
            id = o.optString("id", ""),
            arabic = o.optString("arabic", ""),
            transliteration = transliteration,
            translation = translation,
            transliterationKey = transliterationKey,
            translationKey = translationKey,
            target = o.optInt("target", 0),
            count = o.optInt("count", 0),
            lastCountDate = optString(o, "lastCountDate"),
            dailyTotal = optIntOrNull(o, "dailyTotal"),
            liveCounts = liveCounts
        )
    }

    private fun decodeTheme(o: JSONObject?): TasbihTheme? {
        if (o == null) {
            return null
        }
        val color = TasbihColor.fromValue(optString(o, "color")) ?: return null
        val finish = TasbihFinish.fromValue(optString(o, "finish")) ?: return null
        return TasbihTheme(color = color, finish = finish)
    }

    /** `optString` that maps an absent or explicit JSON `null` to `null`. */
    private fun optString(o: JSONObject, key: String): String? =
        if (!o.has(key) || o.isNull(key)) null else o.optString(key)

    /** `optInt` that maps an absent or explicit JSON `null` to `null`. */
    private fun optIntOrNull(o: JSONObject, key: String): Int? =
        if (!o.has(key) || o.isNull(key)) null else o.optInt(key, 0)
}
