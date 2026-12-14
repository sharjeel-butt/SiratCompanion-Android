package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.siratcompanion.android.ui.components.ReferenceChipItem
import com.siratcompanion.android.ui.components.ReferenceChips
import com.siratcompanion.android.duas.CompleteDua
import com.siratcompanion.android.duas.DuaService
import com.siratcompanion.android.i18n.ContentLanguages
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.quran.QuranContentCoordinator
import com.siratcompanion.android.quran.QuranGraphService
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.TypographyHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun QuranCollectionScreen(
    collectionId: String,
    isProphet: Boolean = false,
    modifier: Modifier = Modifier,
    onOpenQuranReference: (Int, Int) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val colors = LocalThemeColors.current
    val language = strings.languageTag
    val duaLanguage = ContentLanguages.duaLanguage()
    var loading by remember(collectionId, isProphet, language, duaLanguage) { mutableStateOf(true) }
    var error by remember(collectionId, isProphet, language, duaLanguage) { mutableStateOf<String?>(null) }
    var duas by remember(collectionId, isProphet, language, duaLanguage) { mutableStateOf(emptyList<CompleteDua>()) }

    LaunchedEffect(collectionId, isProphet, language, duaLanguage) {
        loading = true
        error = null
        runCatching {
            QuranContentCoordinator.initialize(context, language)
            val ids = when {
                  isProphet && collectionId == "__all__" ->
                      QuranGraphService.getAllProphets()
                          .flatMap { QuranContentCoordinator.prophetDuas(it.id) }
                          .distinct()
                  isProphet -> QuranContentCoordinator.prophetDuas(collectionId)
                  else -> QuranContentCoordinator.collectionDuas(collectionId)
              }
            val byId = withContext(Dispatchers.IO) {
                DuaService.loadDuas(context, duaLanguage, language).associateBy { it.id }
            }
            ids.mapNotNull(byId::get)
        }.onSuccess { duas = it }
            .onFailure { error = it.message ?: "The Dua collection could not be loaded." }
        loading = false
    }

    when {
        loading -> Column(
            modifier = modifier.fillMaxSize().testTag("quran_collection_loading"),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) { CircularProgressIndicator(color = colors.accentGold) }

        error != null -> Column(
            modifier = modifier.fillMaxSize().padding(24.dp).testTag("quran_collection_error"),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) { Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }

        duas.isEmpty() -> Column(
            modifier = modifier.fillMaxSize().padding(24.dp).testTag("quran_collection_empty"),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) { Text(strings.t("no_duas_found"), color = colors.textMuted, textAlign = TextAlign.Center) }

        else -> LazyColumn(
            modifier = modifier.fillMaxSize().testTag("quran_collection_$collectionId"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(duas, key = { it.id }) { dua -> QuranCollectionDuaCard(dua, onOpenQuranReference) }
        }
    }
}

@Composable
private fun QuranCollectionDuaCard(dua: CompleteDua, onOpenQuranReference: (Int, Int) -> Unit) {
    val colors = LocalThemeColors.current
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("quran_collection_dua_${dua.id}"),
        color = colors.cardDark,
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 0.dp
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(dua.translatedName.ifBlank { dua.id }, color = colors.accentGold, style = MaterialTheme.typography.titleMedium)
            Text(dua.arabic, modifier = Modifier.fillMaxWidth(), color = colors.textWhite, textAlign = TextAlign.End, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = TypographyHelper.getPreferredArabicFont()))
            dua.transliteration?.takeIf(String::isNotBlank)?.let { Text(it, color = colors.textMuted, style = MaterialTheme.typography.bodyMedium) }
            dua.translatedText.takeIf(String::isNotBlank)?.let { Text(it, color = colors.textWhite, style = MaterialTheme.typography.bodyLarge) }
            ReferenceChips(
                items = collectionReferenceItems(dua, onOpenQuranReference),
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}



private fun collectionReferenceItems(
    dua: CompleteDua,
    onOpenQuranReference: (Int, Int) -> Unit
): List<ReferenceChipItem> {
    if (dua.sources.isNotEmpty()) return dua.sources.mapIndexedNotNull { index, source ->
        val label = source.display?.takeIf(String::isNotBlank)
            ?: source.id?.takeIf(String::isNotBlank)
            ?: if (source.type == "quran" && source.surah != null && source.ayah != null)
                "The Holy Quran ${source.surah}:${source.ayah}" else null
        label?.let {
            ReferenceChipItem("${source.type}:$index:${source.id.orEmpty()}", it,
                if (source.type == "quran" && source.surah != null && source.ayah != null)
                    ({ onOpenQuranReference(source.surah, source.ayah) }) else null)
        }
    }
    val label = dua.reference_display?.takeIf(String::isNotBlank)
        ?: dua.translatedReference.takeIf(String::isNotBlank)
        ?: dua.reference.takeIf(String::isNotBlank) ?: return emptyList()
    val quran = parseCollectionQuranReference(label) ?: parseCollectionQuranReference(dua.reference)
    return listOf(ReferenceChipItem("fallback:$label", label,
        quran?.let { ({ onOpenQuranReference(it.first, it.second) }) }))
}
private fun parseCollectionQuranReference(reference: String): Pair<Int, Int>? {
    val match = Regex("""(?<!\d)(\d{1,3})\s*[:：]\s*(\d{1,3})(?!\d)""").find(reference) ?: return null
    val surah = match.groupValues[1].toIntOrNull() ?: return null
    val ayah = match.groupValues[2].toIntOrNull() ?: return null
    return if (surah in 1..114 && ayah > 0) surah to ayah else null
}
