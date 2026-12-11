package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.annotation.DrawableRes
import androidx.compose.ui.res.painterResource
import com.siratcompanion.android.R
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.quran.QuranContentCoordinator
import com.siratcompanion.android.quran.QuranGraphService
import com.siratcompanion.android.ui.theme.LocalThemeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun QuranExplorerScreen(
    onOpenCollection: (String) -> Unit,
    onOpenProphet: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val language = strings.languageTag
    val colors = LocalThemeColors.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var collections by remember { mutableStateOf(emptyList<ExplorerRow>()) }
    var prophets by remember { mutableStateOf(emptyList<ExplorerRow>()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(language) {
        loading = true
        loadError = null
        runCatching {
            withContext(Dispatchers.IO) { QuranContentCoordinator.initialize(context, language) }
            collections = QuranGraphService.getAllCollections().map {
                ExplorerRow(it.id, QuranGraphService.getCollectionTitle(it.id), it.duaIds.size)
            }
            prophets = QuranGraphService.getAllProphets().map {
                ExplorerRow(it.id, QuranGraphService.getProphetName(it.id), it.duaIds.size)
            }
        }.onFailure { loadError = it.message ?: "Quran Explorer could not be loaded." }
        loading = false
    }

    Column(modifier.fillMaxSize().testTag("quran_explorer")) {
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth().testTag("quran_explorer_loading"))
        }
        loadError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }
        if (!loading && loadError == null) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FeaturedCard(
                            title = "Rabbana Duas",
                            description = "18 Quranic supplications beginning with Rabbana",
                            iconRes = R.drawable.ic_dua,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenCollection("rabbana") }
                        )

                        FeaturedCard(
                            title = "Prophetic Duas",
                            description = "Supplications made by the Prophets",
                            iconRes = R.drawable.ic_prophetic_dua,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenProphet("__all__") }
                        )
                    }
                }
                item {
                    TabRow(selectedTabIndex = tab, containerColor = colors.cardDark) {
                        Tab(
                            selected = tab == 0,
                            onClick = { tab = 0 },
                            text = { Text("Browse by Topic", fontWeight = if (tab == 0) FontWeight.Bold else FontWeight.Normal) }
                        )
                        Tab(
                            selected = tab == 1,
                            onClick = { tab = 1 },
                            text = { Text("Browse by Prophet", fontWeight = if (tab == 1) FontWeight.Bold else FontWeight.Normal) }
                        )
                    }
                }
                val rows = if (tab == 0) collections else prophets
                items(rows, key = { "${tab}-${it.id}" }) { row ->
                    ExplorerListRow(
                        row = row,
                        onClick = { if (tab == 0) onOpenCollection(row.id) else onOpenProphet(row.id) }
                    )
                }
            }
        }
    }
}

private data class ExplorerRow(val id: String, val title: String, val count: Int)

@Composable
private fun FeaturedCard(
    title: String,
    description: String,
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = LocalThemeColors.current

    Surface(
        modifier = modifier
            .heightIn(min = 132.dp)
            .clickable(onClick = onClick),
        color = colors.cardDark,
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = colors.accentGold,
                modifier = Modifier.size(28.dp)
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = title,
                color = colors.textWhite,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                text = description,
                color = colors.textMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExplorerListRow(row: ExplorerRow, onClick: () -> Unit) {
    val colors = LocalThemeColors.current
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable(onClick = onClick)
            .testTag("quran_explorer_row_${row.id}"),
        color = colors.cardDark,
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 0.dp
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    row.title,
                    color = colors.textWhite,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text("${row.count} Duas", color = colors.textMuted, style = MaterialTheme.typography.bodyMedium)
            }
            Text("›", color = colors.accentGold, style = MaterialTheme.typography.headlineSmall)
        }
    }
}
