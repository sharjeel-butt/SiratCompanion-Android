package com.siratcompanion.android.backup

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.duas.DuaService
import com.siratcompanion.android.hijricalendar.CustomEventNotifier
import com.siratcompanion.android.hijricalendar.HijriObservationRefresh
import org.json.JSONArray
import com.siratcompanion.android.prayer.PrayerManager
import com.siratcompanion.android.tasbih.TasbihStorage
import org.json.JSONObject
import java.time.Instant

/** HarmonyOS format-v1 compatible backup service.
 *
 * New Android backups use the live HarmonyOS schema (settings/tasbih/notifications).
 * Restore also accepts the older Android-only typed `stores` schema so existing
 * Android backups are not stranded.
 */
object UserBackupService {
    private const val APP = "SiratCompanion"
    private const val FORMAT = 1
    private const val SETTINGS_STORE = "sirat_settings"
    private const val TASBIH_STORE = "tasbih_prefs"
    private const val NOTIFICATIONS_STORE = "notification_preferences"

    private enum class Kind { STRING, NUMBER, BOOLEAN }
    private sealed interface BackupValue {
        data class Str(val value: String) : BackupValue
        data class Num(val value: Double) : BackupValue
        data class Bool(val value: Boolean) : BackupValue
    }
    private data class Spec(val key: String, val kind: Kind, val default: BackupValue)

