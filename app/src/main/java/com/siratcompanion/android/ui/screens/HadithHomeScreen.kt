package com.siratcompanion.android.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.hadith.BilingualHadith
import com.siratcompanion.android.hadith.HadithDbHelper
import com.siratcompanion.android.hadith.Catalog
import com.siratcompanion.android.hadith.HadithRef
import com.siratcompanion.android.hadith.HadithSearchService
import com.siratcompanion.android.i18n.L
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.Theme
import com.siratcompanion.android.ui.theme.ThemeColors
import com.siratcompanion.android.ui.theme.TypographyHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.random.Random

/**
 * Hadith section home, ported from `pages/HadithHomePage.ets`.
 *
 * Content, top to bottom:
 *  * a search field over the whole platform (`hadith_search_hint`),
 *  * the seven shipped collections as chips (`hadith_books` + `collection_*`),
 *  * either the search results or the curated featured hadiths.
 *
 * ## The two-database join
 *
 * No hadith text is stored in `core.db` beyond Arabic. A card is produced by
 * [HadithDbHelper.getBilingualById], which reads the canonical Arabic row from
 * `core.db`'s `ar` overlay and the reader's text from
 * `database/<hadith id language>/hadith.db` — the overlay selected by
 * [rememberHadithTranslationLanguage] — then labels the collection through the
 * `localize` lambda (this port passes `L.get`, so the label is a real resource
 * string). [HadithSearchService.setLanguage] opens that overlay *and* warms the
 * UI dictionary used by [HadithSearchService.translate], so it runs before any
 * row is read.
 *
 * ## Search
 *
 * [HadithSearchService.search] routes the query onto the bundled context/topic
 * keyword maps and returns references; each reference is then joined through
 * [HadithDbHelper.getBilingualById]. When routing finds nothing — a query that
 * matches no keyword list, e.g. a narrator's name — the source falls back to a
 * plain `LIKE` over the overlay's text column; [searchByText] is used the same
 * way here. Keystrokes are debounced (the source searched on every change).
 *
 * ## Shared UI
 *
 * This file also owns the small composables the other two hadith screens reuse
 * ([HadithSearchField], [HadithSummaryCard], [HadithErrorState],
 * [HadithEmptyState], [HadithLoadingState]) and [localizedCollectionLabel], so
 * the section renders consistently without a fourth file.
 */
