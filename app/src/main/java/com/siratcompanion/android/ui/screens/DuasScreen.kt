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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.AssetReader
import com.siratcompanion.android.core.RawPaths
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.duas.CompleteDua
import com.siratcompanion.android.duas.DuaService
import com.siratcompanion.android.i18n.AppLanguage
import com.siratcompanion.android.i18n.ContentLanguages
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.i18n.Strings
import com.siratcompanion.android.ui.components.ReferenceChipItem
import com.siratcompanion.android.ui.components.ReferenceChips
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.TypographyHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/** The five timings a dua can be bound to, in the ArkTS picker's order. */
private val PRAYER_IDS = listOf("fajr", "dhuhr", "asr", "maghrib", "isha")

/** A category chip: `"all"`, `"favorites"`, or a canonical `categories.json` name. */
private data class CategoryChip(val name: String, val count: Int)

/** One successful load: the merged library plus the canonical category order. */
private data class LoadedDuas(val duas: List<CompleteDua>, val categories: List<String>)

/**
 * Dua library, ported from `pages/DuasPage.ets`.
 *
 * ## Data
 *
 * [DuaService.loadDuas] merges `duas/duas_base.json` with the UI-language
 * overlay (name + reference) and the independent translation-language overlay
 * (translation body). Favourites and prayer bindings come from preferences.
 * The canonical chip order is read from `duas/categories.json` and falls back to
 * the order the loaded duas present if that asset is unavailable.
 *
 * ## Translation language
 *
 * `dua_translation_lang` is independent of the UI language, exactly as the
 * `ContentLanguages` split documents: the picker changes only the translation
 * body, while names and references stay in the UI language.
 *
 * ## List
 *
 * A [LazyColumn] for the cards and a [LazyRow] for the chips; the 98-row
 * library never goes into a vertically scrolling `Column`.
 */
