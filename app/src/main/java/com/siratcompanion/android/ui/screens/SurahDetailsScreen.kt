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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.Breakpoints
import com.siratcompanion.android.core.currentBreakpoint
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.i18n.AppLanguage
import com.siratcompanion.android.i18n.ContentLanguages
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.quran.CompleteSurah
import com.siratcompanion.android.quran.QuranContentCoordinator
import com.siratcompanion.android.quran.QuranService
import com.siratcompanion.android.quran.QuranScript
import com.siratcompanion.android.quran.toEasternArabicDigits
import com.siratcompanion.android.quran.Verse
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.TypographyHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull

/** HOS `SurahDetailsPage` active-script default. */
private const val QURAN_DEFAULT_SCRIPT = "indopak"

/** Same HOS preference key as `QuranScreen`; see the note there. */
private const val ACTIVE_QURAN_SCRIPT_KEY = "active_quran_script"

/** The three reading modes of the ArkTS page. */
private enum class ReadingMode(val labelKey: String) {
    TRANSLATION("mode_translation"),
    READING("mode_reading"),
    MUSHAF("mode_mushaf")
}

/** The result of one load: list metadata plus the requested surah and bismillah. */
private data class LoadedSurah(
    val surahs: List<CompleteSurah>,
    val surah: CompleteSurah,
    val bismillah: String
)

/**
 * Surah reader, ported from `pages/SurahDetailsPage.ets`.
 *
 * ## Data
 *
 * The surah list (for Previous/Next) and the requested surah with all six
 * translations are loaded from `quran.db` through [QuranService]. For every
 * surah except At-Tawbah, the bismillah is read from the bundled data as
 * Al-Fatihah 1:1 rather than hard-coded, so the opening line is the same text
 * source the rest of the reader uses.
 *
 * ## Modes
 *
 * Translation / Reading / Mushaf, as in the original. Translation and Reading
 * render verse-by-verse in a [LazyColumn]; Mushaf renders the continuous text as
 * a single data-backed block. The ArkTS page's "Page N / 604" counter is not
 * ported: the port has no page mapping table (the original's `allPages` was
 * never populated and always showed page 1), so showing a page number would be
 * fabricated UI.
 *
 * ## 1:1 boundary
 *
 * The public signature only carries `surahId`, so the HOS route parameters
 * `startVerse` / `endVerse` (used by Recitations to open a verse range) are not
 * available here; the reader always starts at the first verse. Previous/Next
 * still work because they are internal state in the original too.
 */
