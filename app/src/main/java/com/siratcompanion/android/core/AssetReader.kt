package com.siratcompanion.android.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Read-only access to the bundled asset tree.
 *
 * Replaces `@ohos.resourceManager.getRawFileContent()`. The HarmonyOS build
 * exposes rawfiles asynchronously; Android's `AssetManager` is synchronous, so
 * these helpers are blocking and must be called off the main thread (the
 * `*Async` variants wrap them in a coroutine for convenience).
 *
 * Results are memoised per path — several screens re-read the same metadata
 * documents (sections, catalog, route table) on every visit.
 */
object AssetReader {

    private val cache = HashMap<String, String>()
    private const val MAX_CACHE_CHARS = 12_000_000
    private var cachedChars = 0

    private fun context(): Context = com.siratcompanion.android.SiratApplication.instance

    /** Raw text of an asset, or null when it is missing or unreadable. */
    fun readText(path: String): String? {
        synchronized(cache) { cache[path]?.let { return it } }
        val text = runCatching {
            context().assets.open(path).bufferedReader().use { it.readText() }
        }.getOrNull() ?: return null
        synchronized(cache) {
            if (cachedChars + text.length <= MAX_CACHE_CHARS) {
                cache[path] = text
                cachedChars += text.length
            }
        }
        return text
    }

    fun readJsonObject(path: String): JSONObject? =
        readText(path)?.let { runCatching { JSONObject(it) }.getOrNull() }

    fun readJsonArray(path: String): JSONArray? =
        readText(path)?.let { runCatching { JSONArray(it) }.getOrNull() }

    /** True when the asset exists in the bundle. */
    fun exists(path: String): Boolean = runCatching {
        context().assets.open(path).close(); true
    }.getOrDefault(false)

    /** Open a raw stream (large binaries such as fonts or .ogg samples). */
    fun open(path: String) = context().assets.open(path)

    /** Copy an asset into a real file, replacing any previous copy. */
    fun copyToFile(path: String, target: File): Boolean = runCatching {
        target.parentFile?.mkdirs()
        context().assets.open(path).use { input ->
            target.outputStream().use { out -> input.copyTo(out) }
        }
        true
    }.getOrElse { false }

    /** A file inside `filesDir/<subdir>/<name>`, created on demand. */
    fun fileIn(subdir: String, name: String): File {
        val dir = File(context().filesDir, subdir).apply { mkdirs() }
        return File(dir, name)
    }

    fun clearCache() = synchronized(cache) {
        cache.clear(); cachedChars = 0
    }
}
