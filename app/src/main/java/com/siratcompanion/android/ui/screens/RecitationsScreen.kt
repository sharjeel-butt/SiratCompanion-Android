package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.i18n.Strings
import com.siratcompanion.android.quran.QuranService
import com.siratcompanion.android.quran.RecitationTask
import com.siratcompanion.android.ui.components.ReferenceChipItem
import com.siratcompanion.android.ui.components.ReferenceChips
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.TypographyHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

/**
 * Recitation guide, ported from `pages/RecitationsPage.ets`.
 *
 * The HOS page always calls `getRecommendedRecitations(..., showAll = true)` â€”
 * the full catalogue, not the time-of-day shortlist â€” so this screen does the
 * same. `showAll` skips the occasion filter entirely, and that filter is the
 * only thing that consumes `isFriday` / the user's custom events; passing an
 * empty custom-event list is therefore behaviourally exact, not a stub.
 *
 * ## Localization
 *
 * Recitation names, notes and references come from `recitations_<uiLang>.json`
 * through [QuranService] (English is the per-task fallback). Occasion and
 * authenticity badges resolve through the string catalogue: `occasion_<key>`
 * and `grade_<grade>`. An occasion with no catalogue entry is omitted rather
 * than rendering the raw key.
 *
 * ## 1:1 boundary
 *
 * The required public signature exposes no navigation callback, so a row cannot
 * open `SurahDetailsScreen` the way the HarmonyOS row opened
 * `SurahDetailsPage` with its `surahId` / `startVerse` / `endVerse` params. The
 * rows stay informational; no chevron or click affordance is drawn.
 */
@Composable
fun RecitationsScreen(
    modifier: Modifier = Modifier,
    onOpenRecitation: (surahId: Int, startAyah: Int) -> Unit = { _, _ -> }
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val uiLanguage = strings.languageTag

    var tasks by remember { mutableStateOf<List<RecitationTask>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var retryToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(uiLanguage, retryToken) {
        loading = true
        failed = false
        val loaded = withContext(Dispatchers.IO) {
            if (!QuranService.openDatabase(context)) {
                null
            } else {
                QuranService.getRecommendedRecitations(
                    context = context,
                    lang = uiLanguage,
                    isFriday = isFridayToday(),
                    customEvents = emptyList(),
                    showAll = true
                ).takeIf { it.isNotEmpty() }
            }
        }
        tasks = loaded.orEmpty()
        failed = loaded == null
        loading = false
    }

    val uiFont = remember(uiLanguage) { TypographyHelper.getFont(uiLanguage) }
    val uiFontBold = remember(uiLanguage) { TypographyHelper.getFont(uiLanguage, isBold = true) }
    val arabicFontChoice = AppState.arabicFont
    val quranScript = AppState.quranScript
    val arabicFont = remember(arabicFontChoice, quranScript) {
        TypographyHelper.getPreferredArabicFont(quranScript)
    }

    Column(
        modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
    ) {
        when {
            loading && tasks.isEmpty() -> Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = colors.accentGold,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(36.dp)
                )
            }

            failed && tasks.isEmpty() -> Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                ErrorState(onRetry = { retryToken += 1 })
            }

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(tasks, key = { task -> task.id }) { task ->
                    RecitationCard(
                        task = task,
                        uiFont = uiFont,
                        uiFontBold = uiFontBold,
                        arabicFont = arabicFont,
                        onClick = {
                            val startAyah = task.startVerse ?: task.verseSelections.firstOrNull()?.startVerse ?: 1
                            onOpenRecitation(task.surahNumber, startAyah)
                        }
                    )
                }
            }
        }
    }
}

// ============================================================
// CARD
// ============================================================

