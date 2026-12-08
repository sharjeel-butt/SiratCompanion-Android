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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.core.Breakpoints
import com.siratcompanion.android.core.currentBreakpoint
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.i18n.AppLanguage
import com.siratcompanion.android.i18n.ContentLanguages
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.quran.CompleteSurah
import com.siratcompanion.android.quran.QuranContentCoordinator
import com.siratcompanion.android.quran.QuranService
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.TypographyHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Preference key the HarmonyOS reader used for the Arabic script face
 * (`AppStorage['active_quran_script']`). No Android settings screen writes it
 * yet, so the HOS default is the fallback; reading it here means a future script
 * picker is picked up without touching this screen.
 */
private const val ACTIVE_QURAN_SCRIPT_KEY = "active_quran_script"

/** Canonical HOS default — `SurahDetailsPage` / `QuranPage` both fall back to it. */
private const val QURAN_DEFAULT_SCRIPT = "indopak"

/**
 * Qur'an surah browser, ported from `pages/QuranPage.ets`.
 *
 * The page chrome (back arrow + title) lives in `MainTabs.SecondaryPage`; this
 * file is the page body: translation-language picker, search field and the
 * 114-row surah list.
 *
 * ## Data
 *
 * `QuranService.loadSurahs()` is a metadata-only query over the bundled
 * `quran.db`, which [QuranService.openDatabase] materialises/opens first. Both
 * run on `Dispatchers.IO`; nothing here reads the database on the main thread.
 *
 * ## Translation language
 *
 * `quran_translation_lang` is independent of the UI language: [ContentLanguages]
 * stores a raw pick (`"default"` or a code) and resolves `"default"` against the
 * current UI language. Reading [PreferencesHelper.revision] makes a pick made on
 * another screen (or in this picker) reload the list immediately.
 *
 * ## List
 *
 * A [LazyColumn] — never a scrolling `Column` — because the full list is 114
 * rows and the reader can grow (search + future features) without changing the
 * composition model.
 */