@Composable
fun SurahDetailsScreen(
    surahId: Int,
    initialAyah: Int = 1,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onTitleChange: (String) -> Unit = {}
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val uiLanguage = strings.languageTag

    val revision = PreferencesHelper.revision
    val rawQuranLanguage = remember(revision) { ContentLanguages.rawQuranLanguage() }
    val quranLanguage = remember(rawQuranLanguage, uiLanguage) {
        ContentLanguages.resolve(rawQuranLanguage, uiLanguage)
    }
    val quranScript = AppState.quranScript

    var currentId by rememberSaveable(surahId) { mutableIntStateOf(surahId) }
    var surahs by remember { mutableStateOf<List<CompleteSurah>>(emptyList()) }
    var current by remember { mutableStateOf<CompleteSurah?>(null) }
    var bismillah by remember { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(ReadingMode.TRANSLATION) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var retryToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(current?.nameTransliteration) {
        current?.nameTransliteration
            ?.takeIf(String::isNotBlank)
            ?.let(onTitleChange)
    }

    val listState = rememberLazyListState()

    LaunchedEffect(currentId, quranLanguage, quranScript, retryToken) {
        loading = true
        failed = false
        current = null
        bismillah = ""

        val loaded: LoadedSurah? = withContext(Dispatchers.IO) {
            if (!QuranService.openDatabase(context)) return@withContext null

            val allSurahs = QuranService.loadSurahs(context, quranLanguage)
            val surah = QuranService.loadSurah(context, currentId, quranLanguage)
                ?: return@withContext null

            val bismillahRaw = if (surah.id == 9) {
                ""
            } else {
                val source = if (surah.id == 1) {
                    surah
                } else {
                    QuranService.loadSurah(context, 1, quranLanguage)
                }
                source?.verses?.firstOrNull { it.ayah == 1 }?.arabic.orEmpty()
            }

            LoadedSurah(
                surahs = allSurahs,
                surah = surah,
                bismillah = stripTrailingArabicNumber(bismillahRaw)
            )
        }

        surahs = loaded?.surahs.orEmpty()
        current = loaded?.surah
        bismillah = loaded?.bismillah.orEmpty()
        failed = loaded == null
        loading = false
    }

    val displayVerses = remember(current) {
        val verses = current?.verses.orEmpty()
        if (current?.id == 1) verses.filter { it.ayah != 1 } else verses
    }
    val mushafText = remember(displayVerses, quranScript) { buildMushafText(displayVerses, quranScript, TypographyHelper.getQuranFontByScript(quranScript), TypographyHelper.getQuranFontByScript(QuranScript.UTHMANI)) }

    var restoringSavedPosition by remember { mutableStateOf(false) }

    LaunchedEffect(current, displayVerses, bismillah, mode, initialAyah) {
        val loaded = current ?: return@LaunchedEffect
        val saved = withContext(Dispatchers.IO) { QuranContentCoordinator.snapshot().position }
        val savedAyah = saved?.takeIf { it.surahId == loaded.id }?.ayahId
        val targetAyah = initialAyah.takeIf { it > 1 } ?: savedAyah
        val verseIndex = targetAyah?.let { ayah -> displayVerses.indexOfFirst { it.ayah == ayah } } ?: -1
        val headerItems = if (loaded.id != 9 && bismillah.isNotBlank()) 1 else 0
        restoringSavedPosition = true
        if (mode == ReadingMode.MUSHAF || verseIndex < 0) {
            listState.scrollToItem(0)
        } else {
            listState.scrollToItem(verseIndex + headerItems)
        }
        restoringSavedPosition = false
    }

    // Persist the first visible ayah only when the effective reader position
    // changes. This avoids duplicate writes from ordinary recomposition.
    LaunchedEffect(currentId, mode, displayVerses, bismillah) {
        val loaded = current ?: return@LaunchedEffect
        if (restoringSavedPosition) return@LaunchedEffect
        if (mode == ReadingMode.MUSHAF) {
            withContext(Dispatchers.IO) {
                QuranContentCoordinator.recordVerseOpened(loaded.id, displayVerses.firstOrNull()?.ayah ?: 1)
            }
            return@LaunchedEffect
        }
        val headerItems = if (loaded.id != 9 && bismillah.isNotBlank()) 1 else 0
        snapshotFlow { listState.firstVisibleItemIndex }
            .mapNotNull { itemIndex ->
                displayVerses.getOrNull((itemIndex - headerItems).coerceAtLeast(0))?.ayah
            }
            .distinctUntilChanged()
            .collectLatest { ayahId ->
                withContext(Dispatchers.IO) {
                    QuranContentCoordinator.recordVerseOpened(loaded.id, ayahId)
                }
            }
    }

    // Preload the script faces while the DB query runs, as in the surah list.
    LaunchedEffect(Unit) { TypographyHelper.preloadLargeFontsAsync() }

    val quranFont = remember(quranScript) {
        TypographyHelper.getQuranFontByScript(quranScript)
    }
    val ayahMarkerFont = remember { TypographyHelper.getQuranFontByScript(QuranScript.UTHMANI) }
    LaunchedEffect(quranScript, current?.id, current?.verses?.firstOrNull()?.arabic) {
        AppLogger.info(
            "QuranScriptDiag",
            "screen-render script=$quranScript surah=${current?.id} firstVerse=${current?.verses?.firstOrNull()?.arabic?.take(120)} font=${quranFont.hashCode()}"
        )
        android.util.Log.i(
            "QuranScriptDiag",
            "DIRECT LOGCAT TEST: script=$quranScript"
        )
    }
    val translationFontChoice = AppState.translationFont
    val translationFont = remember(quranLanguage, translationFontChoice) {
        TypographyHelper.getPreferredTranslationFont(quranLanguage)
    }
    val uiFont = remember(uiLanguage) { TypographyHelper.getFont(uiLanguage) }
    val uiFontBold = remember(uiLanguage) { TypographyHelper.getFont(uiLanguage, isBold = true) }
    val breakpoint = currentBreakpoint()
    val readerMaxWidth = when {
        !Breakpoints.isTablet(breakpoint) -> Float.POSITIVE_INFINITY
        mode == ReadingMode.TRANSLATION -> 720f
        mode == ReadingMode.READING -> 800f
        else -> 840f
    }.dp

    Column(
        modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
            .testTag("quran_reader_root")
    ) {
        val loaded = current
        when {
            loading -> Box(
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

            failed || loaded == null -> Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                ErrorState(onRetry = { retryToken += 1 })
            }

            else -> {
                SurahHeader(
                    surah = loaded,
                    uiLanguage = uiLanguage,
                    uiFont = uiFont,
                    uiFontBold = uiFontBold,
                    quranFont = quranFont
                )
                Spacer(Modifier.height(10.dp))

                ModeTabs(
                    mode = mode,
                    onModeChange = { mode = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentWidth(Alignment.CenterHorizontally)
                        .widthIn(max = readerMaxWidth)
                        .testTag("quran_reader_controls")
                )

                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("quran_reader_content")
                ) {
                    if (displayVerses.isEmpty()) {
                        EmptyState()
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 16.dp)
                        ) {
                            if (loaded.id != 9 && bismillah.isNotBlank()) {
                                item(key = "bismillah") {
                                    Text(
                                        text = bismillah,
                                        style = TextStyle(
                                            fontFamily = quranFont,
                                            fontSize = TypographyHelper.getArabicFontSize(
                                                TypographyHelper.BISMILLAH_FONT_SIZE
                                            ).sp,
                                            lineHeight = TypographyHelper.getArabicLineHeight(
                                                TypographyHelper.BISMILLAH_LINE_HEIGHT
                                            ).sp,
                                            color = colors.accentGold,
                                            textAlign = TextAlign.Center,
                                            textDirection = TextDirection.Rtl
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 20.dp)
                                    )
                                }
                            }

                            if (mode == ReadingMode.MUSHAF) {
                                item(key = "mushaf") {
                                    Text(
                                        text = mushafText,
                                        style = TextStyle(
                                            fontFamily = quranFont,
                                            fontSize = TypographyHelper.getArabicFontSize(
                                                TypographyHelper.QURAN_FONT_SIZE_MUSHAF
                                            ).sp,
                                            lineHeight = TypographyHelper.getArabicLineHeight(
                                                TypographyHelper.QURAN_LINE_HEIGHT_MUSHAF
                                            ).sp,
                                            color = colors.textWhite,
                                            textAlign = TextAlign.Right,
                                            textDirection = TextDirection.Rtl
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .wrapContentWidth(Alignment.CenterHorizontally)
                                              .widthIn(max = readerMaxWidth)
                                              .padding(horizontal = 20.dp)
                                    )
                                }
                            } else {
                                items(
                                    items = displayVerses,
                                    key = { verse -> "${loaded.id}-${verse.ayah}" }
                                ) { verse ->
                                    VerseBlock(
                                        verse = verse,
                                        quranScript = quranScript,
                                        showTranslation = mode == ReadingMode.TRANSLATION,
                                        translation = translationFor(verse, quranLanguage),
                                        quranFont = quranFont,
                                        ayahMarkerFont = ayahMarkerFont,
                                        uiFont = uiFont,
                                        translationFont = translationFont,
                                        uiLanguage = uiLanguage,
                                        maxWidth = readerMaxWidth
                                    )
                                }
                            }

                            item(key = "tail") { Spacer(Modifier.height(16.dp)) }
                        }
                    }
                }

                val index = surahs.indexOfFirst { it.id == currentId }
                Pager(
                    canGoPrevious = index > 0,
                    canGoNext = index >= 0 && index < surahs.lastIndex,
                    isRtl = strings.isRtl,
                    onPrevious = {
                        if (index > 0) currentId = surahs[index - 1].id
                    },
                    onNext = {
                        if (index >= 0 && index < surahs.lastIndex) {
                            currentId = surahs[index + 1].id
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentWidth(Alignment.CenterHorizontally)
                        .widthIn(max = readerMaxWidth)
                        .testTag("quran_reader_pager")
                )
            }
        }
    }
}

// ============================================================
// HEADER / MODES / PAGER
// ============================================================

@Composable
private fun SurahHeader(
    surah: CompleteSurah,
    uiLanguage: String,
    uiFont: FontFamily,
    uiFontBold: FontFamily,
    quranFont: FontFamily
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val juz = (surah.id + 1) / 2

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 58.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = surah.nameTransliteration,
                color = colors.textWhite,
                fontSize = TypographyHelper.getFontSize(uiLanguage, 18f).sp,
                lineHeight = TypographyHelper.getLineHeight(uiLanguage, 24f).sp,
                fontFamily = uiFontBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                // "Juz" is the ArkTS page's approximation (id / 2, rounded up);
                // the database has no juz column. `revelationPlace` is data.
                text = "${strings.t("juz_label")} $juz · ${surah.revelationPlace} · " +
                    "${surah.ayahCount} ${strings.t("ayahs")}",
                color = colors.textMuted,
                fontSize = 11.sp,
                fontFamily = uiFont,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.width(12.dp))

        Text(
            text = surah.nameArabic,
            style = TextStyle(
                fontFamily = quranFont,
                fontSize = TypographyHelper.getArabicFontSize(24f).sp,
                lineHeight = TypographyHelper.getArabicLineHeight(34f).sp,
                color = colors.accentGold,
                textDirection = TextDirection.Rtl
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 140.dp)
        )
    }
}

