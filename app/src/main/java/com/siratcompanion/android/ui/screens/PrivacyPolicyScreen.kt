package com.siratcompanion.android.ui.screens

import android.content.Context
import androidx.compose.foundation.background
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.LayoutDirection.Ltr
import androidx.compose.ui.unit.LayoutDirection.Rtl
import androidx.compose.ui.platform.LocalLayoutDirection
import com.siratcompanion.android.core.Breakpoints
import com.siratcompanion.android.core.currentBreakpoint
import com.siratcompanion.android.ui.theme.LocalThemeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

private const val PRIVACY_ASSET_DIRECTORY = "legal/privacy"
private const val ANDROID_PRIVACY_BASE_URL =
    "https://sharjeel-butt.github.io/SiratCompanion-Android/"

private val supportedPrivacyLanguages = setOf("en", "ar", "ur", "tr", "id", "bn", "zh")

private data class PrivacyPolicyMetadata(
    val title: String,
    val lastUpdated: String,
    val effectiveDate: String,
    val appliesTo: String,
    val fullUrl: String,
    val textDirection: String
)

private data class PrivacyPolicyDocument(
    val metadata: PrivacyPolicyMetadata,
    val body: String,
    val loadedLanguage: String
)

private data class PrivacyPolicyUiState(
    val document: PrivacyPolicyDocument? = null,
    val error: String? = null
)

@Composable
fun PrivacyPolicyScreen(
    languageCode: String = Locale.getDefault().language,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val breakpoint = currentBreakpoint()
    val requestedLanguage = normalizePrivacyLanguage(languageCode)

    var loading by remember(requestedLanguage) { mutableStateOf(true) }
    var state by remember(requestedLanguage) { mutableStateOf(PrivacyPolicyUiState()) }

    LaunchedEffect(requestedLanguage) {
        loading = true
        state = withContext(Dispatchers.IO) {
            loadPrivacyPolicy(context, requestedLanguage)
        }
        loading = false
    }

    val document = state.document
    val direction = when {
        document?.metadata?.textDirection.equals("rtl", ignoreCase = true) -> Rtl
        document?.metadata?.textDirection.equals("ltr", ignoreCase = true) -> Ltr
        requestedLanguage == "ar" || requestedLanguage == "ur" -> Rtl
        else -> Ltr
    }

    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(colors.primaryGreen)
                .verticalScroll(rememberScrollState())
                .widthIn(max = Breakpoints.maxContentWidth(breakpoint).dp)
                .padding(
                    horizontal = if (Breakpoints.isTablet(breakpoint)) 28.dp else 20.dp,
                    vertical = 20.dp
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when {
                loading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 48.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = colors.accentGold)
                    }
                }

                document != null -> {
                    PrivacyMetadataCard(document.metadata)

                    Text(
                        text = document.body.ifBlank {
                            localizedEmptyMessage(document.loadedLanguage)
                        },
                        color = colors.textWhite,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            runCatching {
                                uriHandler.openUri(onlinePrivacyUrl(document.loadedLanguage))
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentGold,
                            contentColor = colors.textOnAccent
                        )
                    ) {
                        Text(
                            text = localizedOnlineLabel(document.loadedLanguage),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                else -> {
                    Text(
                        text = state.error ?: localizedEmptyMessage(requestedLanguage),
                        color = colors.textWhite,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PrivacyMetadataCard(metadata: PrivacyPolicyMetadata) {
    val colors = LocalThemeColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.cardDark, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (metadata.title.isNotBlank()) {
            Text(
                text = metadata.title,
                color = colors.textWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (metadata.lastUpdated.isNotBlank()) {
            MetadataLine("Last updated", metadata.lastUpdated)
        }
        if (metadata.effectiveDate.isNotBlank()) {
            MetadataLine("Effective date", metadata.effectiveDate)
        }
        if (metadata.appliesTo.isNotBlank()) {
            MetadataLine("Applies to", metadata.appliesTo)
        }
    }
}

@Composable
private fun MetadataLine(label: String, value: String) {
    val colors = LocalThemeColors.current
    Text(
        text = "$label: $value",
        color = colors.textMuted,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        modifier = Modifier.fillMaxWidth()
    )
}

private fun loadPrivacyPolicy(
    context: Context,
    requestedLanguage: String
): PrivacyPolicyUiState {
    return runCatching {
        readPrivacyPolicy(context, requestedLanguage)
    }.recoverCatching {
        if (requestedLanguage == "en") throw it
        readPrivacyPolicy(context, "en")
    }.fold(
        onSuccess = { PrivacyPolicyUiState(document = it) },
        onFailure = {
            PrivacyPolicyUiState(
                error = it.message ?: localizedEmptyMessage(requestedLanguage)
            )
        }
    )
}

private fun readPrivacyPolicy(
    context: Context,
    language: String
): PrivacyPolicyDocument {
    val path = "$PRIVACY_ASSET_DIRECTORY/privacy_$language.json"
    val root = context.assets
        .open(path)
        .bufferedReader(Charsets.UTF_8)
        .use { JSONObject(it.readText()) }

    val metadataObject = root.optJSONObject("metadata") ?: JSONObject()
    val metadata = PrivacyPolicyMetadata(
        title = metadataObject.optString("title", "Privacy Policy"),
        lastUpdated = metadataObject.optString("lastUpdated"),
        effectiveDate = metadataObject.optString("effectiveDate"),
        appliesTo = metadataObject.optString("appliesTo"),
        fullUrl = metadataObject.optString("fullUrl"),
        textDirection = metadataObject.optString(
            "textDirection",
            if (language == "ar" || language == "ur") "rtl" else "ltr"
        )
    )

    return PrivacyPolicyDocument(
        metadata = metadata,
        body = root.optString("body"),
        loadedLanguage = language
    )
}

private fun normalizePrivacyLanguage(languageCode: String): String {
    val clean = languageCode
        .lowercase(Locale.ROOT)
        .substringBefore('-')
        .substringBefore('_')
    return clean.takeIf { it in supportedPrivacyLanguages } ?: "en"
}

private fun onlinePrivacyUrl(language: String): String =
    if (language == "en") ANDROID_PRIVACY_BASE_URL
    else "$ANDROID_PRIVACY_BASE_URL$language/"

private fun localizedOnlineLabel(language: String): String = when (language) {
    "ar" -> "عرض سياسة الخصوصية على الإنترنت"
    "ur" -> "آن لائن رازداری کی پالیسی دیکھیں"
    "tr" -> "Gizlilik politikasını çevrimiçi görüntüle"
    "id" -> "Lihat kebijakan privasi secara daring"
    "bn" -> "অনলাইনে গোপনীয়তা নীতি দেখুন"
    "zh" -> "在线查看隐私政策"
    else -> "View privacy policy online"
}

private fun localizedEmptyMessage(language: String): String = when (language) {
    "ar" -> "لا تتوفر سياسة خصوصية دون اتصال."
    "ur" -> "آف لائن رازداری کی پالیسی دستیاب نہیں ہے۔"
    "tr" -> "Çevrimdışı gizlilik politikası mevcut değil."
    "id" -> "Kebijakan privasi luring tidak tersedia."
    "bn" -> "অফলাইন গোপনীয়তা নীতি উপলভ্য নয়।"
    "zh" -> "没有可用的离线隐私政策。"
    else -> "No privacy policy is available offline."
}