@Composable
private fun RecitationCard(
    task: RecitationTask,
    uiFont: androidx.compose.ui.text.font.FontFamily,
    uiFontBold: androidx.compose.ui.text.font.FontFamily,
    arabicFont: androidx.compose.ui.text.font.FontFamily,
    onClick: () -> Unit
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(
                text = task.name,
                color = colors.textWhite,
                fontSize = 15.sp,
                fontFamily = uiFontBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (task.notes.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = task.notes,
                    color = colors.textMuted,
                    fontSize = 11.sp,
                    fontFamily = uiFont,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val occasion = occasionLabel(strings, task.occasion)
                if (occasion != null) {
                    Text(
                        text = occasion,
                        color = colors.accentGold,
                        fontSize = 11.sp,
                        fontFamily = uiFont
                    )
                }

                if (task.repeatCount > 1) {
                    Text(
                        text = "${task.repeatCount}x",
                        color = colors.accentGold,
                        fontSize = 10.sp,
                        fontFamily = uiFont,
                        fontWeight = FontWeight.Medium
                    )
                }

                val authenticity = authenticityLabel(strings, task.authenticity)
                if (authenticity.isNotBlank()) {
                    val badgeColors = authenticityBadgeColors(task.authenticity)
                    Text(
                        text = authenticity,
                        color = badgeColors.content,
                        fontSize = 9.sp,
                        fontFamily = uiFont,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(badgeColors.container)
                            .border(1.dp, badgeColors.border, RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(
            modifier = Modifier.widthIn(max = 130.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = task.surahNameArabic,
                style = TextStyle(
                    fontFamily = arabicFont,
                    fontSize = 20.sp,
                    textDirection = TextDirection.Rtl,
                    color = colors.accentGold
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = task.surahNameTransliteration,
                color = colors.textMuted,
                fontSize = 9.sp,
                fontFamily = uiFont,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val range = verseRangeLabel(strings, task)
            if (range != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = range,
                    color = colors.textMuted,
                    fontSize = 9.sp,
                    fontFamily = uiFont,
                    maxLines = 1
                )
            }
        }
        }
        val references = recitationReferenceItems(task)
        if (references.isNotEmpty()) {
            ReferenceChips(references, Modifier.padding(top = 12.dp))
        }
    }
}

private fun recitationReferenceItems(task: RecitationTask): List<ReferenceChipItem> {
    if (task.evidence.isNotEmpty()) return task.evidence.mapIndexedNotNull { index, evidence ->
        val collection = evidence.collection.trim()
        val number = evidence.hadithNumber.trim()
        val label = listOf(collection, number).filter(String::isNotBlank).joinToString(" ")
        label.takeIf(String::isNotBlank)?.let {
            ReferenceChipItem("evidence:$index:$collection:$number", it)
        }
    }
    val label = task.localizedReference.takeIf(String::isNotBlank)
        ?: task.reference.takeIf(String::isNotBlank)
        ?: return emptyList()
    return listOf(ReferenceChipItem("reference:$label", label))
}

// ============================================================
// LABEL HELPERS
// ============================================================

/** `occasion_<key>`, or null when the catalogue has no entry (never show a key). */
private fun occasionLabel(strings: Strings, occasion: String): String? {
    if (occasion.isBlank()) return null
    val key = "occasion_$occasion"
    val label = strings.t(key)
    return if (label == key) null else label
}

/** `grade_<grade>` with the ArkTS uppercase fallback for an unknown grade. */
private fun authenticityLabel(strings: Strings, authenticity: String): String {
    if (authenticity.isBlank()) return ""
    val key = "grade_${authenticity.lowercase()}"
    val label = strings.t(key)
    return if (label == key) authenticity.uppercase() else label
}

private data class AuthenticityBadgeColors(
    val content: Color,
    val container: Color,
    val border: Color
)

private fun authenticityBadgeColors(authenticity: String): AuthenticityBadgeColors =
    when (authenticity.trim().lowercase(Locale.ROOT).replace('-', '_').replace(' ', '_')) {
        "sahih" -> AuthenticityBadgeColors(
            content = Color(0xFF00866A),
            container = Color(0xFFE7F8F3),
            border = Color(0xFF57CDB4)
        )
        "hasan", "hasan_sahih" -> AuthenticityBadgeColors(
            content = Color(0xFF087FC4),
            container = Color(0xFFE8F5FC),
            border = Color(0xFF55B9EA)
        )
        "daif", "daeef", "weak" -> AuthenticityBadgeColors(
            content = Color(0xFFC62828),
            container = Color(0xFFFFEBEE),
            border = Color(0xFFEF9A9A)
        )
        else -> AuthenticityBadgeColors(
            content = Color(0xFFE5E7EB),
            container = Color(0xFF374151),
            border = Color(0xFF6B7280)
        )
    }

/** "Ayahs 2â€“5" for a verse-range task; the whole surah needs no range. */
private fun verseRangeLabel(strings: Strings, task: RecitationTask): String? {
    val start = task.startVerse ?: task.verseSelections.firstOrNull()?.startVerse
    val end = task.endVerse ?: task.verseSelections.firstOrNull()?.endVerse
    return when {
        start != null && end != null && start != end -> "${strings.t("ayahs")} $start - $end"
        start != null -> "${strings.t("ayahs")} $start"
        else -> null
    }
}

private fun isFridayToday(): Boolean =
    Calendar.getInstance().get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY

// ============================================================
// STATES
// ============================================================

@Composable
private fun ErrorState(onRetry: () -> Unit) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    Column(
        Modifier
            .fillMaxSize()
            .padding(vertical = 56.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_warning),
            contentDescription = null,
            tint = colors.statusExpress,
            modifier = Modifier.size(28.dp)
        )
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onRetry) {
            Text(
                text = strings.t("wizard_retry"),
                color = colors.accentGold,
                fontFamily = TypographyHelper.getFont(strings.languageTag)
            )
        }
    }
}
