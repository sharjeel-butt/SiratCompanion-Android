package com.siratcompanion.android.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.hadith.BilingualHadith
import com.siratcompanion.android.hadith.HadithCoreDbHelper
import com.siratcompanion.android.hadith.HadithDbHelper
import com.siratcompanion.android.hadith.HadithGrading
import com.siratcompanion.android.hadith.HadithSearchService
import com.siratcompanion.android.hadith.Sanad
import com.siratcompanion.android.i18n.L
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.TypographyHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One hadith, ported from `pages/HadithDetailsPage.ets`.
 *
 * ## The two-database read
 *
 * [HadithDbHelper.getBilingualById] produces the reader's unit of content: the
 * canonical Arabic matn from `core.db`'s `ar` overlay, the text in the selected
 * content language from `database/<lang>/hadith.db`, and a collection label
 * localized through the `localize` lambda (`L.get`, so the label is a real
 * resource string). Everything else comes from the canonical database directly:
 * [HadithCoreDbHelper.getSanad] for the chain of narration and
 * [HadithCoreDbHelper.getGrades] for the gradings. Section, life-context and
 * topic tags are metadata, not database columns — they are indexed out of the
 * bundled `contexts/<id>.json` / `topics/<id>.json` documents by
 * [HadithSearchService.getMetadataForId] and then localized with
 * [HadithDbHelper.translateSection].
 *
 * Sanad and gradings are optional: if `core.db` cannot be opened the page still
 * renders the hadith text, and the two blocks are simply absent (the source
 * wraps the same calls in a try/catch for exactly this reason).
 *
 * ## Language switching
 *
 * `currentLanguage` is only used for the section labels and the note that
 * `core.db` has no Arabic for the row; the translated text, the collection label
 * and the row itself are re-read from the newly selected overlay because the
 * reload effect is keyed on the reactive content language.
 */
