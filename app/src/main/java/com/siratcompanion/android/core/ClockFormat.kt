package com.siratcompanion.android.core

import android.provider.Settings
import android.text.format.DateFormat
import com.siratcompanion.android.SiratApplication
import com.siratcompanion.android.data.prefs.PreferencesHelper
import java.util.Locale

/**
 * Clock preference, ported from `entry/src/main/ets/core/ClockFormat.ets`.
 *
 * Values are persisted under `time_format`; the exact strings are part of the
 * storage contract and must not change.
 */
enum class ClockFormat(val value: String) {
    SYSTEM("System"),
    TWELVE_HOUR("12h"),
    TWENTY_FOUR_HOUR("24h");

    companion object {
        /** Unknown / missing stored values resolve to [SYSTEM], as in ArkTS. */
        fun fromValue(value: String?): ClockFormat =
            entries.firstOrNull { it.value == value } ?: SYSTEM
    }
}

object ClockFormatHelper {

    private const val TAG = "ClockFormat"

    @Volatile
    private var hourCycleLogged: Boolean = false

    /** Current preference as stored by the user. */
    fun current(): ClockFormat =
        ClockFormat.fromValue(
            PreferencesHelper.getString(
                StorageKeys.TIME_FORMAT,
                ClockFormat.SYSTEM.value
            )
        )

    /** Resolved boolean — true when times should be shown as 24-hour. */
    fun use24Hour(): Boolean = when (current()) {
        ClockFormat.TWENTY_FOUR_HOUR -> true
        ClockFormat.TWELVE_HOUR -> false
        ClockFormat.SYSTEM -> isSystem24Hour()
    }

    /**
     * Reformat the app's internal 12-hour string ("5:23 AM") into the user's
     * preferred display format.
     */
    fun reformat(timeStr: String?): String {
        if (timeStr == null) return "--:--"

        val trimmed = timeStr.trim()
        if (trimmed.isEmpty() || trimmed == "--:--") return timeStr

        val minutes = parseToMinutes(trimmed)
        if (minutes < 0) return timeStr

        return formatMinutes(minutes)
    }

    /**
     * Format a minutes-since-midnight value in the user's preferred format.
     *
     * 12-hour output uses literal "AM"/"PM" exactly as the ArkTS version does,
     * not locale-specific day-period markers.
     */
    fun formatMinutes(totalMinutes: Int): String {
        val clamped = ((totalMinutes % 1440) + 1440) % 1440
        val h = clamped / 60
        val m = clamped % 60
        val mm = m.toString().padStart(2, '0')

        if (use24Hour()) {
            return "${h.toString().padStart(2, '0')}:$mm"
        }

        val period = if (h >= 12) "PM" else "AM"
        var dh = h % 12
        if (dh == 0) dh = 12
        return "$dh:$mm $period"
    }

    // ============================================================
    // SYSTEM HOUR-CYCLE DETECTION
    // ============================================================
    //
    // Detection layers, tried in order:
    //
    //   1. android.text.format.DateFormat.is24HourFormat(context) — the
    //      Android equivalent of i18n.System.is24HourClock(). Authoritative:
    //      it reads the OS 24-hour toggle through the user's locale settings.
    //
    //   2. Settings.System.TIME_12_24 — secondary. Reads the same toggle
    //      through the settings database; returns "24" or "12". Only used if
    //      layer 1 is unavailable.
    //
    //   3. Best locale time pattern — last resort. Asks DateFormat for the
    //      best "jm" (hour:minute) skeleton and looks for an 'H'/'k' hour
    //      field. Mirrors the ArkTS Intl.DateTimeFormat fallback for exotic
    //      builds.
    //
    // If the app still shows 12-hour on a 24-hour device, check the
    // "[ClockFormat] is24HourClock = true|false" log line printed once at
    // startup: that is what the OS reports and what the rest of the app
    // follows.

    private fun isSystem24Hour(): Boolean {
        // ---- Layer 1: DateFormat.is24HourFormat() (authoritative) ----
        try {
            val is24 = DateFormat.is24HourFormat(SiratApplication.instance)

            if (!hourCycleLogged) {
                hourCycleLogged = true
                AppLogger.info(TAG, "is24HourClock = $is24")
            }
            return is24
        } catch (t: Throwable) {
            AppLogger.warn(TAG, "DateFormat.is24HourFormat() threw: ${t.message}")
        }

        // ---- Layer 2: Settings.System.TIME_12_24 ("24" | "12") ----
        try {
            val raw = Settings.System.getString(
                SiratApplication.instance.contentResolver,
                Settings.System.TIME_12_24
            ) ?: "12"
            return raw == "24"
        } catch (t: Throwable) {
            // No context (called before Application.onCreate), or the setting
            // isn't readable — fall through.
        }

        // ---- Layer 3: locale time pattern (last resort) ----
        try {
            val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "jm")
            return pattern.contains('H') || pattern.contains('k')
        } catch (t: Throwable) {
            // Fall through.
        }

        // Last resort — assume 12-hour.
        return false
    }

    /**
     * Parse "5:23 AM" or "17:23" into minutes since midnight.
     * Returns -1 on failure.
     */
    private fun parseToMinutes(timeStr: String): Int {
        val parts = timeStr.split(" ")
        if (parts.size == 1) {
            val tp = parts[0].split(":")
            if (tp.size != 2) return -1
            val h = tp[0].toIntOrNull() ?: return -1
            val m = tp[1].toIntOrNull() ?: return -1
            return h * 60 + m
        }
        if (parts.size != 2) return -1

        val tp = parts[0].split(":")
        if (tp.size != 2) return -1
        var h = tp[0].toIntOrNull() ?: return -1
        val m = tp[1].toIntOrNull() ?: return -1
        val period = parts[1].uppercase(Locale.US)

        if (period == "PM" && h != 12) h += 12
        if (period == "AM" && h == 12) h = 0
        return h * 60 + m
    }
}


