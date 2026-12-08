package com.siratcompanion.android.legal

import android.content.Context
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AssetReader
import com.siratcompanion.android.core.RawPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * The privacy-policy section of the bundled licence/privacy documents.
 *
 * Shape of `metadata` in `privacy/privacy_<lang>.json`:
 * `{ title, lastUpdated, effectiveDate, appliesTo, fullUrl }`.
 */
data class PrivacyPolicyMetadata(
    val title: String,
    val lastUpdated: String,
    val effectiveDate: String,
    val appliesTo: String,
    val fullUrl: String
)

/**
 * Shape of `privacy/privacy_<lang>.json`: `{ metadata, body }` where `body` is
 * the full policy text (Markdown-ish plain text, ~12 KB).
 */
data class PrivacyPolicyDocument(
    val metadata: PrivacyPolicyMetadata,
    val body: String
)

/**
 * Privacy-policy provider, backed by the bundled JSON documents.
 *
 * Ported 1:1 from `legal/PrivacyPolicy.ets` (the page itself is not ported).
 *
 * Content lives in `assets/privacy/privacy_<lang>.json` — one file per locale
 * (`ar, bn, en, id, tr, ur, zh`). Editing the policy is a JSON edit, not a code
 * change.
 *
 * Lifecycle, exactly as documented in the original:
 *
 *  * [preload] — called once at startup with the current language; also warms
 *    English because English is the fallback for every other locale.
 *  * [get] / [getMetadata] — synchronous, cached-only. Return `""` / `null` until
 *    the cache is warm, so callers can render a loading placeholder.
 *  * [load] — async read + parse + cache.
 *
 * Fallback chain: requested locale -> English -> empty document, matching the
 * historical behaviour where id/ur/tr/bn/z h inherited English.
 *
 * ## Localization
 *
 * No localization helper is imported: the policy text itself is the localized
 * artifact, selected by the [lang] parameter. The only English defaults are the
 * metadata placeholders in [emptyMetadata], which mirror the original constants.
 *
 * ## Differences from the HarmonyOS implementation
 *
 * The original de-duplicated concurrent loads with a `Map<String, Promise>`.
 * Kotlin has no promise cache to share, so a [Mutex] serialises loads: the first
 * caller reads the asset, any concurrent caller for the same language then finds
 * it in [cache] and performs no second read. Same observable behaviour, one
 * disk read per locale.
 */
object PrivacyPolicyProvider {

    private const val TAG = "PrivacyPolicyProvider"

    const val BASE_URL = "https://sharjeel-butt.github.io/SiratCompanion-Android/"

    const val LAST_UPDATED = "October 27, 2026"

    const val APPLIES_TO = "3.5.0 and later"

    /** Locales with a bundled translation. */
    private val SUPPORTED = listOf("en", "zh", "ar", "ur", "tr", "bn", "id")

    /**
     * Set by [preload]. The asset layer resolves the application context itself,
     * so this only records "the provider was initialised" — [doLoad] returns an
     * empty document while it is `null`, exactly like the original.
     */
    private var ctx: Context? = null

    private val cache = ConcurrentHashMap<String, PrivacyPolicyDocument>()

    private val mutex = Mutex()

    /** Used only to warm the cache without blocking a caller of [preload]. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ============================================================
    // Public API
    // ============================================================

    /**
     * Warm the cache for [lang] (and English). Fire-and-forget, like the
     * original — failures are logged, never thrown.
     */
    fun preload(ctx: Context, lang: String) {
        this.ctx = ctx
        scope.launch {
            runCatching { load(lang) }.onFailure {
                AppLogger.warn(TAG, "preload($lang) failed: ${it.message}")
            }
        }
        if (lang != "en") {
            scope.launch {
                runCatching { load("en") }.onFailure {
                    AppLogger.warn(TAG, "preload(en) failed: ${it.message}")
                }
            }
        }
    }

