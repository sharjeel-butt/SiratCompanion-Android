package com.siratcompanion.android.hadith

/**
 * Models for the offline Hadith platform.
 *
 * Ported 1:1 from `hadith/HadithModels.ets`. JSON keys are kept verbatim
 * (`importance_score`, `life_contexts`, `hadith_number`, …) because they are the
 * names used by the bundled documents (`featured.json`, the per-id
 * `contexts/<id>.json` and `topics/<id>.json` files, `lookup/catalog.json`) and
 * by the `core.db` / `hadith.db` columns.
 *
 * ## Localization
 *
 * No localization helper is imported here. Section labels are resolved through
 * `HadithDbHelper.translateSection` / `HadithSearchService.translate`, which
 * work purely off the bundled metadata JSON; callers that need a rendered label
 * supply their own `localize` lambda at the call site.
 */

/**
 * A hadith reference as stored in `featured.json` and the context/topic
 * documents. `section` is frequently `null` in the bundle.
 */
data class HadithRef(
    val id: String,
    val importance_score: Int,
    val section: String? = null,
    val life_contexts: List<String> = emptyList(),
    val topics: List<String> = emptyList()
)

/** `routing/query_router.json`: occasion id -> keyword list, per axis. */
data class QueryRouter(
    val contexts: Map<String, List<String>>,
    val topics: Map<String, List<String>>
)

/** One entry of `lookup/catalog.json` (`{id, name}`). */
data class CatalogItem(
    val id: String,
    val name: String
)

/**
 * `lookup/catalog.json`.
 *
 * Despite the name, `contexts`/`topics` are plain id arrays in the shipped
 * bundle; [CatalogItem] exists for the older object shape.
 */
data class Catalog(
    val contexts: List<String>,
    val topics: List<String>,
    val collections: List<String>? = null
)

/** Result of [HadithSearchService.routeQuery]. */
data class RouteResult(
    val contexts: List<String>,
    val topics: List<String>
)

/**
 * One row of a per-language `hadith.db`.
 *
 * Verified schema of every bundled `database/<lang>/hadith.db`
 * (`ar, bn, en, id, tr, ur`):
 *
 * ```
 * hadiths(hadith_id TEXT PRIMARY KEY, collection TEXT, hadith_number TEXT, text TEXT)
 * ```
 *
 * (`ar` has 36104 rows, `en` 36097, `bn` 35837, `tr` 25176, `id` 29335, and `ur`
 * 33498.) `HadithDbHelper.discoverSchema()` still probes for the historical
 * `id` / `arabic_text` / `raw_text` spellings, so those remain supported.
 */
data class HadithDbRecord(
    val hadith_id: String,
    val collection: String,
    val hadith_number: String,
    val text: String
)

/**
 * A hadith joined across the canonical `core.db` and one per-language
 * `hadith.db` — the reader's unit of content.
 */
data class BilingualHadith(
    val id: String,
    /** Localized collection label (or a capitalised collection code). */
    val collection: String,
    /** Always `''` from the helper: section lives in the metadata cache. */
    val section: String,
    /** Always `''` from the helper. */
    val section_localized: String,
    val hadith_number: String,
    val arabic_text: String,
    val translated_text: String,
    val translated_language: String,
    val life_contexts: List<String>? = null,
    val topics: List<String>? = null
)

/** Section / context / topic tags of one hadith, from the per-id documents. */
data class HadithMetadata(
    val section: String,
    val life_contexts: List<String>,
    val topics: List<String>
)

/**
 * One narrator link of a sanad, from
 * `hadith_narrators JOIN narrators` in `core.db`.
 */
data class SanadStep(
    /** `hadith_narrators.position`. */
    val position: Int,
    /** `narrators.narrator_id`. */
    val narrator_id: String,
    /** `narrators.name_ar`. */
    val name_ar: String,
    /** `narrators.name_en`, nullable in the bundle. */
    val name_en: String?,
    /** `narrators.generation`. */
    val generation: String?,
    /** `narrators.reliability`. */
    val reliability: String?,
    /** `narrators.death_hijri`; `null` when absent or `<= 0`. */
    val death_hijri: Int?,
    /** `narrators.auto_derived` (0/1). */
    val auto_derived: Int
)

/**
 * A chain of narration.
 *
 * `confidence == "none"` means `core.db` has no sanad for this hadith; the
 * helper then returns `arabic = null`, `normalized = null`, `steps = []` so the
 * UI can hide the whole sanad block.
 */
data class Sanad(
    val arabic: String?,
    val normalized: String?,
    val confidence: String,
    val steps: List<SanadStep>
)

/**
 * One row of `core.db#hadith_gradings`, ordered sahih -> hasan -> daif ->
 * mawdu -> everything else.
 */
data class HadithGrading(
    val grade: String,
    val grader: String,
    val source: String,
    val gradeType: String,
    val note: String?
)
