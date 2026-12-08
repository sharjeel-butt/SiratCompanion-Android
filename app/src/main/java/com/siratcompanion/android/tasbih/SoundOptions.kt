// app/src/main/java/com/siratcompanion/android/tasbih/SoundOptions.kt

package com.siratcompanion.android.tasbih

/**
 * Registry of Tasbih click sounds, ported 1:1 from `tasbih/SoundOptions.ets`.
 *
 * Each entry maps a stable id to a bundled `.ogg` file. The ids are persisted
 * (`tasbih_sound`) and the file paths are asset paths under
 * `src/main/assets/`, so both halves must stay verbatim: a stored id from the
 * HarmonyOS build has to resolve here without migration.
 */

/** One selectable click sound. */
data class TasbihSoundOption(
    /** Stable id used for persistence. */
    val id: String,
    /** Asset path inside `src/main/assets/` (`assets/sounds/tasbih/…`). */
    val file: String
)

/** The five bundled samples, in picker order. */
val TASBIH_SOUND_OPTIONS: List<TasbihSoundOption> = listOf(
    TasbihSoundOption(id = "glass_tap", file = "assets/sounds/tasbih/tasbih_glass_tap.ogg"),
    TasbihSoundOption(id = "light_chime", file = "assets/sounds/tasbih/tasbih_light_chime.ogg"),
    TasbihSoundOption(id = "muted_bead", file = "assets/sounds/tasbih/tasbih_muted_bead.ogg"),
    TasbihSoundOption(id = "soft_click", file = "assets/sounds/tasbih/tasbih_soft_click.ogg"),
    TasbihSoundOption(id = "warm_knock", file = "assets/sounds/tasbih/tasbih_warm_knock.ogg")
)

/** Lookup and label helpers for the sound picker. */
object SoundOptions {

    /** Default sound used when nothing has been chosen. */
    const val DEFAULT_ID = "soft_click"

    /** The option with [id], or null when unknown. */
    fun byId(id: String): TasbihSoundOption? =
        TASBIH_SOUND_OPTIONS.firstOrNull { it.id == id }

    /**
     * Derive a display name from the file name: `assets/sounds/tasbih/
     * tasbih_glass_tap.ogg` → `Glass Tap`.
     *
     * The picker shows this until a localized label exists; the derivation is
     * identical to the ArkTS implementation (strip directory, strip the
     * `tasbih_` prefix and `.ogg` suffix, title-case each `_`-separated word).
     */
    fun deriveDisplayName(file: String): String {
        // 1. Extract just the filename (e.g. "tasbih_glass_tap.ogg").
        val filename = file.substring(file.lastIndexOf('/') + 1)

        // 2. Strip the prefix and extension.
        val base = filename
            .replace(Regex("^tasbih_"), "")
            .replace(Regex("\\.ogg$"), "")

        val words = base.split("_")
        val out = StringBuilder()
        for (word in words) {
            if (word.isEmpty()) {
                continue
            }
            if (out.isNotEmpty()) {
                out.append(' ')
            }
            out.append(word[0].uppercaseChar()).append(word.substring(1))
        }
        return out.toString()
    }

    /** Derive a description from the file name (`"Glass Tap sound"`). */
    fun deriveDescription(file: String): String =
        "${deriveDisplayName(file)} sound"
}
