
package com.siratcompanion.android.data.prefs

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.widgets.prayer.PrayerWidgetUpdateManager
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Typed preference façade, ported from `core/PreferencesHelper.ets`.
 *
 * ## Differences from the HarmonyOS implementation
 *
 * `@ohos.data.preferences` keeps an in-memory map and requires an explicit
 * `flush()` to reach disk, so the original debounced its flushes (250 ms) to
 * coalesce a burst of related writes (a 4-key location save, a 5-key offset
 * reset) into a single file write.
 *
 * Android's [SharedPreferences] has the same shape: `apply()` updates memory
 * synchronously and writes disk asynchronously, already coalescing bursts.
 * This port therefore writes with `apply()` immediately and keeps a debounced
 * `commit()` only for the "must be durable before the process dies" path that
 * [flushNow] offers — same public API, same guarantees, far less bookkeeping.
 *
 * ## Observability
 *
 * `@StorageLink` has no Android equivalent, so every write bumps [revision], a
 * Compose state value. Screens that used `@StorageLink(key) @Watch(...)` read
 * [revision] (via [observe]) inside composition and recompose when it changes.
 */
object PreferencesHelper {

    private const val PREF_STORE_NAME = "sirat_settings"

    @Volatile
    private var store: SharedPreferences? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    /** Bumped on every mutation; read inside composition to react to changes. */
    private var _revision by mutableLongStateOf(0L)
    val revision: Long get() = _revision

    private val flushRunnable = Runnable { commitNow() }
    private var flushScheduled = false

    private val listeners = CopyOnWriteArrayList<(String) -> Unit>()

    fun init(context: Context) {
        if (store != null) return
        synchronized(this) {
            if (store != null) return
            store = context.applicationContext
                .getSharedPreferences(PREF_STORE_NAME, Context.MODE_PRIVATE)
            AppLogger.info("PreferencesHelper", "Store initialized")
        }
    }

    private fun prefs(): SharedPreferences? = store

    // ============================================================
    // READS
    // ============================================================

    fun getString(key: String, def: String): String =
        runCatching { prefs()?.getString(key, def) ?: def }.getOrDefault(def)

    fun getNumber(key: String, def: Float): Float =
        runCatching { prefs()?.getFloat(key, def) ?: def }.getOrDefault(def)

    fun getInt(key: String, def: Int): Int =
        runCatching { prefs()?.getInt(key, def) ?: def }.getOrDefault(def)

    fun getLong(key: String, def: Long): Long =
        runCatching { prefs()?.getLong(key, def) ?: def }.getOrDefault(def)

    fun getBoolean(key: String, def: Boolean): Boolean =
        runCatching { prefs()?.getBoolean(key, def) ?: def }.getOrDefault(def)

    fun contains(key: String): Boolean =
        runCatching { prefs()?.contains(key) ?: false }.getOrDefault(false)

    // ============================================================
    // WRITES
    // ============================================================

    fun setString(key: String, value: String) = write(key) { it.putString(key, value) }

    fun setNumber(key: String, value: Float) = write(key) { it.putFloat(key, value) }

    fun setInt(key: String, value: Int) = write(key) { it.putInt(key, value) }

    fun setLong(key: String, value: Long) = write(key) { it.putLong(key, value) }

    fun setBoolean(key: String, value: Boolean) = write(key) { it.putBoolean(key, value) }

    fun remove(key: String) = write(key) { it.remove(key) }

    private inline fun write(key: String, block: (SharedPreferences.Editor) -> Unit) {
        val p = prefs()
        if (p == null) {
            AppLogger.warn("PreferencesHelper", "write before init — ignored")
            return
        }
        val editor = p.edit()
        block(editor)
        editor.apply()
        _revision = _revision + 1
        notifyChanged(key)
        scheduleFlush()
    }

    /**
     * Force an immediate synchronous commit and cancel any pending debounce.
     *
     * Called when the app goes to background so a write made inside the last
     * debounce window survives process death.
     */
    fun flushNow() {
        mainHandler.removeCallbacks(flushRunnable)
        flushScheduled = false
        commitNow()
    }

    private fun commitNow() {
        flushScheduled = false
        if (Looper.myLooper() == Looper.getMainLooper()) {
            prefs()?.edit()?.commit()
        } else {
            mainHandler.post { prefs()?.edit()?.commit() }
        }
    }

    private fun scheduleFlush() {
        if (flushScheduled) return
        flushScheduled = true
        mainHandler.postDelayed(flushRunnable, FLUSH_DEBOUNCE_MS)
    }

    /** Re-read the underlying file (used after another process wrote it). */
    fun reloadFromDisk() {
        prefs()?.let { p -> runCatching { (p as? SharedPreferences)?.all } }
    }

    // ============================================================
    // CHANGE NOTIFICATION
    // ============================================================

    /** Register a raw-key listener; returns an unsubscribe lambda. */
    fun addListener(listener: (String) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    /** Notify listeners for a logical key (composite writes, e.g. tasbih). */
    fun notifyChanged(key: String) {
        listeners.forEach { runCatching { it(key) } }
    }

    private const val FLUSH_DEBOUNCE_MS = 250L
}
