package com.siratcompanion.android.duas

/**
 * Models for the offline Dua library.
 *
 * Ported 1:1 from `duas/DuaModels.ets`.
 *
 * The bundle splits each dua into a language-neutral base row
 * (`duas/duas_base.json`: `id, category, arabic, reference` [+ optional
 * `transliteration`]) and per-language overlay documents
 * (`duas/duas_<lang>.json`: `{ "<id>": { name, translation, reference,
 * reference_display?, sources?, migration_status?, category? } }`).
 * [CompleteDua] is the merged result.
 *
 * ## Localization
 *
 * No localization helper is imported. `DuaService.loadDuas` takes the
 * translation language and the UI language as separate parameters — the name and
 * reference come from the UI language, the translation body from the
 * translation language, with English as the guaranteed fallback for both, which
 * is the original's three-level fallback.
 */

/** A row of `duas/duas_base.json`. */
data class BaseDua(
    val id: String,
    val category: String,
    val arabic: String,
    val reference: String,
    /** Optional phonetic transliteration shown in the simple display card. */
    val transliteration: String? = null
)

/**
 * One entry of `duas/duas_<lang>.json`.
 *
 * The overlay also carries a `category` member, which the original ignores
 * (the base file is authoritative); it is not modelled here.
 */
data class TranslatedDua(
    val name: String,
    val translation: String,
    val reference: String,
    val sources: List<DuaSource> = emptyList(),
    /** JSON key is `reference_display` (snake_case, unlike the other members). */
    val reference_display: String? = null,
    /** JSON key is `migration_status`. */
    val migration_status: String? = null
)

/**
 * A citation attached to a translated dua.
 *
 * [type] is one of `hadith`, `quran`, `external`; [role] is `primary` or
 * `supporting`. Both are kept as strings so the values round-trip unchanged.
 */
data class DuaSource(
    val type: String,
    val role: String,
    val id: String? = null,
    val surah: Int? = null,
    val ayah: Int? = null,
    val display: String? = null
)

/** A dua with its localized strings and the user's favourites/bindings applied. */
data class CompleteDua(
    val id: String,
    val category: String,
    val arabic: String,
    val reference: String,
    val transliteration: String? = null,

    val translatedName: String,
    val translatedText: String,
    val translatedReference: String,
    val isFavorite: Boolean,
    val boundPrayerIds: List<String>,
    val sources: List<DuaSource> = emptyList(),
    /** JSON key is `reference_display`. */
    val reference_display: String? = null,
    /** JSON key is `migration_status`. */
    val migration_status: String? = null
)

/**
 * Structural stand-ins for types the HarmonyOS build declares outside this
 * slice (`ramadan/RamadanHelper.ets`, `hijricalendar/DateModels.ets`,
 * `pages/HomePage.ets`).
 *
 * `DuaService.getDailyDuas` reads exactly `isRamadanNow` / `currentDayNumber`,
 * the event `key`, and `ce.ev.title`. These data classes expose only those
 * members so this package stays free of page/UI dependencies; callers copy the
 * three values across at the call site.
 */
data class RamadanInfo(
    val isRamadanNow: Boolean,
    val currentDayNumber: Int
)

/** `UpcomingImportantDate.key` — the Islamic event identifier. */
data class UpcomingImportantDate(
    val key: String
)

/** `UpcomingCustomEvent.ev.title`, flattened. */
data class UpcomingCustomEvent(
    val title: String
)
