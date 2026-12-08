package com.siratcompanion.android.quran

/**
 * Models for the offline Qur'an reader.
 *
 * Ported 1:1 from `quran/QuranSurahModels.ets`. Field names, nullability and
 * the distinction between the *raw* recitation rows shipped in
 * `quran/recitations_raw.json` and the *localized / merged* rows the UI consumes
 * are preserved exactly, because both shapes are persisted in the bundle.
 *
 * JSON keys are camelCase here (`surahNumber`, `startVerse`, …) — they are the
 * on-disk names and must not be renamed.
 *
 * ## Localization
 *
 * No localization helper is imported by this package (the HarmonyOS build calls
 * `L.get(key)`). Anything that needs a translated label takes a
 * `localize: (String) -> String` parameter (see [QuranService]); everything else
 * returns the language-neutral key/identifier from the bundle.
 */

/**
 * One ayah of a surah.
 *
 * [translations] is keyed by ISO language code (`en`, `ur`, `tr`, `bn`, `id`,
 * `zh`). Arabic is *not* in the map — it lives in [arabic], matching
 * `quran.db#verses.arabic`.
 */
data class Verse(
    /** `verses.ayah_number`. */
    val ayah: Int,
    /** `verses.arabic`. */
    val arabic: String,
    /** `translations.lang` -> `translations.text`, for the six non-Arabic languages. */
    val translations: MutableMap<String, String> = LinkedHashMap()
)

/**
 * A surah with its metadata, optionally with [verses] populated.
 *
 * `QuranService.loadSurahs()` returns these with an empty [verses] list (fast
 * metadata-only path); `loadSurah()` fills it in.
 */
data class CompleteSurah(
    /** `surahs.number`. */
    val id: Int,
    /** `surahs.name_arabic`. */
    val nameArabic: String,
    /** `surahs.name_transliteration`. */
    val nameTransliteration: String,
    /** `surahs.revelation_place` (`Meccan` / `Medinan`). */
    val revelationPlace: String,
    /** `surahs.ayah_count`. */
    val ayahCount: Int,
    /** Populated only by `QuranService.loadSurah()`. */
    var verses: MutableList<Verse> = mutableListOf(),
    /**
     * Always `false` from the service: favourites are a UI concern and the
     * HarmonyOS reader never persisted them either.
     */
    var isFavorite: Boolean = false
)

/** One evidence row of a recitation task (`evidence[]`). */
data class EvidenceItem(
    val collection: String,
    /** JSON key is `hadithNumber`; string-typed in the bundle (`"5082"`). */
    val hadithNumber: String,
    val grade: String,
    val evidenceType: String,
    val grader: String? = null,
    val note: String? = null
)

/** One `verseSelections[]` entry of a multi-range recitation task. */
data class VerseSelection(
    val surahNumber: Int,
    val startVerse: Int,
    val endVerse: Int
)

/**
 * A row of `quran/recitations_raw.json` (untranslated, language-neutral).
 *
 * [contentType] is one of [CONTENT_TYPE_SURAH] / [CONTENT_TYPE_VERSE_RANGE] —
 * kept as a `String` so the value round-trips into JSON unchanged.
 */
data class RawRecitationTask(
    val id: String,
    /** `"surah"` or `"verse_range"`. */
    val contentType: String,
    val surahNumber: Int,
    val startVerse: Int?,
    val endVerse: Int?,
    val occasion: String,
    val recitationContext: String,
    val repeatCount: Int,
    val authenticity: String,
    val reference: String,
    val evidence: List<EvidenceItem> = emptyList(),
    val groupId: String? = null,
    val rakAh: Int? = null,
    val verseSelections: List<VerseSelection> = emptyList(),
    val notes: String? = null
) {
    companion object {
        /** `contentType` value for a whole-surah recitation. */
        const val CONTENT_TYPE_SURAH = "surah"

        /** `contentType` value for a verse-range recitation. */
        const val CONTENT_TYPE_VERSE_RANGE = "verse_range"
    }
}

/**
 * One entry of `quran/recitations_<lang>.json`.
 *
 * The bundle also carries `evidence`/`authenticity` inside these objects; the
 * HarmonyOS reader ignores them (they are authoritative in
 * `recitations_raw.json`), and so does this port.
 */
data class LocalizedRecitationInfo(
    val name: String,
    val notes: String,
    val reference: String
)

/**
 * A raw recitation task merged with its localized strings and surah names —
 * the shape the reader UI consumes.
 */
data class RecitationTask(
    val id: String,
    /** `"surah"` or `"verse_range"`. */
    val contentType: String,
    val surahNumber: Int,
    val startVerse: Int?,
    val endVerse: Int?,
    val occasion: String,
    val recitationContext: String,
    val repeatCount: Int,
    val authenticity: String,
    val reference: String,
    val evidence: List<EvidenceItem> = emptyList(),
    val groupId: String? = null,
    val rakAh: Int? = null,
    val verseSelections: List<VerseSelection> = emptyList(),

    // ---- Merged localization ----
    val name: String,
    val notes: String,
    val localizedReference: String,

    // ---- Surah info for the UI ----
    val surahNameTransliteration: String,
    val surahNameArabic: String
)

/**
 * Structural stand-in for `UpcomingCustomEvent`, which the HarmonyOS build
 * declares in `pages/HomePage.ets` — a file outside this port's scope.
 *
 * `QuranService.getRecommendedRecitations` reads exactly one member of it,
 * `ce.ev.title`; here that flattens to [title] so this package does not depend
 * on any page/UI type.
 */
data class UpcomingCustomEvent(
    /** `ce.ev.title`. */
    val title: String
)