    private val settingsSpecs: List<Spec> = listOf(
        Spec("calc_method", Kind.STRING, BackupValue.Str("Karachi")),
        Spec("asr_rule", Kind.NUMBER, BackupValue.Num(1.0)),
        Spec("calc_source", Kind.STRING, BackupValue.Str("Local")),
        Spec("location_mode", Kind.STRING, BackupValue.Str("GPS")),
        Spec("manual_lat", Kind.NUMBER, BackupValue.Num(0.0)),
        Spec("translation_font_family", Kind.STRING, BackupValue.Str("auto")),
        Spec("arabic_font_family", Kind.STRING, BackupValue.Str("auto")),
        Spec("manual_lng", Kind.NUMBER, BackupValue.Num(0.0)),
        Spec("manual_refresh", Kind.NUMBER, BackupValue.Num(0.0)),
        Spec("manual_city", Kind.STRING, BackupValue.Str("")),
        Spec("high_lat_rule", Kind.STRING, BackupValue.Str("None")),
        Spec("calc_rounding_method", Kind.STRING, BackupValue.Str("Nearest")),
        Spec("calc_midnight_method", Kind.STRING, BackupValue.Str("Standard")),
        Spec("calc_polar_resolution", Kind.STRING, BackupValue.Str("Unresolved")),
        Spec("calc_shafaq", Kind.STRING, BackupValue.Str("General")),
        Spec("calc_custom_fajr", Kind.NUMBER, BackupValue.Num(18.0)),
        Spec("calc_custom_isha", Kind.NUMBER, BackupValue.Num(18.0)),
        Spec("calc_custom_isha_interval", Kind.NUMBER, BackupValue.Num(0.0)),
        Spec("offset_fajr", Kind.NUMBER, BackupValue.Num(0.0)),
        Spec("offset_dhuhr", Kind.NUMBER, BackupValue.Num(0.0)),
        Spec("offset_asr", Kind.NUMBER, BackupValue.Num(0.0)),
        Spec("offset_maghrib", Kind.NUMBER, BackupValue.Num(0.0)),
        Spec("offset_isha", Kind.NUMBER, BackupValue.Num(0.0)),
        Spec("gps_lat", Kind.NUMBER, BackupValue.Num(0.0)),
        Spec("gps_lng", Kind.NUMBER, BackupValue.Num(0.0)),
        Spec("gps_city", Kind.STRING, BackupValue.Str("")),
        Spec("gps_refresh", Kind.NUMBER, BackupValue.Num(0.0)),
        Spec("theme_mode", Kind.STRING, BackupValue.Str("System")),
        Spec("theme_mode_override", Kind.STRING, BackupValue.Str("System")),
        Spec("app_theme_preset", Kind.STRING, BackupValue.Str("Sirat")),
        Spec("app_language", Kind.STRING, BackupValue.Str("en")),
        Spec("app_language_override", Kind.STRING, BackupValue.Str("system")),
        Spec("quran_translation_lang", Kind.STRING, BackupValue.Str("default")),
        Spec("hadith_translation_lang", Kind.STRING, BackupValue.Str("default")),
        Spec("dua_translation_lang", Kind.STRING, BackupValue.Str("default")),
        Spec("time_format", Kind.STRING, BackupValue.Str("System")),
        Spec("wizard_completed", Kind.BOOLEAN, BackupValue.Bool(false)),
        Spec("hijri_offset", Kind.NUMBER, BackupValue.Num(0.0)),
        Spec("hijri_calendar_type", Kind.STRING, BackupValue.Str("UmmAlQura")),
        Spec("event_perspective", Kind.STRING, BackupValue.Str("universal")),
        Spec("auto_show_ramadan_view", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_islamic_events", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_extra_timings", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_extra_timings_list", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_extra_timings_sunpath", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_imsak", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_first_third", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_midnight", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_last_third", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_imsak_list", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_first_third_list", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_midnight_list", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_last_third_list", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_imsak_sunpath", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_first_third_sunpath", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_midnight_sunpath", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("show_last_third_sunpath", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("notif_master_enabled", Kind.BOOLEAN, BackupValue.Bool(false)),
        Spec("notif_before_minutes", Kind.NUMBER, BackupValue.Num(10.0)),
        Spec("notif_fajr", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("notif_dhuhr", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("notif_asr", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("notif_maghrib", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("notif_isha", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("vibration_enabled", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("sound_enabled", Kind.BOOLEAN, BackupValue.Bool(true)),
        Spec("tasbih_sound", Kind.STRING, BackupValue.Str("soft_click")),
        Spec("tasbih_render_style", Kind.STRING, BackupValue.Str("premium")),
        Spec("tasbih_theme_preset", Kind.STRING, BackupValue.Str("amber")),
        Spec("prayer_state_map", Kind.STRING, BackupValue.Str("{}")),
        Spec("ramadan_log", Kind.STRING, BackupValue.Str("{\"years\":[]}")),
        Spec("dua_favorites", Kind.STRING, BackupValue.Str("[]")),
        Spec("dua_bindings", Kind.STRING, BackupValue.Str("{}")),
        Spec("custom_events", Kind.STRING, BackupValue.Str("[]")),
        Spec("hijri_observed_month_starts", Kind.STRING, BackupValue.Str("[]")),
        Spec("active_quran_script", Kind.STRING, BackupValue.Str("indopak")),
        Spec("dismissed_prayers", Kind.STRING, BackupValue.Str("[]")),
        Spec("custom_mosques_data", Kind.STRING, BackupValue.Str("[]"))
    )
    private val tasbihSpecs: List<Spec> = listOf(
        Spec("tasbihs_data", Kind.STRING, BackupValue.Str("[]")),
        Spec("tasbih_active_id", Kind.STRING, BackupValue.Str("")),
        Spec("tasbih_active_dhikr", Kind.NUMBER, BackupValue.Num(0.0))
    )
    private val notificationSpecs: List<Spec> = listOf(
        Spec("dismissed_achievements", Kind.STRING, BackupValue.Str("[]"))
    )
    private val longKeys = setOf("manual_refresh", "gps_refresh")

    fun write(context: Context, uri: Uri): Result<Unit> = runCatching {
        PreferencesHelper.init(context)
        val created = Instant.now()
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
        val settings = collect(context, SETTINGS_STORE, settingsSpecs)
        val tasbih = collect(context, SETTINGS_STORE, tasbihSpecs)
        val notifications = collect(context, NOTIFICATIONS_STORE, notificationSpecs)
        validateObservationJson(settings.optString("hijri_observed_month_starts", settings.optString("observed_hijri_month_starts", "[]")))
        val root = JSONObject()
            .put("app", APP)
            .put("formatVersion", FORMAT)
            .put("backupVersion", version)
            .put("createdAt", created.toString())
            .put("createdAtEpochMs", created.toEpochMilli())
            .put("language", settings.optString("app_language", "en"))
            .put("settings", settings)
            .put("tasbih", tasbih)
            .put("notifications", notifications)
        context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter(Charsets.UTF_8).use {
            it.write(root.toString(2))
        }
    }

    fun restore(context: Context, uri: Uri): Result<Unit> = runCatching {
        PreferencesHelper.init(context)
        val text = context.contentResolver.openInputStream(uri)!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = JSONObject(text)
        require(root.optString("app") == APP) { "Not a Sirat Companion backup" }
        val format = root.optInt("formatVersion", 0)
        require(format in 1..FORMAT) { "Unsupported backup format" }
        if (root.has("settings") && root.has("tasbih")) {
            applyHarmonyStore(context, SETTINGS_STORE, root.getJSONObject("settings"), settingsSpecs, clearFirst = true)
            // Android's TasbihStorage uses the common PreferencesHelper store. The
            // backup section stays separate only to match the released Harmony schema.
            applyHarmonyStore(context, SETTINGS_STORE, root.getJSONObject("tasbih"), tasbihSpecs, clearFirst = false)
            applyHarmonyStore(context, NOTIFICATIONS_STORE, root.optJSONObject("notifications") ?: JSONObject(), notificationSpecs, clearFirst = true)
        } else {
            restoreLegacyAndroid(context, root)
        }
        validateObservationJson(context.getSharedPreferences(SETTINGS_STORE, Context.MODE_PRIVATE).getString("hijri_observed_month_starts", "[]").orEmpty())
        reloadAllAfterRestore(context)
    }

    private fun collect(context: Context, store: String, specs: List<Spec>): JSONObject {
        val all = context.getSharedPreferences(store, Context.MODE_PRIVATE).all
        val out = JSONObject()
        for (spec: Spec in specs) {
            if (!all.containsKey(spec.key)) continue
            val raw: Any? = all[spec.key]
            when (spec.kind) {
                Kind.STRING -> out.put(spec.key, raw?.toString().orEmpty())
                Kind.BOOLEAN -> out.put(spec.key, raw as? Boolean ?: false)
                Kind.NUMBER -> out.put(spec.key, (raw as? Number)?.toDouble() ?: 0.0)
            }
        }
        return out
    }

    private fun applyHarmonyStore(
        context: Context,
        store: String,
        data: JSONObject,
        specs: List<Spec>,
        clearFirst: Boolean
    ) {
        val editor = context.getSharedPreferences(store, Context.MODE_PRIVATE).edit()
        if (clearFirst) editor.clear()
        for (spec: Spec in specs) {
            val value: BackupValue = if (data.has(spec.key) && !data.isNull(spec.key)) {
                when (spec.kind) {
                    Kind.STRING -> BackupValue.Str(data.optString(spec.key, (spec.default as BackupValue.Str).value))
                    Kind.BOOLEAN -> BackupValue.Bool(data.optBoolean(spec.key, (spec.default as BackupValue.Bool).value))
                    Kind.NUMBER -> BackupValue.Num(data.optDouble(spec.key, (spec.default as BackupValue.Num).value))
                }
            } else spec.default
            put(editor, spec.key, value)
        }
        check(editor.commit()) { "Could not restore $store" }
    }

    private fun put(editor: SharedPreferences.Editor, key: String, value: BackupValue) {
        when (value) {
            is BackupValue.Str -> editor.putString(key, value.value)
            is BackupValue.Bool -> editor.putBoolean(key, value.value)
            is BackupValue.Num -> if (key in longKeys) editor.putLong(key, value.value.toLong()) else editor.putFloat(key, value.value.toFloat())
        }
    }

    private fun restoreLegacyAndroid(context: Context, root: JSONObject) {
        val stores = root.optJSONObject("stores") ?: error("Missing settings and stores")
        val settingsEditor = context.getSharedPreferences(SETTINGS_STORE, Context.MODE_PRIVATE).edit().clear()
        restoreLegacyObject(settingsEditor, stores.optJSONObject(SETTINGS_STORE) ?: JSONObject())
        // Old Android backups may have Tasbih data in a separate logical store.
        // Merge it into the common Android preference store used by TasbihStorage.
        restoreLegacyObject(settingsEditor, stores.optJSONObject(TASBIH_STORE) ?: JSONObject())
        check(settingsEditor.commit()) { "Could not restore $SETTINGS_STORE" }

        val notificationEditor = context.getSharedPreferences(NOTIFICATIONS_STORE, Context.MODE_PRIVATE).edit().clear()
        restoreLegacyObject(notificationEditor, stores.optJSONObject(NOTIFICATIONS_STORE) ?: JSONObject())
        check(notificationEditor.commit()) { "Could not restore $NOTIFICATIONS_STORE" }
    }

    private fun restoreLegacyObject(editor: SharedPreferences.Editor, values: JSONObject) {
        val keys: Iterator<String> = values.keys()
        while (keys.hasNext()) {
            val key: String = keys.next()
            decodeLegacy(editor, key, values.getJSONObject(key))
        }
    }

    private fun reloadAllAfterRestore(context: Context) {
        PreferencesHelper.reloadFromDisk()
        AppState.reload()
        PrayerManager.primeStateMap()
        DuaService.invalidateCache()

        TasbihStorage.cachedTasbihs = null
        TasbihStorage.cachedActiveTasbihId = ""
        TasbihStorage.cachedActiveDhikrIndex = 0

        AppState.bump(StorageKeys.CALC_SETTINGS_VERSION)
        AppState.bump(StorageKeys.LOCATION_VERSION)
        AppState.bump(StorageKeys.HIJRI_CALENDAR_VERSION)
        AppState.bump(StorageKeys.EVENT_SETTINGS_VERSION)
        AppState.bump(StorageKeys.PRAYER_STATE_VERSION)
        AppState.bump(StorageKeys.TASBIH_STATE_VERSION)
        AppState.bump(StorageKeys.RAMADAN_STATE_VERSION)
        AppState.bump(StorageKeys.CUSTOM_EVENTS_VERSION)
        AppState.bump(StorageKeys.DUA_BINDINGS_VERSION)
        AppState.tickTabRefresh()
        PreferencesHelper.flushNow()
        HijriObservationRefresh.refresh(context)
    }

    private fun validateObservationJson(raw: String) {
        val a = JSONArray(raw)
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            require(o.optInt("hijriYear") > 0 && o.optInt("hijriMonth") in 1..12) { "Invalid observed Hijri month" }
            java.time.LocalDate.parse(o.getString("gregorianStart"))
            if (o.has("status")) require(o.optString("status") in setOf("confirmed", "manual")) { "Invalid observation status" }
        }
    }

    private fun decodeLegacy(editor: SharedPreferences.Editor, key: String, item: JSONObject) {
        when (item.getString("type")) {
            "string" -> editor.putString(key, item.getString("value"))
            "boolean" -> editor.putBoolean(key, item.getBoolean("value"))
            "int" -> editor.putInt(key, item.getInt("value"))
            "long" -> editor.putLong(key, item.getString("value").toLong())
            "float" -> editor.putFloat(key, item.getDouble("value").toFloat())
            "strings" -> {
                val array = item.getJSONArray("value")
                val restored: MutableSet<String> = mutableSetOf()
                for (i: Int in 0 until array.length()) restored.add(array.getString(i))
                editor.putStringSet(key, restored)
            }
            else -> error("Unknown backup value type")
        }
    }
}