    /**
     * The localized policy URL: English at the root, other languages in a
     * sub-directory (e.g. `/ar/`).
     */
    fun getFullUrl(lang: String): String {
        if (lang.isEmpty() || lang == "en" || lang == "system") {
            return BASE_URL
        }
        // Extract the primary language code (e.g. 'zh-CN' -> 'zh').
        val cleanLang = lang.split("-")[0].lowercase()
        return "$BASE_URL$cleanLang/"
    }

    /** Synchronous body accessor; `""` until the cache is warm. */
    fun get(lang: String): String = lookup(lang)?.body ?: ""

    /** Synchronous metadata accessor with the same fallback chain. */
    fun getMetadata(lang: String): PrivacyPolicyMetadata? = lookup(lang)?.metadata

    /**
     * Read, parse and cache one locale.
     *
     * Concurrent calls for the same language share the single asset read.
     */
    suspend fun load(lang: String): PrivacyPolicyDocument = mutex.withLock {
        cache[lang]?.let { return@withLock it }
        val document = doLoad(lang)
        cache[lang] = document
        document
    }

    /** The GitHub Pages URL for a language (switch-based variant of [getFullUrl]). */
    fun getUrlForLanguage(lang: String): String = when (lang) {
        "ar" -> "${BASE_URL}ar/"
        "bn" -> "${BASE_URL}bn/"
        "id" -> "${BASE_URL}id/"
        "tr" -> "${BASE_URL}tr/"
        "ur" -> "${BASE_URL}ur/"
        "zh" -> "${BASE_URL}zh/"
        "en" -> BASE_URL
        else -> BASE_URL
    }

    // ============================================================
    // Internals
    // ============================================================

    private fun lookup(lang: String): PrivacyPolicyDocument? =
        cache[lang] ?: cache["en"]

    private suspend fun doLoad(lang: String): PrivacyPolicyDocument = withContext(Dispatchers.IO) {
        val effective = if (SUPPORTED.contains(lang)) lang else "en"

        if (ctx == null) {
            return@withContext emptyDoc()
        }

        try {
            normalize(readDocument(effective))
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "load($effective) failed: ${t.message}")
            if (effective != "en") {
                try {
                    normalize(readDocument("en"))
                } catch (fallbackError: Throwable) {
                    AppLogger.warn(TAG, "load(en) fallback failed: ${fallbackError.message}")
                    emptyDoc()
                }
            } else {
                emptyDoc()
            }
        }
    }

    private fun readDocument(lang: String): JSONObject =
        AssetReader.readJsonObject(RawPaths.privacy(lang))
            ?: throw IllegalStateException("missing ${RawPaths.privacy(lang)}")

    private fun normalize(obj: JSONObject?): PrivacyPolicyDocument {
        if (obj == null) return emptyDoc()

        val bodyValue = if (obj.has("body") && !obj.isNull("body")) obj.opt("body") else null
        if (bodyValue !is String) return emptyDoc()

        val metadataObj = obj.optJSONObject("metadata")
        val metadata = if (metadataObj != null) {
            PrivacyPolicyMetadata(
                title = metadataObj.optString("title", "Privacy Policy"),
                lastUpdated = metadataObj.optString("lastUpdated", LAST_UPDATED),
                effectiveDate = metadataObj.optString("effectiveDate", LAST_UPDATED),
                appliesTo = metadataObj.optString("appliesTo", APPLIES_TO),
                fullUrl = metadataObj.optString("fullUrl", BASE_URL)
            )
        } else {
            emptyMetadata()
        }

        return PrivacyPolicyDocument(metadata = metadata, body = bodyValue)
    }

    private fun emptyDoc(): PrivacyPolicyDocument =
        PrivacyPolicyDocument(metadata = emptyMetadata(), body = "")

    private fun emptyMetadata(): PrivacyPolicyMetadata = PrivacyPolicyMetadata(
        title = "Privacy Policy",
        lastUpdated = LAST_UPDATED,
        effectiveDate = LAST_UPDATED,
        appliesTo = APPLIES_TO,
        fullUrl = BASE_URL
    )
}
