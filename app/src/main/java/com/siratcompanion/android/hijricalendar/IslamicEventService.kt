// app/src/main/java/com/siratcompanion/android/hijricalendar/IslamicEventService.kt

package com.siratcompanion.android.hijricalendar

import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AssetReader
import com.siratcompanion.android.core.RawPaths
import org.json.JSONArray
import org.json.JSONObject

/**
 * Loads and exposes the bundled Islamic events (`events/islamic_events.json`).
 *
 * ## Port notes
 *
 * - The ArkTS version decoded a rawfile with `util.TextDecoder` inside an
 *   `async init(context)`. Android's [AssetReader] is synchronous, so
 *   [init] is a plain blocking function; call it from a background thread
 *   when starting the app if you want to avoid the first lazy read on the
 *   main thread. The Promise existed only because `getRawFileContent` is
 *   asynchronous, not because the work is concurrent.
 * - Loading is lazy: [getEvents] and the per-event accessors trigger
 *   [init] on first use. A failed load is recorded and not retried on
 *   every calendar cell (the ArkTS build called `init` once at startup, so
 *   that is the same effective behaviour).
 * - [installEvents] lets a JVM unit test (or a Compose preview) inject
 *   events without touching Android assets. This is the only file in the
 *   package that touches Android ([AssetReader]) or `org.json`.
 *
 * ## Localization
 *
 * [getEventName] / [getEventDesc] take the app language and read the
 * `translations` object from the bundled JSON — exactly like the ArkTS
 * implementation. No localization helper is imported; callers pass their
 * current language tag (`en`, `ar`, `zh`, …).
 */
object IslamicEventService {

    private data class EventTranslation(
        val name: String,
        val desc: String
    )

    private data class EventRecord(
        val event: IslamicEvent,
        val translations: Map<String, EventTranslation>
    )

    private enum class LoadState {
        NOT_LOADED,
        LOADED,
        FAILED
    }

    private var records: List<EventRecord> = emptyList()

    @Volatile
    private var loadState: LoadState = LoadState.NOT_LOADED

    /**
     * Load the bundled event catalogue. A call after a successful load is
     * a no-op; a call after a failure retries, matching the ArkTS
     * `if (isLoaded) return;` guard. Failures are logged and leave the
     * service empty, matching the ArkTS catch-and-log behaviour. Lazy
     * callers ([ensureLoaded]) only attempt once so a missing asset cannot
     * cause a file read per calendar cell.
     */
    @Synchronized
    fun init() {
        if (loadState == LoadState.LOADED) {
            return
        }

        val json = AssetReader.readJsonArray(RawPaths.EVENTS)
        if (json == null) {
            loadState = LoadState.FAILED
            AppLogger.error(
                "IslamicEventService",
                "Failed to load ${RawPaths.EVENTS}"
            )
            return
        }

        try {
            records = parseEvents(json)
            loadState = LoadState.LOADED
            AppLogger.info(
                "IslamicEventService",
                "Loaded ${records.size} Islamic events"
            )
        } catch (e: Exception) {
            loadState = LoadState.FAILED
            AppLogger.error(
                "IslamicEventService",
                "Failed to load ${RawPaths.EVENTS}",
                e
            )
        }
    }

    /**
     * Inject an already-built event list. Intended for unit tests and
     * previews: the bundled JSON translator is bypassed and no Android API
     * is touched. Event names are also registered as their English
     * translation so [getEventName] keeps returning a usable label.
     */
    @Synchronized
    fun installEvents(events: List<IslamicEvent>) {
        records = events.map { event ->
            val translations = if (event.name.isNotEmpty()) {
                mapOf("en" to EventTranslation(event.name, ""))
            } else {
                emptyMap()
            }
            EventRecord(event, translations)
        }
        loadState = LoadState.LOADED
    }

    fun getEvents(perspective: String): List<IslamicEvent> {
        ensureLoaded()
        val out = ArrayList<IslamicEvent>()
        for (record in records) {
            if (matchesPerspective(record.event.sect.value, perspective)) {
                out.add(record.event)
            }
        }
        return out
    }

    // New accessors for citation UI
    fun getEventSources(key: String): List<IslamicEventSource> {
        ensureLoaded()
        val e = findRecord(key)
        return e?.event?.sources ?: emptyList()
    }

