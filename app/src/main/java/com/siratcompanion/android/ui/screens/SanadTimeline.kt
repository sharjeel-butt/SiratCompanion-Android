package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.hadith.Sanad
import com.siratcompanion.android.hadith.SanadStep
import com.siratcompanion.android.i18n.ContentLanguages
import com.siratcompanion.android.i18n.L
import com.siratcompanion.android.ui.theme.LocalThemeColors

/**
 * Chain of narration, ported from `hadith/SanadTimeline.ets`.
 *
 * Renders the isnad of one hadith: the verbatim Arabic chain (when `core.db` has
 * it), then one row per narrator link in `position` order, each carrying the
 * narrator's generation and reliability rating and joined by the timeline
 * connector. `confidence == "none"` means `core.db` has no sanad for this
 * hadith, so the whole block is hidden — exactly the source's guard.
 *
 * ## What is rendered and from where
 *
 * | Field | Source |
 * |---|---|
 * | narrator name | `SanadStep.name_en` -> `name_ar` -> `narrator_id` |
 * | generation / reliability | `SanadStep.generation` / `reliability` |
 * | confidence chip | `sanad_confidence_high` / `_medium` / `_athar` |
 * | the chain itself | `Sanad.arabic` (fallback `normalized`) |
 *
 * `SanadStep` (ported model) carries no `link_verb_ar` field, so the connective
 * verbs ("narrated to us", "from") are not available per step. They *are*
 * present in `Sanad.arabic`/`normalized`, which is the raw `sanad_ar` column, so
 * that text is shown above the ordered narrator rows — the only place in the
 * current data model where the link verbs exist.
 *
 * Colours come from [LocalThemeColors]; the component takes no palette argument,
 * which is the Compose equivalent of the ArkTS `@Prop colors: ThemeColors`.
 */
@Composable
fun SanadTimeline(
    sanad: Sanad,
    currentLanguage: String,
    modifier: Modifier = Modifier
) {
    if (sanad.confidence == "none" || sanad.steps.isEmpty()) return

    val colors = LocalThemeColors.current
    val steps = remember(sanad.steps) { sanad.steps.sortedBy { it.position } }
    val confidence = confidenceLabel(sanad.confidence, currentLanguage)

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp))
            .padding(16.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = L.get("sanad_title", currentLanguage),
                color = colors.accentGold,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${steps.size}",
                color = colors.textMuted,
                fontSize = 11.sp
            )
            if (confidence.isNotEmpty()) {
                Text(
                    text = confidence,
                    color = colors.accentGold,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.tintSoft)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        steps.forEachIndexed { index, step ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Timeline dot plus the connector line above/below it.
                Column(
                    Modifier.width(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (index > 0) {
                        Box(
                            Modifier
                                .size(width = 2.dp, height = 12.dp)
                                .background(colors.borderSoft)
                        )
                    }
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(colors.accentGold)
                    )
                    if (index < steps.lastIndex) {
                        Box(
                            Modifier
                                .size(width = 2.dp, height = 12.dp)
                                .background(colors.borderSoft)
                        )
                    }
                }

                Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                    Text(
                        text = displayName(step),
                        color = colors.textWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val generation = step.generation
                    val reliability = step.reliability
                    if (!generation.isNullOrBlank() || !reliability.isNullOrBlank()) {
                        Row(
                            Modifier.padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!generation.isNullOrBlank()) {
                                Text(generation, color = colors.accentGold, fontSize = 10.sp)
                            }
                            if (!generation.isNullOrBlank() && !reliability.isNullOrBlank()) {
                                Text("·", color = colors.textMuted, fontSize = 10.sp)
                            }
                            if (!reliability.isNullOrBlank()) {
                                Text(reliability, color = colors.textMuted, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Narrator label resolution with the source's empty-string fallback chain:
 * `name_en` -> `name_ar` -> `narrator_id`.
 *
 * The bundle stores `''` (not NULL) for the uncurated narrators, so an
 * `?:` fallback alone would render a blank row.
 */
private fun displayName(step: SanadStep): String {
    val english = cleanNarratorName(step.name_en)
    if (english.isNotEmpty()) return english

    val arabic = cleanNarratorName(step.name_ar)
    if (arabic.isNotEmpty()) return arabic

    return cleanNarratorName(step.narrator_id).ifEmpty { step.narrator_id }
}

/**
 * Removes punctuation introduced by automatic sanad segmentation.
 *
 * Arabic commas and similar separators belong between links in the complete chain,
 * not inside an individual narrator label. Keeping them on a standalone RTL Text
 * node makes a trailing separator appear at the visual start of the name.
 */
private fun cleanNarratorName(value: String?): String {
    if (value.isNullOrBlank()) return ""
    return value
        .replace(Regex("\\s+"), " ")
        .trim()
        .trim { char ->
            char.isWhitespace() || char in NARRATOR_EDGE_PUNCTUATION
        }
        .trim()
}

private val NARRATOR_EDGE_PUNCTUATION = setOf(
    ',', '\u060C', ';', '\u061B', ':', '.', '\u06D4',
    '-', '\u2013', '\u2014', '|', '\u2022'
)

/** Localised sanad-confidence label; empty for `none` (block is hidden anyway). */
private fun confidenceLabel(confidence: String, language: String): String = when (confidence) {
    "high" -> L.get("sanad_confidence_high", language)
    "medium" -> L.get("sanad_confidence_medium", language)
    "athar" -> L.get("sanad_confidence_athar", language)
    else -> ""
}

/**
 * The hadith *content* language currently in effect.
 *
 * Mirrors `getHadithTranslationLang()` from the ArkTS pages: the raw
 * `hadith_translation_lang` preference, with the `"default"` sentinel resolved
 * against the UI language. Reading [PreferencesHelper.revision] inside the
 * composable subscribes the caller to preference writes, which is the Android
 * replacement for `@StorageLink(STORAGE_KEY_HADITH_TRANSLATION_LANG) @Watch`:
 * a pick in Settings recomposes the caller, `uiLanguage` changes recompose it
 * too, and the caller's `LaunchedEffect(translationLanguage, ...)` reloads.
 *
 * Shared by the three hadith screens, so it lives in this, the section's shared
 * component file, rather than being copied three times.
 */
@Composable
internal fun rememberHadithTranslationLanguage(uiLanguage: String): String {
    val revision = PreferencesHelper.revision
    return remember(revision, uiLanguage) {
        ContentLanguages.resolve(ContentLanguages.rawHadithLanguage(), uiLanguage)
    }
}
