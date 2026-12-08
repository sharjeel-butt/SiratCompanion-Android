package com.siratcompanion.android.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.hadith.BilingualHadith
import com.siratcompanion.android.hadith.HadithDbHelper
import com.siratcompanion.android.hadith.HadithSearchService
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.ui.theme.LocalThemeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One collection's hadith list, ported from `pages/HadithBrowsePage.ets`.
 *
 * ## Paging
 *
 * The rows come from `hadith.db` — the translation overlay for the active
 * content language — through
 * [HadithDbHelper.getByCollection] with an explicit `limit`/`offset`
 * ([PAGE_SIZE] rows per call). The list is a [LazyColumn]: a page is appended
 * when the reader reaches the end, and the footer offers `load_more` as an
 * explicit action too (the source's "Load More" button). Nothing is ever
 * composed eagerly inside a scrolling `Column`.
 *
 * Each page is joined row by row through [HadithDbHelper.getBilingualById],
 * which is what brings the canonical Arabic matn from `core.db` together with
 * the overlay text. That helper leaves the canonical `ar` overlay open, and
 * [HadithDbHelper.getByCollection] pages whichever overlay is open, so every page
 * is prefixed with an explicit `openDatabase(translationLanguage)` — without it
 * page 2 would be read from the Arabic overlay (the source has that ordering
 * hazard because `getBilingualById` is called between pages).
 *
 * ## Language switching
 *
 * [rememberHadithTranslationLanguage] makes the content language reactive. When
 * it changes (or the UI language does), the screen rebuilds the pages it had
 * already loaded instead of falling back to page 1, restores the reader's
 * first visible row with `scrollToItem`, and keeps the search query. That is the
 * "reload without losing position where practical" requirement: the row index is
 * preserved, and because ids are stable across overlays the reader lands on the
 * same hadith.
 *
 * ## Filtering
 *
 * The field filters the pages already in memory (the source's `applyFilter`),
 * which keeps the paging guarantees intact; auto-paging pauses while a query is
 * active, exactly as the source disables "Load More" while searching.
 */
@Composable
fun HadithBrowseScreen(
    collectionId: String,
    onOpenHadith: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val uiLanguage = strings.languageTag
    val translationLanguage = rememberHadithTranslationLanguage(uiLanguage)
    val browseType = if (collectionId.startsWith("context:")) "context" else if (collectionId.startsWith("topic:")) "topic" else "book"
    val browseId = collectionId.substringAfter(':', collectionId)

    val listState = rememberLazyListState()

    var hadiths by remember { mutableStateOf<List<BilingualHadith>>(emptyList()) }
    var total by remember { mutableIntStateOf(0) }
    var pagesLoaded by remember { mutableIntStateOf(0) }
    var exhausted by remember { mutableStateOf(false) }
    var loadingFirstPage by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var failedKey by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var reloadToken by remember { mutableIntStateOf(0) }
    var loadMoreRequests by remember { mutableIntStateOf(0) }

    val title = remember(collectionId, uiLanguage) {
        if (browseType == "book") localizedCollectionLabel(browseId, uiLanguage) else contentBrowseTitle(browseType, browseId, uiLanguage)
    }

    // Full load: first composition, language switch, retry. Re-reads as many
    // pages as were already loaded so the reader keeps their place.
    LaunchedEffect(collectionId, translationLanguage, uiLanguage, reloadToken) {
        val savedIndex = listState.firstVisibleItemIndex
        val pagesToRestore = pagesLoaded.coerceAtLeast(1)

        loadingFirstPage = hadiths.isEmpty()
        loadingMore = false
        exhausted = false
        failedKey = null

        val opened = HadithSearchService.setLanguage(context, translationLanguage, uiLanguage)
        if (!opened) {
            hadiths = emptyList()
            pagesLoaded = 0
            exhausted = true
            loadingFirstPage = false
            failedKey = "translation_unavailable"
            return@LaunchedEffect
        }

        total = withContext(Dispatchers.IO) {
            if (browseType == "book") HadithDbHelper.getCollectionCount(browseId).toInt() else HadithSearchService.getBrowseRefs(context, browseType, browseId).size
        }

        var done = false
        val rebuilt = ArrayList<BilingualHadith>()
        for (page in 0 until pagesToRestore) {
            val batch = loadPage(
                context = context,
                browseType = browseType,
                browseId = browseId,
                translationLanguage = translationLanguage,
                uiLanguage = uiLanguage,
                offset = page * PAGE_SIZE
            )
            rebuilt.addAll(batch)
            if (batch.size < PAGE_SIZE) {
                done = true
                break
            }
        }

        hadiths = rebuilt
        pagesLoaded = (rebuilt.size + PAGE_SIZE - 1) / PAGE_SIZE
        exhausted = done || rebuilt.isEmpty()
        loadingFirstPage = false

        if (savedIndex > 0 && rebuilt.isNotEmpty()) {
            listState.scrollToItem(savedIndex.coerceAtMost(rebuilt.lastIndex))
        }
    }

    // True once the reader is within two rows of the end.
    val atEnd by remember {
        derivedStateOf {
            if (hadiths.isEmpty()) return@derivedStateOf false
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
                ?: return@derivedStateOf false
            lastVisible >= hadiths.lastIndex - 2
        }
    }

    // One page per pass: reached the end, or the footer button was tapped.
    LaunchedEffect(atEnd, pagesLoaded, loadMoreRequests, translationLanguage, uiLanguage) {
        val wantsNext = atEnd || loadMoreRequests > pagesLoaded
        if (!wantsNext) return@LaunchedEffect
        if (loadingFirstPage || loadingMore || exhausted || query.isNotBlank()) return@LaunchedEffect

        loadingMore = true
        val batch = loadPage(
            context = context,
            browseType = browseType,
            browseId = browseId,
            translationLanguage = translationLanguage,
            uiLanguage = uiLanguage,
            offset = pagesLoaded * PAGE_SIZE
        )
        if (batch.isEmpty()) {
            exhausted = true
        } else {
            hadiths = hadiths + batch
            pagesLoaded += 1
            if (batch.size < PAGE_SIZE) exhausted = true
        }
        loadingMore = false
    }

    val visible = remember(hadiths, query) {
        if (query.isBlank()) {
            hadiths
        } else {
            hadiths.filter { hadith ->
                hadith.arabic_text.contains(query, ignoreCase = true) ||
                    hadith.translated_text.contains(query, ignoreCase = true) ||
                    hadith.section.contains(query, ignoreCase = true) ||
                    hadith.hadith_number.contains(query, ignoreCase = true)
            }
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (total > 0) "$title ($total)" else title,
                    color = colors.textWhite,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            HadithSearchField(query = query, onQueryChange = { query = it })
        }

        val errorKey = failedKey
        when {
            loadingFirstPage -> HadithLoadingState(strings.t("loading_location"))

            errorKey != null -> HadithErrorState(
                messageKey = errorKey,
                onRetry = { reloadToken += 1 }
            )

            visible.isEmpty() -> HadithEmptyState("hadith_no_results")

            else -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(
                    items = visible,
                    key = { hadith -> "${hadith.id}-${hadith.translated_language}" }
                ) { hadith ->
                    HadithSummaryCard(
                        hadith = hadith,
                        uiLanguage = uiLanguage,
                        onClick = { onOpenHadith(hadith.id) }
                    )
                }
                item(key = "footer") {
                    when {
                        loadingMore -> Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = colors.accentGold,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        !exhausted && query.isBlank() -> TextButton(
                            onClick = { loadMoreRequests += 1 },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(strings.t("load_more"), color = colors.accentGold, fontSize = 14.sp)
                        }

                        else -> Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

/** Rows fetched per `getByCollection` call — the source's `PAGE_SIZE`. */
private const val PAGE_SIZE = 50

/**
 * One page of the active overlay, joined with the canonical Arabic text.
 *
 * Every returned row is a full [BilingualHadith]: `core.db` supplies
 * `arabic_text`, the overlay supplies `translated_text`, and the localized
 * collection label comes from the resource catalogue through the `localize`
 * lambda inside [loadBilingual].
 */
private suspend fun loadPage(
    context: Context,
    browseType: String,
    browseId: String,
    translationLanguage: String,
    uiLanguage: String,
    offset: Int
): List<BilingualHadith> = withContext(Dispatchers.IO) {
    HadithDbHelper.openDatabase(context, translationLanguage)
    if (browseType == "book") {
        val records = HadithDbHelper.getByCollection(browseId, PAGE_SIZE, offset)
        val out = ArrayList<BilingualHadith>(records.size)
        for (record in records) {
            loadBilingual(context, record.hadith_id, translationLanguage, uiLanguage)?.let(out::add)
        }
        out
    } else {
        val refs = HadithSearchService.getBrowseRefs(context, browseType, browseId).drop(offset).take(PAGE_SIZE)
        val out = ArrayList<BilingualHadith>(refs.size)
        for (ref in refs) {
            val joined = loadBilingual(context, ref.id, translationLanguage, uiLanguage) ?: continue
            out.add(joined.copy(
                section = HadithDbHelper.translateSection(ref.section.orEmpty(), uiLanguage),
                life_contexts = ref.life_contexts,
                topics = ref.topics
            ))
        }
        out
    }
}

private fun contentBrowseTitle(type: String, id: String, language: String): String {
    val key = "${type}_$id"
    val localized = com.siratcompanion.android.i18n.L.get(key, language)
    return if (localized != key) localized else HadithSearchService.translate(key, language)
}
