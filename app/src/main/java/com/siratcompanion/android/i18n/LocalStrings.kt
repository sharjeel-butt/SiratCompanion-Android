package com.siratcompanion.android.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.siratcompanion.android.data.prefs.PreferencesHelper

/**
 * The Compose binding for [L].
 *
 * A screen reads `LocalStrings.current` and calls `t("tab_home")`. The local
 * carries the language tag the subtree is currently rendered in, so a lookup can
 * name its language explicitly instead of relying on process state — that is what
 * makes an in-app language switch possible **without recreating the Activity**:
 * [ProvideStrings] swaps the local's value, every reader of it recomposes, and
 * only the text changes.
 *
 * The provided tag is also used to drive [LayoutDirection]: Arabic and Urdu get
 * `Rtl`, every other language `Ltr`. This is the Compose equivalent of the
 * original's `.direction(L.isRtlLang(lang) ? Direction.Rtl : Direction.Ltr)`.
 *
 * ## Usage
 *
 * ```kotlin
 * val language = rememberAppLanguage()          // reactive current tag
 * ProvideStrings(language) {
 *     val strings = LocalStrings.current
 *     Text(strings.t("tab_home"))
 * }
 * ```
 *
 * UI strings resolve synchronously from the generated per-locale resource table,
 * so switching a language needs only a recomposition. `ProvideStrings` also
 * listens for a late JSON content-label load (`topic_*`, `context_*`,
 * `category_*`, `collection_*`): if a content lookup fell back to English while
 * that catalogue was still being parsed, the listener bumps a snapshot state and
 * the subtree re-renders with the translated label.
 */
@Immutable
class Strings internal constructor(
    /** The concrete language tag this subtree renders in. */
    val languageTag: String
) {

    /** True for Arabic and Urdu. */
    val isRtl: Boolean get() = L.isRtlLang(languageTag)

    /** Layout direction for the provided language. */
    val layoutDirection: LayoutDirection
        get() = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    /**
     * Look [key] up in [languageTag], falling back to English and then to the key
     * itself. Matches `L.get(key, lang)` exactly.
     */
    fun t(key: String): String = L.get(key, languageTag)

    /**
     * Look an array-valued entry up in [languageTag]: `string-array` resources
     * first, then an array value in the JSON catalogue, then English. Returns an
     * empty list when neither source has the key.
     */
    fun array(key: String): List<String> = L.getArray(key, languageTag)
}

/**
 * Current localisation for this subtree. Read it as `LocalStrings.current`.
 *
 * The default exists so previews and tests render without a provider; the app
 * root always wraps its content in [ProvideStrings].
 */
val LocalStrings = staticCompositionLocalOf<Strings> { Strings(L.DEFAULT_LANGUAGE) }

/**
 * Provide [language] (and its RTL/LTR direction) to [content].
 *
 * Pass a state-backed tag — normally the result of [rememberAppLanguage] — so a
 * language change recomposes the caller and swaps this local. Every composable
 * that read `LocalStrings` is then invalidated.
 *
 * A blank tag means "use the current language", and the `"system"` sentinel is
 * resolved to a concrete code, so callers can pass `L.current()` or a raw
 * override without special-casing.
 */
@Composable
fun ProvideStrings(language: String, content: @Composable () -> Unit) {
    val languageTag = remember(language) {
        val candidate = language.ifBlank { L.current() }
        if (candidate == L.SYSTEM_LANGUAGE) L.matchSystemLocale() else candidate
    }

    // Bumped when this tag's JSON content-label catalogue finishes loading on the
    // background thread. UI strings come from resources and need no such signal;
    // this only refreshes a content label that briefly fell back to English.
    var catalogueRevision by remember(languageTag) { mutableIntStateOf(0) }

    DisposableEffect(languageTag) {
        val unsubscribe = L.addLoadListener { loaded ->
            if (loaded == languageTag) {
                catalogueRevision += 1
            }
        }
        onDispose { unsubscribe() }
    }

    val strings = remember(languageTag, catalogueRevision) { Strings(languageTag) }

    CompositionLocalProvider(
        LocalStrings provides strings,
        LocalLayoutDirection provides strings.layoutDirection,
        content = content
    )
}

/**
 * The current resolved language tag, recomposed whenever any preference changes.
 *
 * [PreferencesHelper] publishes a [PreferencesHelper.revision] snapshot counter
 * on every write; reading it here makes the app root follow a language pick made
 * on any screen, without recreating the Activity. It is the Android replacement
 * for a `@StorageLink(STORAGE_KEY_LANGUAGE)` field.
 */
@Composable
fun rememberAppLanguage(): String {
    val preferenceRevision = PreferencesHelper.revision
    return remember(preferenceRevision) { L.current() }
}