@Composable
fun HadithDetailsScreen(
    hadithId: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val uiLanguage = strings.languageTag
    val translationLanguage = rememberHadithTranslationLanguage(uiLanguage)

    var detail by remember(hadithId) { mutableStateOf<HadithDetail?>(null) }
    var loading by remember(hadithId) { mutableStateOf(true) }
    var failed by remember(hadithId) { mutableStateOf(false) }
    var reloadToken by remember(hadithId) { mutableIntStateOf(0) }

    LaunchedEffect(hadithId, translationLanguage, uiLanguage, reloadToken) {
        loading = true
        failed = false
        val loaded = withContext(Dispatchers.IO) {
            loadDetail(context, hadithId, translationLanguage, uiLanguage)
        }
        detail = loaded
        failed = loaded == null
        loading = false
    }

    Column(
        modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
    ) {
        val current = detail
        when {
            loading -> HadithLoadingState(strings.t("loading_location"))

            failed || current == null -> HadithErrorState(
                messageKey = "hadith_no_results",
                onRetry = { reloadToken += 1 }
            )

            else -> LazyColumn(
                state = rememberLazyListState(),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "header") {
                    HadithHeaderCard(
                        hadith = current.record,
                        section = current.section,
                        contexts = current.contexts,
                        topics = current.topics,
                        uiLanguage = uiLanguage
                    )
                }
                item(key = "grade") {
                    GradeBadge(grades = current.grades, currentLanguage = uiLanguage)
                }
                val sanad = current.sanad
                if (sanad != null) {
                    item(key = "sanad") {
                        SanadTimeline(sanad = sanad, currentLanguage = uiLanguage)
                    }
                }
                item(key = "arabic") {
                    ArabicCard(hadith = current.record, missingNote = strings.t("hadith_arabic_missing"))
                }
                if (uiLanguage != "ar" && current.record.translated_text.isNotBlank()) {
                    item(key = "translation") {
                        TranslationCard(hadith = current.record, label = strings.t("hadith_translation"))
                    }
                }
                item(key = "tail") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

/** Everything one hadith page needs, gathered off the main thread. */
private data class HadithDetail(
    val record: BilingualHadith,
    val section: String,
    val contexts: List<String>,
    val topics: List<String>,
    val sanad: Sanad?,
    val grades: List<HadithGrading>
)

private const val TAG = "HadithDetailsScreen"

/**
 * Join the two databases for one id, then load the optional core.db blocks.
 *
 * Returns `null` when neither overlay has a row for [hadithId] — the page then
 * shows the "no results" panel with a retry action instead of an empty shell.
 */
private suspend fun loadDetail(
    context: Context,
    hadithId: String,
    translationLanguage: String,
    uiLanguage: String
): HadithDetail? {
    val record = runCatching {
        loadBilingual(context, hadithId, translationLanguage, uiLanguage)
    }.getOrElse {
        AppLogger.warn(TAG, "join failed for $hadithId: ${it.message}")
        null
    } ?: return null

    val metadata = runCatching {
        HadithSearchService.getMetadataForId(context, hadithId)
    }.getOrElse {
        AppLogger.warn(TAG, "metadata lookup failed for $hadithId: ${it.message}")
        null
    }

    var sanad: Sanad? = null
    var grades: List<HadithGrading> = emptyList()
    val coreOpened = runCatching { HadithCoreDbHelper.open(context) }.getOrDefault(false)
    if (coreOpened) {
        sanad = runCatching { HadithCoreDbHelper.getSanad(context, hadithId) }.getOrElse {
            AppLogger.warn(TAG, "sanad read failed for $hadithId: ${it.message}")
            null
        }
        grades = runCatching { HadithCoreDbHelper.getGrades(context, hadithId) }.getOrElse {
            AppLogger.warn(TAG, "grading read failed for $hadithId: ${it.message}")
            emptyList()
        }
    } else {
        AppLogger.warn(TAG, "core.db unavailable; sanad and gradings omitted for $hadithId")
    }

    return HadithDetail(
        record = record,
        section = metadata?.let { HadithDbHelper.translateSection(it.section, uiLanguage) }.orEmpty(),
        contexts = metadata?.life_contexts.orEmpty(),
        topics = metadata?.topics.orEmpty(),
        sanad = sanad,
        grades = grades
    )
}

/** Number badge, section name and the life-context / topic tags. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HadithHeaderCard(
    hadith: BilingualHadith,
    section: String,
    contexts: List<String>,
    topics: List<String>,
    uiLanguage: String
) {
    val colors = LocalThemeColors.current
    val shape = RoundedCornerShape(16.dp)

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, shape)
            .padding(16.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text(
                text = "#${hadith.hadith_number}",
                color = colors.textOnAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.accentGold)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        if (section.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = section,
                color = colors.textWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (contexts.isNotEmpty() || topics.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (entry in contexts) {
                    TagChip(
                        label = contentLabel("context_$entry", uiLanguage),
                        textColor = colors.accentGold,
                        background = colors.tintSubtle,
                        borderColor = colors.borderSoft,
                        bordered = true
                    )
                }
                for (entry in topics) {
                    TagChip(
                        label = contentLabel("topic_$entry", uiLanguage),
                        textColor = colors.textMuted,
                        background = colors.tintSoft,
                        borderColor = colors.borderSoft,
                        bordered = false
                    )
                }
            }
        }
    }
}

@Composable
private fun TagChip(
    label: String,
    textColor: Color,
    background: Color,
    borderColor: Color,
    bordered: Boolean
) {
    val shape = RoundedCornerShape(6.dp)
    val base = Modifier
        .clip(shape)
        .background(background)
    val decorated = if (bordered) base.border(1.dp, borderColor, shape) else base
    Text(
        text = label,
        color = textColor,
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = decorated.padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

/** The canonical Arabic matn, or the localized "no Arabic" note. */
@Composable
private fun ArabicCard(hadith: BilingualHadith, missingNote: String) {
    val colors = LocalThemeColors.current
    val shape = RoundedCornerShape(16.dp)

    if (hadith.arabic_text.isBlank()) {
        Text(
            text = missingNote,
            color = colors.textMuted,
            fontSize = 14.sp,
            fontStyle = FontStyle.Italic,
            modifier = Modifier.fillMaxWidth()
        )
        return
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, shape)
            .padding(20.dp)
    ) {
        Text(
            text = hadith.arabic_text,
            style = LocalTextStyle.current.copy(textDirection = TextDirection.Rtl),
            color = colors.textWhite,
            fontSize = 28.sp,
            lineHeight = 50.sp,
            fontFamily = TypographyHelper.getPreferredArabicFont(),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** The text in the selected content language. */
@Composable
private fun TranslationCard(hadith: BilingualHadith, label: String) {
    val colors = LocalThemeColors.current
    val shape = RoundedCornerShape(16.dp)

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, shape)
            .padding(20.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_globe),
                contentDescription = null,
                tint = colors.accentGold,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                color = colors.accentGold,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = hadith.translated_text,
            color = colors.textWhite,
            fontSize = 17.sp,
            lineHeight = 28.sp,
            fontFamily = TypographyHelper.getPreferredTranslationFont(hadith.translated_language),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * A content label (`context_*`, `topic_*`) through the resource catalogue first
 * and the bundled content catalogue second.
 *
 * `L.get` returns the key itself when neither table has it; in that case
 * [HadithSearchService.translate] derives a readable label from the id, which is
 * the fallback the source used for these two axes.
 */
private fun contentLabel(key: String, language: String): String {
    val localized = L.get(key, language)
    return if (localized != key) localized else HadithSearchService.translate(key, language)
}