@Composable
fun HadithHomeScreen(
    onOpenCollection: (String) -> Unit,
    onOpenHadith: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val uiLanguage = strings.languageTag
    val translationLanguage = rememberHadithTranslationLanguage(uiLanguage)

    var query by rememberSaveable { mutableStateOf("") }
    var featured by remember { mutableStateOf<List<BilingualHadith>>(emptyList()) }
    var featuredErrorKey by remember { mutableStateOf<String?>(null) }
    var featuredLoading by remember { mutableStateOf(true) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var catalog by remember { mutableStateOf<Catalog?>(null) }

    var results by remember { mutableStateOf<List<BilingualHadith>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }

    // Featured feed: first composition, language switch, and the retry button.
    LaunchedEffect(translationLanguage, uiLanguage, reloadToken) {
        featuredLoading = true
        featuredErrorKey = null
        val opened = HadithSearchService.setLanguage(context, translationLanguage, uiLanguage)
        if (!opened) {
            featured = emptyList()
            featuredErrorKey = "translation_unavailable"
            featuredLoading = false
            return@LaunchedEffect
        }
        catalog = runCatching { HadithSearchService.getCatalog(context) }.getOrNull()
        val loaded = withContext(Dispatchers.IO) {
            loadFeatured(context, translationLanguage, uiLanguage)
        }
        featured = loaded
        if (loaded.isEmpty()) featuredErrorKey = "hadith_no_results"
        featuredLoading = false
    }

    // Search: debounced, and re-run when either language changes so a switch
    // never leaves untranslated rows on screen.
    LaunchedEffect(query, translationLanguage, uiLanguage) {
        if (query.isBlank()) {
            results = emptyList()
            hasSearched = false
            searching = false
            return@LaunchedEffect
        }
        searching = true
        hasSearched = false
        delay(SEARCH_DEBOUNCE_MS)
        val found = withContext(Dispatchers.IO) {
            searchHadith(context, query.trim(), translationLanguage, uiLanguage)
        }
        results = found
        hasSearched = true
        searching = false
    }

    Column(
        modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = strings.t("hadith_title_desc"),
                color = colors.textMuted,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(10.dp))
            HadithSearchField(query = query, onQueryChange = { query = it })
        }

        val showSearchState = query.isNotBlank()
        when {
            showSearchState && searching -> HadithLoadingState(strings.t("hadith_searching"))

            showSearchState && hasSearched && results.isEmpty() ->
                HadithEmptyState("hadith_no_results")

            !showSearchState && featuredLoading ->
                HadithLoadingState(strings.t("loading_location"))

            !showSearchState && featuredErrorKey != null ->
                HadithErrorState(
                    messageKey = featuredErrorKey ?: "hadith_no_results",
                    onRetry = { reloadToken += 1 }
                )

            else -> LazyColumn(
                state = rememberLazyListState(),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!showSearchState) {
                    item(key = "collections") {
                        CollectionsSection(catalog = catalog, uiLanguage = uiLanguage, onOpenCollection = onOpenCollection)
                    }
                }
                item(key = "header") {
                    Text(
                        text = strings.t(
                            if (showSearchState) "hadith_search_results" else "hadith_featured"
                        ),
                        color = colors.textWhite,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(
                    items = if (showSearchState) results else featured,
                    key = { hadith -> "${hadith.id}-${hadith.translated_language}" }
                ) { hadith ->
                    HadithSummaryCard(
                        hadith = hadith,
                        uiLanguage = uiLanguage,
                        onClick = { onOpenHadith(hadith.id) }
                    )
                }
                item(key = "tail") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

/** The seven collections the bundle ships, in the source's display order. */
private val HADITH_COLLECTIONS = listOf(
    "bukhari", "muslim", "abudawud", "tirmidhi", "nasai", "ibnmajah", "malik"
)

/** The source shuffles the curated list and renders at most this many cards. */
private const val FEATURED_LIMIT = 30

/** The source's `searchByText` fallback cap. */
private const val SEARCH_FALLBACK_LIMIT = 50

/** Keystroke debounce; the source searched on every change. */
private const val SEARCH_DEBOUNCE_MS = 300L

private const val TAG = "HadithHomeScreen"

// ============================================================
// DATA
// ============================================================

/**
 * The curated featured list, joined through the bilingual helper and shuffled,
 * with the page's own "overlay is empty" fallback.
 */
private suspend fun loadFeatured(
    context: Context,
    translationLanguage: String,
    uiLanguage: String
): List<BilingualHadith> {
    val refs: MutableList<HadithRef> = runCatching {
        HadithSearchService.getFeatured(context).toMutableList()
    }.getOrElse {
        AppLogger.warn(TAG, "featured load failed: ${it.message}")
        mutableListOf()
    }

    // Same Fisher-Yates shuffle as the page, so the feed varies per visit.
    for (index in refs.indices.reversed()) {
        val swap = Random.nextInt(index + 1)
        val tmp = refs[index]
        refs[index] = refs[swap]
        refs[swap] = tmp
    }

    val out = ArrayList<BilingualHadith>(FEATURED_LIMIT)
    for (index in 0 until minOf(refs.size, FEATURED_LIMIT)) {
        val ref = refs[index]
        val record = loadBilingual(context, ref.id, translationLanguage, uiLanguage) ?: continue
        out.add(
            record.copy(
                section = HadithDbHelper.translateSection(ref.section.orEmpty(), uiLanguage),
                life_contexts = ref.life_contexts,
                topics = ref.topics
            )
        )
    }

    if (out.isNotEmpty()) return out

    // Fallback: the first rows of the active overlay, exactly like the page.
    HadithDbHelper.openDatabase(context, translationLanguage)
    for (row in HadithDbHelper.getAnyFeatured(FEATURED_LIMIT)) {
        val record = loadBilingual(context, row.hadith_id, translationLanguage, uiLanguage) ?: continue
        out.add(record)
    }
    return out
}

/** Routed keyword search, then the overlay text fallback. */
private suspend fun searchHadith(
    context: Context,
    query: String,
    translationLanguage: String,
    uiLanguage: String
): List<BilingualHadith> {
    val out = ArrayList<BilingualHadith>()
    val refs = runCatching { HadithSearchService.search(context, query) }.getOrElse {
        AppLogger.warn(TAG, "routed search failed: ${it.message}")
        emptyList()
    }
    for (ref in refs) {
        val record = loadBilingual(context, ref.id, translationLanguage, uiLanguage) ?: continue
        out.add(
            record.copy(
                section = HadithDbHelper.translateSection(ref.section.orEmpty(), uiLanguage),
                life_contexts = ref.life_contexts,
                topics = ref.topics
            )
        )
    }
    if (out.isNotEmpty()) return out

    // Fallback: the active overlay has no routed match for this query.
    HadithDbHelper.openDatabase(context, translationLanguage)
    val fallback = runCatching {
        HadithDbHelper.searchByText(query, SEARCH_FALLBACK_LIMIT)
    }.getOrElse {
        AppLogger.warn(TAG, "text search failed: ${it.message}")
        emptyList()
    }
    for (row in fallback) {
        out.add(
            BilingualHadith(
                id = row.hadith_id,
                collection = localizedCollectionLabel(row.collection, uiLanguage),
                section = "",
                section_localized = "",
                hadith_number = row.hadith_number,
                arabic_text = "",
                translated_text = row.text,
                translated_language = translationLanguage
            )
        )
    }
    return out
}

/** One hadith joined across the canonical `ar` overlay and the active overlay. */
internal suspend fun loadBilingual(
    context: Context,
    hadithId: String,
    translationLanguage: String,
    uiLanguage: String
): BilingualHadith? = HadithDbHelper.getBilingualById(
    context,
    hadithId,
    translationLanguage,
    uiLanguage
) { key, lang -> L.get(key, lang) }

/**
 * A collection code from a database row (which may carry a language prefix such
 * as `urd-bukh:1`) turned into a localised label.
 *
 * Chain: `collection_<code>` resource -> bundled content catalogue
 * ([HadithSearchService.translate]) -> the capitalised code. That is the source's
 * `translated != locKey ? translated : capitalise(rawCol)` fallback, with the
 * content catalogue kept in between because the seven `collection_*` keys live in
 * both tables.
 */
internal fun localizedCollectionLabel(rawCollection: String, uiLanguage: String): String {
    var base = rawCollection.lowercase(Locale.ROOT)
    if (base.contains('-')) {
        base = base.substring(base.indexOf('-') + 1)
    }
    if (base.isBlank()) return rawCollection

    val key = "collection_$base"
    val localized = L.get(key, uiLanguage)
    if (localized != key) return localized

    val contentLabel = HadithSearchService.translate(key, uiLanguage)
    if (contentLabel != key) return contentLabel

    return base.replaceFirstChar { char ->
        if (char.isLowerCase()) char.titlecase(Locale.ROOT) else char.toString()
    }
}

// ============================================================
// SHARED COMPOSABLES
// ============================================================

/** The section's search field, shared by the home and browse screens. */
@Composable
internal fun HadithSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current

    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = LocalTextStyle.current.copy(fontSize = 15.sp, color = colors.textWhite),
        placeholder = {
            Text(
                text = strings.t("hadith_search_hint"),
                color = colors.textMuted,
                fontSize = 15.sp
            )
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = strings.t("close"),
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else {
            null
        },
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            cursorColor = colors.accentGold,
            focusedBorderColor = colors.accentGold,
            unfocusedBorderColor = colors.borderSoft,
            focusedContainerColor = colors.cardDark,
            unfocusedContainerColor = colors.cardDark
        )
    )
}

/** One hadith card: collection, number, Arabic matn, reader-language text. */
@Composable
internal fun HadithSummaryCard(
    hadith: BilingualHadith,
    uiLanguage: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val shape = RoundedCornerShape(Theme.radiusLarge.dp)
    val hasArabic = hadith.arabic_text.isNotBlank()

    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, shape)
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = hadith.collection,
                color = colors.accentGold,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "#${hadith.hadith_number}",
                color = colors.textMuted,
                fontSize = 11.sp
            )
        }
        Spacer(Modifier.height(8.dp))

        if (hasArabic) {
            Text(
                text = hadith.arabic_text,
                style = LocalTextStyle.current.copy(textDirection = TextDirection.Rtl),
                color = colors.textWhite,
                fontSize = 22.sp,
                fontFamily = TypographyHelper.getPreferredArabicFont(),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }

        val translation = hadith.translated_text
        if (translation.isNotBlank()) {
            if (hasArabic) {
                if (uiLanguage != "ar") {
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.borderSoft))
                    Spacer(Modifier.height(10.dp))
                }
            } else {
                Spacer(Modifier.height(4.dp))
            }
            // The Arabic-less case is a text-search fallback row: the reader's
            // language *is* the only text, so it is shown as the body.
            if (!hasArabic || uiLanguage != "ar") {
                Text(
                    text = translation,
                    color = if (hasArabic) colors.textMuted else colors.textWhite,
                    fontSize = if (hasArabic) 14.sp else 16.sp,
                    maxLines = if (hasArabic) 2 else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** A whole-panel loading indicator with the caller's label underneath. */
@Composable
internal fun HadithLoadingState(message: String, modifier: Modifier = Modifier) {
    val colors = LocalThemeColors.current
    Column(
        modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(color = colors.accentGold)
        Spacer(Modifier.height(12.dp))
        Text(
            text = message,
            color = colors.textMuted,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
    }
}

/** "Nothing matched" panel, with the hadith book glyph the pages use. */
@Composable
internal fun HadithEmptyState(messageKey: String, modifier: Modifier = Modifier) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    Column(
        modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_hadith_book),
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(40.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = strings.t(messageKey),
            color = colors.textMuted,
            fontSize = 16.sp,
            textAlign = TextAlign.Center
        )
    }
}

/** Failure panel: the localised reason plus a retry action (`wizard_retry`). */
@Composable
internal fun HadithErrorState(
    messageKey: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    Column(
        modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_warning),
            contentDescription = null,
            tint = colors.statusExpress,
            modifier = Modifier.size(40.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = strings.t(messageKey),
            color = colors.textWhite,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onRetry) {
            Text(strings.t("wizard_retry"), color = colors.accentGold, fontSize = 14.sp)
        }
    }
}

