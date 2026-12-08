package com.siratcompanion.android.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.core.Breakpoints
import com.siratcompanion.android.core.currentBreakpoint
import com.siratcompanion.android.ui.theme.LocalThemeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val QURAN_LICENSES_PATH = "legal/licenses/quran_licenses.json"
private const val HADITH_LICENSES_PATH = "legal/licenses/hadith_licenses.json"

private data class LicenseItem(
    val name: String,
    val source: String,
    val sourceUrl: String?,
    val license: String,
    val licenseUrl: String?,
    val termsUrl: String?,
    val attribution: String?
)

private data class LicenseSection(
    val id: String,
    val items: List<LicenseItem>
)

private data class LicenseFile(
    val datasetVersion: String,
    val sections: List<LicenseSection>
)

private data class LicensesUiState(
    val sections: List<LicenseSection> = emptyList(),
    val versionLabel: String = "",
    val error: String? = null
)

@Composable
fun LicensesScreen(modifier: Modifier = Modifier) {
    val colors = LocalThemeColors.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val breakpoint = currentBreakpoint()

    var loading by remember { mutableStateOf(true) }
    var state by remember { mutableStateOf(LicensesUiState()) }

    LaunchedEffect(Unit) {
        loading = true
        state = withContext(Dispatchers.IO) {
            loadLicenses(context)
        }
        loading = false
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
            .verticalScroll(rememberScrollState())
            .widthIn(max = Breakpoints.maxContentWidth(breakpoint).dp)
            .padding(
                horizontal = if (Breakpoints.isTablet(breakpoint)) 28.dp else 16.dp,
                vertical = 16.dp
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Open-source components and Islamic content sources used by Sirat Companion.",
            color = colors.textMuted,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            modifier = Modifier.fillMaxWidth()
        )

        if (state.versionLabel.isNotBlank()) {
            Text(
                text = state.versionLabel,
                color = colors.accentGold,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.fillMaxWidth()
            )
        }

        when {
            loading -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 32.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = colors.accentGold)
                }
            }

            state.error != null -> {
                Text(
                    text = state.error ?: "Failed to load license information.",
                    color = colors.statusExpress,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp)
                )
            }

            state.sections.isEmpty() -> {
                Text(
                    text = "No license information available.",
                    color = colors.textMuted,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp)
                )
            }

            else -> {
                state.sections.forEach { section ->
                    LicenseSectionCard(
                        section = section,
                        openUrl = { url ->
                            runCatching { uriHandler.openUri(url) }
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun LicenseSectionCard(
    section: LicenseSection,
    openUrl: (String) -> Unit
) {
    val colors = LocalThemeColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.cardDark, RoundedCornerShape(24.dp))
            .border(1.dp, colors.borderSoft, RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = sectionTitle(section.id),
            color = colors.accentGold,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            modifier = Modifier.fillMaxWidth()
        )

        section.items.forEach { item ->
            LicenseItemCard(item = item, openUrl = openUrl)
        }
    }
}

@Composable
private fun LicenseItemCard(
    item: LicenseItem,
    openUrl: (String) -> Unit
) {
    val colors = LocalThemeColors.current
    val link = item.licenseUrl ?: item.termsUrl ?: item.sourceUrl

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.tintSubtle, RoundedCornerShape(14.dp))
            .border(1.dp, colors.borderSoft, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = item.name,
            color = colors.textWhite,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth()
        )

        LicenseField(label = "Source", value = item.source)
        LicenseField(label = "License", value = item.license, accent = true)

        item.attribution
            ?.takeIf { it.isNotBlank() }
            ?.let { attribution ->
                Text(
                    text = attribution,
                    color = colors.textMuted,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    fontStyle = FontStyle.Italic,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                )
            }

        link
            ?.takeIf { it.isNotBlank() }
            ?.let { url ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openUrl(url) }
                        .padding(top = 4.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "◉",
                        color = colors.accentGold,
                        fontSize = 10.sp
                    )
                    Text(
                        text = url,
                        color = colors.accentGold,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 6.dp)
                    )
                }
            }
    }
}

@Composable
private fun LicenseField(
    label: String,
    value: String,
    accent: Boolean = false
) {
    val colors = LocalThemeColors.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = "$label:",
            color = colors.textMuted,
            fontSize = 11.sp
        )
        Text(
            text = value,
            color = if (accent) colors.accentGold else colors.textLight,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun loadLicenses(context: Context): LicensesUiState = runCatching {
    val quran = readLicenseFile(context, QURAN_LICENSES_PATH)
    val hadith = readLicenseFile(context, HADITH_LICENSES_PATH)

    LicensesUiState(
        sections = quran.sections + hadith.sections,
        versionLabel = "Dataset versions: Quran v${quran.datasetVersion}, Hadith v${hadith.datasetVersion}"
    )
}.getOrElse { error ->
    LicensesUiState(
        error = error.message ?: "Failed to load license information."
    )
}

private fun readLicenseFile(context: Context, path: String): LicenseFile {
    val root = context.assets
        .open(path)
        .bufferedReader(Charsets.UTF_8)
        .use { reader -> JSONObject(reader.readText()) }

    val sectionsArray = root.optJSONArray("sections")
    val sections = buildList {
        if (sectionsArray != null) {
            for (sectionIndex in 0 until sectionsArray.length()) {
                val sectionObject = sectionsArray.getJSONObject(sectionIndex)
                val itemsArray = sectionObject.optJSONArray("items")

                val items = buildList {
                    if (itemsArray != null) {
                        for (itemIndex in 0 until itemsArray.length()) {
                            val itemObject = itemsArray.getJSONObject(itemIndex)
                            add(
                                LicenseItem(
                                    name = itemObject.optString(
                                        "name",
                                        itemObject.optString("language", "License")
                                    ),
                                    source = itemObject.optString("source", "Not specified"),
                                    sourceUrl = itemObject.optionalString("sourceUrl"),
                                    license = itemObject.optString("license", "Not specified"),
                                    licenseUrl = itemObject.optionalString("licenseUrl"),
                                    termsUrl = itemObject.optionalString("termsUrl"),
                                    attribution = itemObject.optionalString("attribution")
                                )
                            )
                        }
                    }
                }

                add(
                    LicenseSection(
                        id = sectionObject.optString("id", "licenses"),
                        items = items
                    )
                )
            }
        }
    }

    return LicenseFile(
        datasetVersion = root.optString("datasetVersion", "1.0"),
        sections = sections
    )
}

private fun JSONObject.optionalString(key: String): String? =
    optString(key).takeIf { it.isNotBlank() }

private fun sectionTitle(id: String): String =
    id.replace('_', ' ')
        .trim()
        .split(' ')
        .filter { it.isNotBlank() }
        .joinToString(" ") { word ->
            word.replaceFirstChar { character ->
                if (character.isLowerCase()) character.titlecase() else character.toString()
            }
        }