@Composable
fun QuranScreen(onOpenSurah: (Int) -> Unit, onOpenExplorer: () -> Unit = {}, modifier: Modifier = Modifier) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val uiLanguage = strings.languageTag

    val revision = PreferencesHelper.revision
    val rawQuranLanguage = remember(revision) { ContentLanguages.rawQuranLanguage() }
    val quranLanguage = remember(rawQuranLanguage, uiLanguage) {
        ContentLanguages.resolve(rawQuranLanguage, uiLanguage)
    }
    val quranScript = remember(revision) {
        PreferencesHelper.getString(ACTIVE_QURAN_SCRIPT_KEY, QURAN_DEFAULT_SCRIPT)
    }

    var surahs by remember { mutableStateOf<List<CompleteSurah>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var retryToken by remember { mutableIntStateOf(0) }
    val breakpoint = currentBreakpoint()
    val showDetailPane = Breakpoints.isTablet(breakpoint)
    var selectedSurahId by rememberSaveable { mutableIntStateOf(1) }

    // Initialize P5.6 workflow off the main thread and restore the last-read
    // Surah into the existing tablet detail pane. Phone navigation is unchanged.
    LaunchedEffect(quranLanguage) {
        val snapshot = withContext(Dispatchers.IO) {
            QuranContentCoordinator.initialize(context, quranLanguage)
        }
        snapshot.position?.surahId?.let { lastSurahId ->
            selectedSurahId = lastSurahId.coerceIn(1, 114)
        }
    }

    LaunchedEffect(quranLanguage, retryToken) {
        loading = true
        failed = false
        val loaded = withContext(Dispatchers.IO) {
            if (!QuranService.openDatabase(context)) {
                null
            } else {
                QuranService.loadSurahs(context, quranLanguage).takeIf { it.isNotEmpty() }
            }
        }
        surahs = loaded.orEmpty()
        failed = loaded == null
        loading = false
    }

    val filteredSurahs = remember(surahs, query) {
        val needle = query.trim()
        if (needle.isEmpty()) {
            surahs
        } else {
            surahs.filter { surah ->
                surah.nameTransliteration.contains(needle, ignoreCase = true) ||
                    surah.id.toString() == needle
            }
        }
    }

    val uiFont = remember(uiLanguage) { TypographyHelper.getFont(uiLanguage) }
    val uiFontBold = remember(uiLanguage) { TypographyHelper.getFont(uiLanguage, isBold = true) }

    // Warm the large script faces off the main thread while the database query
    // runs; the first row that needs a face then finds it in FontRegistry's cache.
    LaunchedEffect(Unit) { TypographyHelper.preloadLargeFontsAsync() }

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
            .testTag("quran_adaptive_root")
    ) {
        Column(
            modifier = if (showDetailPane) {
                Modifier.width(if (Breakpoints.isLarge(breakpoint)) 360.dp else 300.dp).fillMaxSize().testTag("quran_list_pane")
            } else {
                Modifier.fillMaxSize().testTag("quran_list_pane")
            }
        ) {
        OutlinedButton(
            onClick = onOpenExplorer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 20.dp)
                .testTag("quran_explorer_open")
        ) { Text("Explore Quran collections", fontFamily = uiFont) }
        Spacer(Modifier.height(18.dp))

        TextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("quran_search"),
            singleLine = true,
            textStyle = TextStyle(fontFamily = uiFont, fontSize = 15.sp),
            placeholder = {
                Text(
                    text = strings.t("search_surahs"),
                    color = colors.textMuted,
                    fontSize = 14.sp,
                    fontFamily = uiFont
                )
            },
            shape = RoundedCornerShape(12.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = colors.cardDark,
                unfocusedContainerColor = colors.cardDark,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = colors.accentGold,
                focusedPlaceholderColor = colors.textMuted,
                unfocusedPlaceholderColor = colors.textMuted
            )
        )

        Spacer(Modifier.height(12.dp))

        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when {
                loading && surahs.isEmpty() -> LoadingState()

                failed && surahs.isEmpty() -> ErrorState(onRetry = { retryToken += 1 })

                filteredSurahs.isEmpty() -> EmptyState()

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("quran_surah_list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredSurahs, key = { surah -> surah.id }) { surah ->
                        SurahRow(
                            surah = surah,
                            uiFont = uiFont,
                            uiFontBold = uiFontBold,
                            quranScript = quranScript,
                            onOpen = {
                                if (showDetailPane) selectedSurahId = surah.id else onOpenSurah(surah.id)
                            }
                        )
                    }
                }
            }
        }
        }
        if (showDetailPane) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .testTag("quran_detail_pane")
            ) {
                SurahDetailsScreen(surahId = selectedSurahId, modifier = Modifier.testTag("quran_reader_root"))
            }
        }
    }
}

// ============================================================
// LANGUAGE PICKER
// ============================================================

/**
 * A compact translation-language picker. `"default"` follows the UI language,
 * exactly like the ArkTS `getQuranTranslationLang()` fallback.
 */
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
            .padding(horizontal = 16.dp, vertical = 10.dp),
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
// SURAH ROW
// ============================================================

@Composable
private fun SurahRow(
    surah: CompleteSurah,
    uiFont: FontFamily,
    uiFontBold: FontFamily,
    quranScript: String,
    onOpen: () -> Unit
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val quranFont = remember(quranScript) { TypographyHelper.getPreferredArabicFont(quranScript) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(colors.tintSubtle)
                .border(1.dp, colors.accentGold, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = surah.id.toString(),
                color = colors.accentGold,
                fontSize = 14.sp,
                fontFamily = uiFontBold
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Text(
                text = surah.nameTransliteration,
                color = colors.textWhite,
                fontSize = 16.sp,
                fontFamily = uiFontBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                // `revelationPlace` is the database value ("Meccan" / "Medinan"):
                // the string catalogue has no `revelation_meccan`/`medinan` keys.
                text = "${surah.revelationPlace} · ${surah.ayahCount} ${strings.t("ayahs")}",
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
                fontSize = 22.sp,
                textDirection = TextDirection.Rtl,
                color = colors.accentGold
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 120.dp)
        )
    }
}

// ============================================================
// SHARED STATES
// ============================================================

@Composable
private fun LoadingState() {
    val colors = LocalThemeColors.current
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            color = colors.accentGold,
            strokeWidth = 2.dp,
            modifier = Modifier.size(36.dp)
        )
    }
}

@Composable
private fun ErrorState(onRetry: () -> Unit) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 56.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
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