/**
 * The seven collection chips.
 *
 * Context and topic browsing from the source (`hadith_contexts` /
 * `hadith_topics` rows, backed by `contexts/<id>.json` and `topics/<id>.json`)
 * has no route in this port: the wired entry points are
 * `onOpenCollection(collectionId)` and [HadithBrowseScreen], which pages
 * `hadith.db` by collection. Those sections are therefore not rendered rather
 * than linked to a screen that would show nothing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CollectionsSection(
    catalog: Catalog?,
    uiLanguage: String,
    onOpenCollection: (String) -> Unit
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BrowseChipSection(
            title = strings.t("hadith_books"),
            ids = HADITH_COLLECTIONS,
            label = { strings.t("collection_$it") },
            accent = true,
            onClick = { onOpenCollection(it) }
        )
        val contexts = catalog?.contexts.orEmpty()
        if (contexts.isNotEmpty()) {
            BrowseChipSection(
                title = strings.t("hadith_contexts"), ids = contexts,
                label = { contentBrowseLabel("context_$it", uiLanguage) }, accent = false,
                onClick = { onOpenCollection("context:$it") }
            )
        }
        val topics = catalog?.topics.orEmpty()
        if (topics.isNotEmpty()) {
            BrowseChipSection(
                title = strings.t("hadith_topics"), ids = topics,
                label = { contentBrowseLabel("topic_$it", uiLanguage) }, accent = false,
                onClick = { onOpenCollection("topic:$it") }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrowseChipSection(
    title: String,
    ids: List<String>,
    label: (String) -> String,
    accent: Boolean,
    onClick: (String) -> Unit
) {
    val colors = LocalThemeColors.current
    Column {
        Text(title, color = colors.textWhite, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ids.forEach { id ->
                CollectionChip(label(id), colors, accent) { onClick(id) }
            }
        }
    }
}

private fun contentBrowseLabel(key: String, language: String): String {
    val localized = L.get(key, language)
    return if (localized != key) localized else HadithSearchService.translate(key, language)
}

@Composable
private fun CollectionChip(label: String, colors: ThemeColors, accent: Boolean = true, onClick: () -> Unit) {
    Text(
        text = label,
        color = colors.accentGold,
        fontSize = 14.sp,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(colors.tintSubtle)
            .border(1.dp, colors.borderSoft, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}
