package com.siratcompanion.android.mosques

/**
 * Models for the offline mosque finder.
 *
 * Ported 1:1 from `mosques/MosqueModels.ets`.
 *
 * The per-country database is *not* bundled: it is downloaded on demand from
 * `mosques-data/` on jsDelivr and cached as `filesDir/rdb/mosques/<CC>.db`
 * (see [MosqueService.downloadPack]). `manifest.json` on the same CDN describes
 * what is available.
 *
 * Field names here are the ones used by the downloaded SQLite schema
 * (`osm_id`, `name_ar`, …) and by the persisted custom-mosque JSON, so they must
 * not be renamed.
 */

/** One country entry of the CDN's `manifest.json`. */
data class ManifestCountryItem(
    val country: String,
    /** ISO-3166 alpha-2, uppercased to match the database file name. */
    val country_code: String,
    /** File name on the CDN (`<CC>.db`). */
    val db: String,
    val records: Long,
    val size_bytes: Long,
    val size_mb: Double,
    val dataset_version: String,
    val schema_version: String,
    val generated_at: String,
    val checksum: String
)

/**
 * The CDN's `manifest.json`.
 *
 * `countries` is keyed by uppercase country code — the mosque finder looks up
 * `countries[currentCountry]` directly.
 */
data class ManifestData(
    val version: Int,
    val schema_version: Int,
    val generated_at: String,
    val total_records: Long,
    val country_count: Int,
    val countries: Map<String, ManifestCountryItem>
)

/**
 * One mosque, whether it came from the downloaded OSM database or was added by
 * the user.
 *
 * For user-added mosques [id] is a timestamp and [osmId] is
 * `custom_<timestamp>`; [isCustom] distinguishes the two sources.
 */
data class MosqueModel(
    val id: Long,
    val osmId: String,
    val name: String,
    val nameAr: String,
    val nameUr: String,
    val nameTr: String,
    val nameId: String,
    val nameBn: String,
    val nameZh: String,
    val lat: Double,
    val lng: Double,
    val cityName: String,
    val address: String,
    val phone: String,
    val website: String,
    /** Great-circle distance from the resolved user location, in kilometres. */
    var distanceKm: Double,
    val isCustom: Boolean
)