@Composable
fun DuasScreen(
    modifier: Modifier = Modifier,
    initialPrayer: String? = null,
    onOpenQuranReference: (Int, Int) -> Unit = { _, _ -> },
    onOpenHadithReference: (String) -> Unit = {}
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val uiLanguage = strings.languageTag
    val scope = rememberCoroutineScope()

    val revision = PreferencesHelper.revision
    val rawDuaLanguage = remember(revision) { ContentLanguages.rawDuaLanguage() }
    val duaLanguage = remember(rawDuaLanguage, uiLanguage) {
        ContentLanguages.resolve(rawDuaLanguage, uiLanguage)
    }

    var allDuas by remember { mutableStateOf<List<CompleteDua>>(emptyList()) }
    var categories by remember { mutableStateOf<List<String>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var activeCategory by remember { mutableStateOf("all") }
    val normalizedInitialPrayer = remember(initialPrayer) { normalizePrayerFilter(initialPrayer) }
    var activePrayer by remember(initialPrayer) { mutableStateOf(normalizedInitialPrayer) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var retryToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(duaLanguage, uiLanguage, retryToken) {
        loading = true
        failed = false
        val loaded = withContext(Dispatchers.IO) {
            val duas = DuaService.loadDuas(context, duaLanguage, uiLanguage)
            if (duas.isEmpty()) {
                null
            } else {
                val canonical = readCanonicalCategories()
                LoadedDuas(
                    duas = duas,
                    categories = if (canonical.isEmpty()) {
                        duas.map { it.category }.distinct()
                    } else {
                        canonical
                    }
                )
            }
        }
        allDuas = loaded?.duas.orEmpty()
        categories = loaded?.categories.orEmpty()
        failed = loaded == null
        loading = false
    }

    val chips = remember(allDuas, categories) {
        buildList {
            add(CategoryChip("all", allDuas.size))
            add(CategoryChip("favorites", allDuas.count { it.isFavorite }))
            for (category in categories) {
                val count = allDuas.count { it.category == category }
                if (count > 0) add(CategoryChip(category, count))
            }
        }
    }

    // Keep the selection valid after a reload (a category can disappear, and
    // the ArkTS page reset to "all" in the same situation).
    LaunchedEffect(chips) {
        if (activeCategory != "all" &&
            activeCategory != "favorites" &&
            chips.none { it.name == activeCategory }
        ) {
            activeCategory = "all"
        }
    }

    val filteredDuas = remember(allDuas, activeCategory, query, activePrayer) {
        var result = allDuas
        activePrayer?.let { prayerId ->
            result = result.filter { dua ->
                dua.boundPrayerIds.any { normalizePrayerFilter(it) == prayerId }
            }
        }
        result = when (activeCategory) {
            "favorites" -> result.filter { it.isFavorite }
            "all" -> result
            else -> result.filter { it.category == activeCategory }
        }
        val needle = query.trim()
        if (needle.isNotEmpty()) {
            result = result.filter { dua ->
                dua.translatedName.contains(needle, ignoreCase = true) ||
                    dua.translatedText.contains(needle, ignoreCase = true) ||
                    dua.arabic.contains(needle, ignoreCase = true)
            }
        }
        result
    }

    val uiFont = remember(uiLanguage) { TypographyHelper.getFont(uiLanguage) }
    val uiFontBold = remember(uiLanguage) { TypographyHelper.getFont(uiLanguage, isBold = true) }
    val selectedArabicFont = AppState.arabicFont
    val selectedQuranScript = AppState.quranScript
    val arabicFont = remember(selectedArabicFont, selectedQuranScript, revision) {
        TypographyHelper.getPreferredArabicFont(selectedQuranScript)
    }
    LaunchedEffect(selectedArabicFont, selectedQuranScript) {
        TypographyHelper.preloadLargeFontsAsync()
    }
    val isFriday = remember { isFridayToday() }

    Column(
        modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
    ) {
        TextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            singleLine = true,
            textStyle = TextStyle(fontFamily = uiFont, fontSize = 15.sp),
            placeholder = {
                Text(
                    text = strings.t("search_duas"),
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

        Spacer(Modifier.height(10.dp))

        if (chips.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                activePrayer?.let { prayerId ->
                    item(key = "prayer_filter_$prayerId") {
                        PrayerFilterChip(
                            prayerId = prayerId,
                            strings = strings,
                            uiFont = uiFont,
                            onRemove = { activePrayer = null }
                        )
                    }
                }
                items(chips, key = { chip -> chip.name }) { chip ->
                    val selected = chip.name == activeCategory
                    Text(
                        text = "${categoryLabel(strings, chip.name)} (${chip.count})",
                        color = if (selected) colors.textOnAccent else colors.textMuted,
                        fontSize = TypographyHelper.getFontSize(uiLanguage, 13f).sp,
                        fontFamily = uiFont,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) colors.accentGold else colors.cardDark)
                            .clickable { activeCategory = chip.name }
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when {
                loading && allDuas.isEmpty() -> LoadingState()

                failed && allDuas.isEmpty() -> ErrorState(onRetry = { retryToken += 1 })

                filteredDuas.isEmpty() -> EmptyState()

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredDuas, key = { dua -> dua.id }) { dua ->
                        DuaCard(
                            dua = dua,
                            isFriday = isFriday,
                            uiLanguage = uiLanguage,
                            uiFont = uiFont,
                            uiFontBold = uiFontBold,
                            arabicFont = arabicFont,
                            onToggleFavorite = {
                                val favourites = allDuas.filter { it.isFavorite }.map { it.id }
                                scope.launch {
                                    runCatching { DuaService.toggleFavorite(dua.id, favourites) }
                                    retryToken += 1
                                }
                            },
                            onOpenQuranReference = onOpenQuranReference,
                            onOpenHadithReference = onOpenHadithReference,
                            onBind = { prayerId ->
                                val isBound = dua.boundPrayerIds.contains(prayerId)
                                scope.launch {
                                    runCatching {
                                        DuaService.bindToPrayer(dua.id, prayerId, !isBound)
                                    }
                                    retryToken += 1
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

// ============================================================
// DUA CARD
// ============================================================

@Composable
private fun DuaCard(
    dua: CompleteDua,
    isFriday: Boolean,
    uiLanguage: String,
    uiFont: FontFamily,
    uiFontBold: FontFamily,
    arabicFont: FontFamily,
    onOpenQuranReference: (Int, Int) -> Unit,
    onOpenHadithReference: (String) -> Unit,
    onToggleFavorite: () -> Unit,
    onBind: (String) -> Unit
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    var menuOpen by remember(dua.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, RoundedCornerShape(16.dp))
            .padding(20.dp)
    ) {
        // ---- Name + favourite ----
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = dua.translatedName,
                color = colors.accentGold,
                fontSize = TypographyHelper.getFontSize(uiLanguage, 16f).sp,
                lineHeight = TypographyHelper.getLineHeight(uiLanguage, 22f).sp,
                fontFamily = uiFontBold,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_heart),
                    contentDescription = strings.t("dua_cat_favorites"),
                    tint = if (dua.isFavorite) colors.statusExpress else colors.textMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // ---- Arabic body ----
        Text(
            text = dua.arabic,
            style = TextStyle(
                fontFamily = arabicFont,
                fontSize = TypographyHelper.getArabicFontSize(26f).sp,
                lineHeight = TypographyHelper.getArabicLineHeight(42f).sp,
                color = colors.textWhite,
                textAlign = TextAlign.Center,
                textDirection = TextDirection.Rtl
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 14.dp)
        )

        // ---- Translation body (independent language) ----
        if (dua.translatedText.isNotBlank()) {
            Text(
                text = dua.translatedText,
                color = colors.textMuted,
                fontSize = TypographyHelper.getFontSize(uiLanguage, 14f).sp,
                lineHeight = TypographyHelper.getLineHeight(uiLanguage, 20f).sp,
                fontFamily = uiFont,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            )
        }

        // ---- References + bind menu ----
        val referenceItems = duaReferenceItems(dua, onOpenQuranReference, onOpenHadithReference)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            ReferenceChips(referenceItems, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Box {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFF2FAF5))
                        .border(1.dp, Color(0xFFE1E9E4), RoundedCornerShape(14.dp))
                        .clickable { menuOpen = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(strings.t("bind_prayer"), color = Color(0xFF18B85A),
                        fontSize = TypographyHelper.getFontSize(uiLanguage, 11f).sp,
                        fontFamily = uiFont, fontStyle = FontStyle.Italic)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    PRAYER_IDS.forEach { prayerId ->
                        val bound = dua.boundPrayerIds.contains(prayerId)
                        val labelKey = if (prayerId == "dhuhr" && isFriday) "prayer_jummah" else "prayer_$prayerId"
                        DropdownMenuItem(
                            text = { Text(strings.t(labelKey), color = colors.textWhite, fontFamily = uiFont) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_check), null,
                                tint = if (bound) colors.accentGold else Color.Transparent,
                                modifier = Modifier.size(16.dp)) },
                            onClick = { menuOpen = false; onBind(prayerId) }
                        )
                    }
                }
            }
        }
    }
}

// ============================================================
// LABELS
// ============================================================

/**
 * `all` / `favorites` use the shared dua-category keys; every canonical
 * category has a `dua_cat_<name>` entry. The raw-name fallback only exists so a
 * future category added to the bundle cannot leak a resource key into the UI.
 */
@Composable
private fun PrayerFilterChip(
    prayerId: String,
    strings: Strings,
    uiFont: FontFamily,
    onRemove: () -> Unit
) {
    val colors = LocalThemeColors.current
    val label = prayerFilterLabel(prayerId, strings)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(colors.accentGold)
            .clickable(onClick = onRemove)
            .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "${strings.t("duas")} $label",
            color = colors.textOnAccent,
            fontSize = TypographyHelper.getFontSize(strings.languageTag, 13f).sp,
            fontFamily = uiFont,
            maxLines = 1
        )
        Text(
            text = "×",
            color = colors.textOnAccent,
            fontSize = 17.sp,
            fontFamily = uiFont,
            maxLines = 1
        )
    }
}

private fun normalizePrayerFilter(value: String?): String? = when (value?.trim()?.lowercase()) {
    "fajr" -> "fajr"
    "dhuhr", "zuhr", "jummah", "jumuah", "friday" -> "dhuhr"
    "asr" -> "asr"
    "maghrib" -> "maghrib"
    "isha", "ishaa" -> "isha"
    else -> null
}

private fun prayerFilterLabel(prayerId: String, strings: Strings): String {
    val key = if (prayerId == "dhuhr" && isFridayToday()) "prayer_jummah" else "prayer_$prayerId"
    val prayer = strings.t(key).takeUnless { it.isBlank() || it == key }
        ?: prayerId.replaceFirstChar { it.titlecase() }
    val templateKey = "duas_for_prayer"
    val template = strings.t(templateKey)
    return if (template.isBlank() || template == templateKey) "for $prayer" else template.replace("{prayer}", prayer)
}

private fun categoryLabel(strings: Strings, category: String): String {
    if (category == "all") return strings.t("dua_cat_all")
    if (category == "favorites") return strings.t("dua_cat_favorites")
    val key = "dua_cat_$category"
    val label = strings.t(key)
    return if (label == key) category.replace('_', ' ') else label
}

/** Canonical chip order from `duas/categories.json`; empty when unreadable. */
private fun readCanonicalCategories(): List<String> {
    val array = runCatching { AssetReader.readJsonArray(RawPaths.DUA_CATEGORIES) }
        .getOrNull() ?: return emptyList()
    val out = ArrayList<String>(array.length())
    for (index in 0 until array.length()) {
        val name = array.optJSONObject(index)?.optString("name").orEmpty()
        if (name.isNotEmpty() && !out.contains(name)) out.add(name)
    }
    return out
}

private fun isFridayToday(): Boolean =
    Calendar.getInstance().get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY

// ============================================================
// LANGUAGE PICKER
// ============================================================

@Composable
private fun DuaLanguagePicker(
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
            text = strings.t("dua_translation_lang"),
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



private fun duaReferenceItems(
    dua: CompleteDua,
    onOpenQuranReference: (Int, Int) -> Unit,
    onOpenHadithReference: (String) -> Unit
): List<ReferenceChipItem> {
    if (dua.sources.isNotEmpty()) return dua.sources.mapIndexedNotNull { index, source ->
        val label = source.display?.takeIf(String::isNotBlank)
            ?: source.id?.takeIf(String::isNotBlank)
            ?: if (source.type == "quran" && source.surah != null && source.ayah != null)
                "The Holy Quran ${source.surah}:${source.ayah}" else null
        label?.let {
            ReferenceChipItem("${source.type}:$index:${source.id.orEmpty()}", it, when (source.type) {
                "quran" -> if (source.surah != null && source.ayah != null)
                    ({ onOpenQuranReference(source.surah, source.ayah) }) else null
                "hadith" -> source.id?.takeIf(String::isNotBlank)?.let { id -> ({ onOpenHadithReference(id) }) }
                else -> null
            })
        }
    }
    val label = dua.reference_display?.takeIf(String::isNotBlank)
        ?: dua.translatedReference.takeIf(String::isNotBlank)
        ?: dua.reference.takeIf(String::isNotBlank) ?: return emptyList()
    val quran = parseQuranReference(label) ?: parseQuranReference(dua.reference)
    val hadith = parseHadithReference(label) ?: parseHadithReference(dua.reference)
    return listOf(ReferenceChipItem("fallback:$label", label, when {
        quran != null -> ({ onOpenQuranReference(quran.first, quran.second) })
        hadith != null -> ({ onOpenHadithReference(hadith) })
        else -> null
    }))
}
private fun parseQuranReference(reference: String): Pair<Int, Int>? {
    val match = Regex("""(?<!\d)(\d{1,3})\s*[:：]\s*(\d{1,3})(?!\d)""").find(reference) ?: return null
    val surah = match.groupValues[1].toIntOrNull() ?: return null
    val ayah = match.groupValues[2].toIntOrNull() ?: return null
    return if (surah in 1..114 && ayah > 0) surah to ayah else null
}

private fun parseHadithReference(reference: String): String? {
    val normalized = reference.trim()
    val collections = listOf(
        Regex("""(?i)\b(?:sahih\s+)?al[- ]?bukhari\b|\bbukhari\b""") to "bukhari",
        Regex("""(?i)\b(?:sahih\s+)?muslim\b""") to "muslim",
        Regex("""(?i)\b(?:sunan\s+)?abi?\s+dawud\b|\babu\s+dawud\b""") to "abudawud",
        Regex("""(?i)\b(?:jami.?|sunan)?\s*at[- ]?tirmidhi\b|\btirmidhi\b""") to "tirmidhi",
        Regex("""(?i)\b(?:sunan\s+)?an[- ]?nasa.?i\b|\bnasa.?i\b""") to "nasai",
        Regex("""(?i)\b(?:sunan\s+)?ibn\s+majah\b""") to "ibnmajah",
        Regex("""(?i)\bmalik(?:'s)?\s+muwatta\b|\bmuwatta\b""") to "malik",
        Regex("""(?i)\bmusnad\s+ahmad\b""") to "ahmad"
    )
    val collection = collections.firstOrNull { it.first.containsMatchIn(normalized) } ?: return null
    val number = Regex("""(?<!\d)(\d{1,6})(?!\d)""").findAll(normalized).lastOrNull()
        ?.groupValues?.get(1) ?: return null
    return "${collection.second}:$number"
}
