package com.siratcompanion.android.mosques

import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.data.prefs.PreferencesHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistence for user-added mosques.
 *
 * Ported 1:1 from `mosques/MosqueStorage.ets`.
 *
 * The HarmonyOS build kept the whole list as one JSON string in preferences
 * (`custom_mosques_data`), not in a database, and [save] deliberately drops any
 * OSM-sourced row before writing so a downloaded pack can never bloat the
 * preference store. The JSON keys are the [MosqueModel] field names and must
 * stay byte-compatible with the HarmonyOS build (they survive backup/restore).
 */
object MosqueStorage {

    private const val TAG = "MosqueStorage"

    private const val KEY_CUSTOM_MOSQUES = "custom_mosques_data"

    /** All user-added mosques; `[]` on any read/parse failure. */
    suspend fun load(): List<MosqueModel> = withContext(Dispatchers.IO) {
        try {
            val json = PreferencesHelper.getString(KEY_CUSTOM_MOSQUES, "[]")
            val array = runCatching { JSONArray(json) }.getOrNull() ?: return@withContext emptyList()
            val out = ArrayList<MosqueModel>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                out.add(parseMosque(obj))
            }
            out
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "load failed: ${t.message}")
            emptyList()
        }
    }

    /** Persist only the custom rows of [mosques]. */
    suspend fun save(mosques: List<MosqueModel>): Unit = withContext(Dispatchers.IO) {
        val customOnly = mosques.filter { it.isCustom }
        val array = JSONArray()
        customOnly.forEach { array.put(toJson(it)) }
        PreferencesHelper.setString(KEY_CUSTOM_MOSQUES, array.toString())
    }

    /** Insert [mosque] or replace the entry with the same [MosqueModel.id]. */
    suspend fun addOrUpdate(mosque: MosqueModel) {
        val existing = load().toMutableList()
        val index = existing.indexOfFirst { it.id == mosque.id }
        if (index >= 0) {
            existing[index] = mosque
        } else {
            existing.add(mosque)
        }
        save(existing)
    }

    /** Remove the mosque with [id]. */
    suspend fun delete(id: Long) {
        val filtered = load().filter { it.id != id }
        save(filtered)
    }

    // ============================================================
    // JSON mapping — keys are the HarmonyOS field names.
    // ============================================================

    private fun toJson(mosque: MosqueModel): JSONObject = JSONObject().apply {
        put("id", mosque.id)
        put("osmId", mosque.osmId)
        put("name", mosque.name)
        put("nameAr", mosque.nameAr)
        put("nameUr", mosque.nameUr)
        put("nameTr", mosque.nameTr)
        put("nameId", mosque.nameId)
        put("nameBn", mosque.nameBn)
        put("nameZh", mosque.nameZh)
        put("lat", mosque.lat)
        put("lng", mosque.lng)
        put("cityName", mosque.cityName)
        put("address", mosque.address)
        put("phone", mosque.phone)
        put("website", mosque.website)
        put("distanceKm", mosque.distanceKm)
        put("isCustom", mosque.isCustom)
    }

    private fun parseMosque(obj: JSONObject): MosqueModel = MosqueModel(
        id = obj.optLong("id", 0L),
        osmId = optString(obj, "osmId") ?: "",
        name = optString(obj, "name") ?: "",
        nameAr = optString(obj, "nameAr") ?: "",
        nameUr = optString(obj, "nameUr") ?: "",
        nameTr = optString(obj, "nameTr") ?: "",
        nameId = optString(obj, "nameId") ?: "",
        nameBn = optString(obj, "nameBn") ?: "",
        nameZh = optString(obj, "nameZh") ?: "",
        lat = obj.optDouble("lat", 0.0),
        lng = obj.optDouble("lng", 0.0),
        cityName = optString(obj, "cityName") ?: "",
        address = optString(obj, "address") ?: "",
        phone = optString(obj, "phone") ?: "",
        website = optString(obj, "website") ?: "",
        distanceKm = obj.optDouble("distanceKm", 0.0),
        isCustom = obj.optBoolean("isCustom", true)
    )

    /** `optString` that maps an explicit JSON `null` to `null` instead of `"null"`. */
    private fun optString(obj: JSONObject, key: String): String? =
        if (!obj.has(key) || obj.isNull(key)) null else obj.optString(key)
}
