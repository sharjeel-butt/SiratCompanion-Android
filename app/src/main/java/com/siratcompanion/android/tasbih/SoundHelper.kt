
// app/src/main/java/com/siratcompanion/android/tasbih/SoundHelper.kt

package com.siratcompanion.android.tasbih

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.view.HapticFeedbackConstants
import android.view.View
import android.provider.Settings
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AssetReader
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Plays a short click on each Tasbih count.
 *
 * Ported 1:1 from `tasbih/SoundHelper.ets`, with `@kit.MediaKit`'s SoundPool
 * replaced by [android.media.SoundPool] — the same "many short sounds, low
 * latency" primitive the original chose. All five samples are preloaded during
 * app startup so rapid counting never stutters.
 *
 * Fire-and-forget. [tick] never throws and never blocks the caller.
 *
 * ## Silent mode
 *
 * The ArkTS `tick()` consulted `SystemFeedbackHelper.isSystemSoundEnabled()`,
 * which mirrors the *ringer mode* into `AppStorage`: NORMAL means sound on,
 * VIBRATE/SILENT mean our click is suppressed. That decision lives here now:
 * [isSystemSoundEnabled] reads [AudioManager.getRingerMode] live (the Android
 * equivalent of the observer-mirrored value), failing open to `true` exactly
 * like the ArkTS catch branch.
 *
 * `SystemFeedbackHelper` also tracked the system haptics toggle. That toggle
 * governs vibration, *not* audio, and the original `tick()` never consulted it —
 * so neither does this port. It is exposed as [isSystemHapticsEnabled] for the
 * haptics path, which needs the same value.
 *
 * ## Assets
 *
 * The five OGG samples live under `assets/sounds/tasbih/`. [SoundPool] cannot
 * load a compressed asset via a file descriptor, so each sample is streamed out
 * of assets with [AssetReader.open] into `filesDir/tasbih_sounds/` on [init] and
 * loaded by path. That mirrors `resourceManager.getRawFd()` + `pool.load()`:
 * the bytes come from the bundle, the pool owns a real file.
 *
 * ## Lifecycle
 *
 * [init] is idempotent and must be called once at startup (the HarmonyOS build
 * called it from `EntryAbility`). Call [release] when the owning process is done
 * with audio so the native pool is freed promptly.
 */


enum class FeedbackKind { TAP, SELECTION, TOGGLE, COMPLETE, DESTRUCTIVE }
object SoundHelper {

    private const val TAG = "SoundHelper"

    /** Where the bundled samples are extracted before being handed to the pool. */
    private const val SAMPLE_DIR = "tasbih_sounds"

    private val initMutex = Mutex()

    private var appContext: Context? = null
    private var pool: SoundPool? = null

    /** soundId per option id (e.g. `soft_click` → 3). */
    private val soundIds = HashMap<String, Int>()

    @Volatile
    private var ready: Boolean = false

    @Volatile
    private var initializing: Boolean = false

    // ============================================================
    // INIT
    // ============================================================

    /**
     * Create the pool and preload every sample in [TASBIH_SOUND_OPTIONS].
     *
     * A sample that fails to extract or load is logged and skipped; the others
     * still work, which is why [ready] is derived from the number of successfully
     * loaded ids rather than from the pool existing.
     */
    suspend fun init(context: Context) {
        if (ready || initializing) {
            return
        }
        initMutex.withLock {
            if (ready || initializing) {
                return
            }
            initializing = true
            try {
                withContext(Dispatchers.IO) {
                    loadAll(context.applicationContext)
                }
            } catch (t: Throwable) {
                AppLogger.warn(TAG, "init failed: ${t.message}")
                ready = false
            } finally {
                initializing = false
            }
        }
    }

    private fun loadAll(context: Context) {
        // Release any partial prior pool before retrying initialization.
        release()
        appContext = context

        val attributes = AudioAttributes.Builder()
            // STREAM_USAGE_MUSIC on HarmonyOS maps to USAGE_MEDIA here.
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val soundPool = SoundPool.Builder()
            // headroom for concurrent streams, as in the ArkTS `size + 2`.
            .setMaxStreams(TASBIH_SOUND_OPTIONS.size + 2)
            .setAudioAttributes(attributes)
            .build()

        soundPool.setOnLoadCompleteListener { _, _, status ->
            // Android loads asynchronously; the pool accepts a play() with an id
            // that is still decoding (it is silently dropped), so mark ready as
            // soon as at least one sample has actually landed.
            if (status == 0 && soundIds.isNotEmpty()) {
                ready = true
            }
        }

        for (option in TASBIH_SOUND_OPTIONS) {
            val file = extractSample(option.file)
            if (file == null) {
                AppLogger.warn(TAG, "failed to load ${option.file}")
                continue
            }
            val soundId = runCatching { soundPool.load(file.absolutePath, 1) }
                .getOrElse { error ->
                    AppLogger.warn(
                        TAG,
                        "failed to load ${option.file}: ${error.message}"
                    )
                    0
                }
            if (soundId != 0) {
                soundIds[option.id] = soundId
            }
        }

        pool = soundPool
        ready = soundIds.isNotEmpty()
        AppLogger.info(TAG, "ready with ${soundIds.size} sound(s)")
    }