@Composable
private fun ModeTabs(
    mode: ReadingMode,
    onModeChange: (ReadingMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current

    Row(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.tintSubtle)
            .padding(2.dp)
    ) {
        ReadingMode.entries.forEach { candidate ->
            val selected = candidate == mode
            Text(
                text = strings.t(candidate.labelKey),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (selected) colors.cardDark else Color.Transparent)
                    .clickable { onModeChange(candidate) }
                    .padding(vertical = 8.dp),
                color = if (selected) colors.textWhite else colors.textMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun Pager(
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    isRtl: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current

    Row(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PagerButton(
            label = strings.t("previous_surah"),
            iconFirst = true,
            rotation = if (isRtl) 0f else 180f,
            enabled = canGoPrevious,
            onClick = onPrevious,
            modifier = Modifier.weight(1f)
        )
        PagerButton(
            label = strings.t("next_surah"),
            iconFirst = false,
            rotation = if (isRtl) 180f else 0f,
            enabled = canGoNext,
            onClick = onNext,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun PagerButton(
    label: String,
    iconFirst: Boolean,
    rotation: Float,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    Row(
        modifier = modifier
            .height(44.dp)
            .alpha(if (enabled) 1f else 0.3f)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconFirst) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = colors.accentGold,
                modifier = Modifier
                    .size(14.dp)
                    .rotate(rotation)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            color = colors.accentGold,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        if (!iconFirst) {
            Spacer(Modifier.width(6.dp))
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = colors.accentGold,
                modifier = Modifier
                    .size(14.dp)
                    .rotate(rotation)
            )
        }
    }
}

// ============================================================
// VERSE
// ============================================================

@Composable
private fun VerseBlock(
    verse: Verse,
    quranScript: String,
    showTranslation: Boolean,
    translation: String,
    quranFont: FontFamily,
    ayahMarkerFont: FontFamily,
    uiFont: FontFamily,
    translationFont: FontFamily,
    uiLanguage: String,
    maxWidth: androidx.compose.ui.unit.Dp
) {
    val colors = LocalThemeColors.current

    Column(
        Modifier
            .fillMaxWidth()
            .wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = maxWidth)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            AyahBadge(ayah = verse.ayah, uiFont = uiFont)
        }

        Spacer(Modifier.height(4.dp))

        Text(
            text = verseTextForDisplay(verse, quranScript, quranFont, ayahMarkerFont),
            style = TextStyle(
                fontFamily = quranFont,
                fontSize = TypographyHelper.getArabicFontSize(
                    TypographyHelper.QURAN_FONT_SIZE_VERSE
                ).sp,
                lineHeight = TypographyHelper.getArabicLineHeight(
                    TypographyHelper.QURAN_LINE_HEIGHT_VERSE
                ).sp,
                color = colors.textWhite,
                textAlign = TextAlign.Right,
                textDirection = TextDirection.Rtl
            ),
            modifier = Modifier.fillMaxWidth()
        )

        if (showTranslation && translation.isNotBlank()) {
            Text(
                text = translation,
                color = colors.textMuted,
                fontSize = TypographyHelper.getFontSize(uiLanguage, 15f).sp,
                lineHeight = TypographyHelper.getLineHeight(uiLanguage, 22f).sp,
                fontFamily = translationFont,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            )
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = colors.borderSoft)
    }
}

@Composable
private fun AyahBadge(ayah: Int, uiFont: FontFamily) {
    val colors = LocalThemeColors.current
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .border(1.dp, colors.textMuted, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = ayah.toString(),
            color = colors.textMuted,
            fontSize = 12.sp,
            fontFamily = uiFont
        )
    }
}

// ============================================================
// LANGUAGE PICKER (same contract as `QuranScreen`)
// ============================================================

@Composable
private fun QuranLanguagePicker(
    rawLanguage: String,
    onSelect: (String) -> Unit
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    var expanded by remember { mutableStateOf(false) }

    val selectedCode = if (rawLanguage == ContentLanguages.DEFAULT || !AppLanguage.isSupported(rawLanguage)) {
        ContentLanguages.DEFAULT
    } else {
        rawLanguage
    }
    val selectedLabel = if (selectedCode == ContentLanguages.DEFAULT) {
        strings.t("lang_app_default")
    } else {
        strings.t("lang_$selectedCode")
    }
    val codes = remember { listOf(ContentLanguages.DEFAULT) + AppLanguage.SUPPORTED_CODES }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = strings.t("quran_translation_lang"),
            color = colors.textMuted,
            fontSize = 10.sp,
            modifier = Modifier.weight(1f)
        )
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.cardDark)
                    .border(1.dp, colors.borderSoft, RoundedCornerShape(16.dp))
                    .clickable { expanded = true }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = selectedLabel,
                    color = colors.accentGold,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_down),
                    contentDescription = null,
                    tint = colors.accentGold,
                    modifier = Modifier.size(14.dp)
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                codes.forEach { code ->
                    val label = if (code == ContentLanguages.DEFAULT) {
                        strings.t("lang_app_default")
                    } else {
                        strings.t("lang_$code")
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = label,
                                color = if (code == selectedCode) colors.accentGold else colors.textWhite,
                                fontSize = 13.sp
                            )
                        },
                        onClick = {
                            expanded = false
                            onSelect(code)
                        }
                    )
                }
            }
        }
    }
}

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