    fun getEventDuas(key: String): List<String> {
        ensureLoaded()
        val e = findRecord(key)
        return e?.event?.duas ?: emptyList()
    }

    fun getEventRecitations(key: String): List<String> {
        ensureLoaded()
        val e = findRecord(key)
        return e?.event?.recitations ?: emptyList()
    }

    fun getEventMigrationStatus(key: String): String {
        ensureLoaded()
        val e = findRecord(key)
        return e?.event?.migrationStatus ?: ""
    }

    /** Gets the localized event name. */
    fun getEventName(key: String, lang: String): String {
        ensureLoaded()
        val event = findRecord(key)
        if (event == null) {
            return key
        }

        val trans = event.translations[lang] ?: event.translations["en"]
        return trans?.name ?: key
    }

    /** Gets the localized event description. */
    fun getEventDesc(key: String, lang: String): String {
        ensureLoaded()
        val event = findRecord(key)
        if (event == null) {
            return ""
        }

        val trans = event.translations[lang] ?: event.translations["en"]
        return trans?.desc ?: ""
    }

    private fun ensureLoaded() {
        if (loadState == LoadState.NOT_LOADED) {
            init()
        }
    }

    private fun findRecord(key: String): EventRecord? =
        records.firstOrNull { it.event.key == key }

    private fun matchesPerspective(sect: String, perspective: String): Boolean {
        if (perspective == "universal") {
            return sect == "universal"
        }
        if (perspective == "sunni") {
            return sect == "universal" || sect == "sunni"
        }
        if (perspective == "shia") {
            return sect == "universal" || sect == "shia"
        }
        return true // 'all'
    }

    // ============================================================
    // JSON PARSING
    // ============================================================

    private fun parseEvents(json: JSONArray): List<EventRecord> {
        val out = ArrayList<EventRecord>(json.length())
        for (i in 0 until json.length()) {
            val item = json.getJSONObject(i)

            val key = item.getString("key")
            val month = item.getInt("month")
            val day = item.getInt("day")
            val recurrence = EventRecurrence.fromValue(item.optString("recurrence"))
                ?: EventRecurrence.FIXED
            val sect = EventSect.fromValue(item.optString("sect"))
                ?: EventSect.UNIVERSAL

            val translations = parseTranslations(item.optJSONObject("translations"))
            val name = translations["en"]?.name?.takeIf { it.isNotEmpty() } ?: key

            val event = IslamicEvent(
                key = key,
                name = name,
                month = month,
                day = day,
                recurrence = recurrence,
                sect = sect,
                sources = parseSources(item.optJSONArray("sources")),
                duas = parseStringList(item.optJSONArray("duas")),
                recitations = parseStringList(item.optJSONArray("recitations")),
                migrationStatus = item.optString("migration_status", "")
            )
            out.add(EventRecord(event, translations))
        }
        return out
    }

    private fun parseTranslations(json: JSONObject?): Map<String, EventTranslation> {
        if (json == null) {
            return emptyMap()
        }
        val out = LinkedHashMap<String, EventTranslation>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val lang = keys.next()
            val translation = json.optJSONObject(lang) ?: continue
            out[lang] = EventTranslation(
                name = translation.optString("name", ""),
                desc = translation.optString("desc", "")
            )
        }
        return out
    }

    private fun parseSources(json: JSONArray?): List<IslamicEventSource> {
        if (json == null) {
            return emptyList()
        }
        val out = ArrayList<IslamicEventSource>(json.length())
        for (i in 0 until json.length()) {
            val item = json.optJSONObject(i) ?: continue
            out.add(
                IslamicEventSource(
                    type = item.optString("type", ""),
                    id = if (item.has("id")) item.optString("id") else null,
                    surah = if (item.has("surah")) item.optInt("surah") else null,
                    ayah = if (item.has("ayah")) item.optInt("ayah") else null,
                    display = if (item.has("display")) item.optString("display") else null,
                    role = item.optString("role", "")
                )
            )
        }
        return out
    }

    private fun parseStringList(json: JSONArray?): List<String> {
        if (json == null) {
            return emptyList()
        }
        val out = ArrayList<String>(json.length())
        for (i in 0 until json.length()) {
            out.add(json.optString(i, ""))
        }
        return out
    }
}