    /** Stream one bundled sample into `filesDir/tasbih_sounds/<name>`. */
    private fun extractSample(assetPath: String): File? {
        return try {
            val target = AssetReader.fileIn(SAMPLE_DIR, assetPath.substringAfterLast('/'))
            val candidates = listOf(
                assetPath,
                "assets/$assetPath",
                "assets/sounds/tasbih/${assetPath.substringAfterLast('/')}"
            ).distinct()
            var copied = false
            for (candidate in candidates) {
                val result = runCatching {
                    AssetReader.open(candidate).use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                if (result.isSuccess && target.length() > 0) {
                    copied = true
                    break
                }
            }
            if (!copied) return null
            if (target.length() > 0) target else null
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "failed to extract $assetPath: ${t.message}")
            null
        }
    }

    // ============================================================
    // PLAYBACK
    // ============================================================

    /** Fire-and-forget tick using the currently selected sound. */
    fun tick() {
        if (!isEnabled()) {
            return
        }
        // Respect the system's silent mode — when the ringer is silent or
        // vibrating, suppress our own sound entirely.
        if (!isSystemSoundEnabled()) {
            return
        }
        playById(currentSoundId())
    }

    /** Play a specific sound by its option id — used by the picker preview. */
    fun playById(id: String) {
        val soundPool = pool
        if (!ready || soundPool == null) {
            return
        }
        val soundId = soundIds[id] ?: return
        runCatching { soundPool.play(soundId, 1f, 1f, 1, 0, 1f) }
    }

    /** Play the sound regardless of the enable flag — used by the picker. */
    fun preview(id: String) {
        playById(id)
    }

    /** Free the native pool. Safe to call more than once. */
    fun release() {
        val soundPool = pool
        pool = null
        soundIds.clear()
        ready = false
        if (soundPool != null) {
            runCatching { soundPool.release() }
        }
    }

    // ============================================================
    // SYSTEM STATE
    // ============================================================

    /**
     * True when the device's ringer mode allows our click to play.
     *
     * NORMAL → sound on; VIBRATE → off (silent, vibration only); SILENT → off.
     * Defaults to `true` before [init] and whenever the audio service cannot be
     * queried, which is the same fail-open behaviour as the ArkTS helper.
     */
    fun isSystemSoundEnabled(): Boolean {
        val context = appContext ?: return true
        return try {
            val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (manager == null) {
                true
            } else {
                manager.ringerMode == AudioManager.RINGER_MODE_NORMAL
            }
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "ringer mode read failed: ${t.message}")
            true
        }
    }

    /**
     * True when the system haptics toggle is on (`Settings.System.
     * HAPTIC_FEEDBACK_ENABLED`), mirroring `SystemFeedbackHelper
     * .isSystemHapticsEnabled()`. Defaults to `true` when unreadable.
     *
     * The setting key is deprecated in the platform SDK but remains the only
     * readable mirror of the toggle, so the read is kept (and the deprecation
     * suppressed) rather than dropped.
     */
    @Suppress("DEPRECATION")
    fun isSystemHapticsEnabled(): Boolean {
        val context = appContext ?: return true
        return try {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1
            ) == 1
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "haptics read failed: ${t.message}")
            true
        }
    }

    /** Central HarmonyOS-compatible interaction feedback mapping. */
    fun performFeedback(view: View, kind: FeedbackKind) {
        if (!isSystemHapticsEnabled()) return
        val constant = when (kind) {
            FeedbackKind.TAP -> HapticFeedbackConstants.VIRTUAL_KEY
            FeedbackKind.SELECTION -> HapticFeedbackConstants.CLOCK_TICK
            FeedbackKind.TOGGLE -> HapticFeedbackConstants.CONTEXT_CLICK
            FeedbackKind.COMPLETE -> HapticFeedbackConstants.KEYBOARD_TAP
            FeedbackKind.DESTRUCTIVE -> HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(constant)
    }

    // ============================================================
    // PREFERENCE-BACKED SELECTION
    // ============================================================

    /** The user's master sound switch (`sound_enabled`), default on. */
    private fun isEnabled(): Boolean =
        PreferencesHelper.getBoolean(StorageKeys.SOUND_ENABLED, true)

    /** The selected sample id (`tasbih_sound`), default `soft_click`. */
    private fun currentSoundId(): String {
        val stored = PreferencesHelper.getString(StorageKeys.TASBIH_SOUND, "")
        return if (stored in soundIds.keys) stored else SoundOptions.DEFAULT_ID
    }
}