@Composable
private fun EmptyState() {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = strings.t("hadith_no_results"),
            color = colors.textMuted,
            fontSize = 14.sp,
            fontFamily = TypographyHelper.getFont(strings.languageTag)
        )
    }
}

// ============================================================
// ARABIC TEXT HELPERS
// ============================================================

/**
 * Remove the trailing ayah number and normalize whitespace.
 *
 * `quran.db` stores each ayah with a trailing non-breaking space plus Arabic
 * digits (`…\u00A0١`). The reader shows the number in its own badge, so it must
 * be stripped here; the ArkTS original used the same two-regex cleanup.
 */
private fun stripTrailingArabicNumber(text: String): String =
    text
        .replace(
            Regex(
                """[\s\u00A0\u061C\u200E\u200F\u202A-\u202E\u2066-\u2069\u06DD\uFD3E\uFD3F0-9\u0660-\u0669\u06F0-\u06F9]+$"""
            ),
            ""
        )
        .trimEnd()


private fun toArabicNumerals(number: Int): String {
    val arabicDigits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
    val latin = number.toString()
    val out = StringBuilder(latin.length)
    for (digit in latin) {
        out.append(arabicDigits[digit - '0'])
    }
    return out.toString()
}
  /**
   * Rendering DB text is authoritative and already carries the script-specific
   * ayah ending. Do not synthesize another marker here.
   */
  private fun verseTextForDisplay(
    verse: Verse,
    scriptValue: String,
    quranFont: FontFamily,
    ayahMarkerFont: FontFamily
): AnnotatedString {
    QuranScript.fromStorage(scriptValue)
    val cleanText = stripTrailingArabicNumber(verse.arabic)
    return buildAnnotatedString {
        withStyle(SpanStyle(fontFamily = quranFont)) { append(cleanText) }
        append('\u00A0')
        withStyle(SpanStyle(fontFamily = ayahMarkerFont)) {
            append(verse.ayah.toEasternArabicDigits())
        }
    }
}

private fun buildMushafText(
    verses: List<Verse>,
    script: String,
    quranFont: FontFamily,
    ayahMarkerFont: FontFamily
): AnnotatedString = buildAnnotatedString {
    verses.forEachIndexed { index, verse ->
        if (index > 0) append(' ')
        append(verseTextForDisplay(verse, script, quranFont, ayahMarkerFont))
    }
}

/** The selected translation, falling back to English as the ArkTS page did. */
private fun translationFor(verse: Verse, language: String): String {
    if (language == "ar") return ""
    return verse.translations[language] ?: verse.translations["en"] ?: ""
}
