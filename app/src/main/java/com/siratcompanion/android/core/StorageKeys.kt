
package com.siratcompanion.android.core

/**
 * Central registry of every persisted preference key.
 *
 * Ported 1:1 from `entry/src/main/ets/core/StorageKeys.ets` so that a backup
 * produced by the HarmonyOS build can be mapped onto this one field by field.
 * Do not rename a key without adding a migration.
 */
object StorageKeys {

    // ---- Prayer calculation ----
    /*
     * These three use the *shipping* HarmonyOS keys, which are NOT the constants
     * declared in the upstream `StorageKeys.ets`. `SettingsHelper.ets` defines its
     * own `KEY_METHOD = 'calc_method'`, `'asr_rule'`, `'calc_source'`, and both
     * `UserBackupService.SETTINGS_SPECS` and `EntryBackupAbility` confirm those are
     * the keys actually written. The upstream `prayer_calc_method` /
     * `prayer_asr_rule` / `prayer_calc_source` constants are dead and must not be
     * used, or a ported screen would read defaults forever.
     */
    const val CALC_METHOD = "calc_method"
    const val ASR_RULE = "asr_rule"
    const val CALC_SOURCE = "calc_source"
    const val COUNTER = "prayer_counter"

    /** Dead upstream constants, kept only so the mismatch is documented. */
    const val LEGACY_CALC_METHOD = "prayer_calc_method"
    const val LEGACY_ASR_RULE = "prayer_asr_rule"
    const val LEGACY_CALC_SOURCE = "prayer_calc_source"

    // ---- Location ----
    const val LOCATION_MODE = "location_mode"
    const val MANUAL_LAT = "manual_lat"
    const val MANUAL_LNG = "manual_lng"
    const val MANUAL_REFRESH = "manual_refresh"
    const val MANUAL_CITY = "manual_city"
    const val LOCATION_VERSION = "location_version"

    // ---- Islamic events ----
    const val SHOW_ISLAMIC_EVENTS = "show_islamic_events"
    const val EVENT_PERSPECTIVE = "event_perspective"
    const val EVENT_SETTINGS_VERSION = "event_settings_version"

    // ---- Prayer offsets ----
    const val OFFSET_FAJR = "offset_fajr"
    const val OFFSET_DHUHR = "offset_dhuhr"
    const val OFFSET_ASR = "offset_asr"
    const val OFFSET_MAGHRIB = "offset_maghrib"
    const val OFFSET_ISHA = "offset_isha"

    // ---- Appearance ----
    const val THEME_MODE = "theme_mode"
    const val THEME_OVERRIDE = "theme_mode_override"
    const val APP_THEME = "app_theme_preset"
    const val NAV_DIRECTION = "nav_direction"
    const val BREAKPOINT = "layout_breakpoint"
    const val TIME_FORMAT = "time_format"
    const val ACTIVE_QURAN_SCRIPT = "active_quran_script"
    const val TRANSLATION_FONT_FAMILY = "translation_font_family"
    const val ARABIC_FONT_FAMILY = "arabic_font_family"

    // ---- Localization ----
    const val LANGUAGE = "app_language"
    const val LANGUAGE_OVERRIDE = "app_language_override"
    const val QURAN_TRANSLATION_LANG = "quran_translation_lang"
    const val HADITH_TRANSLATION_LANG = "hadith_translation_lang"
    const val DUA_TRANSLATION_LANG = "dua_translation_lang"

    // ---- Onboarding ----
    const val WIZARD_COMPLETED = "wizard_completed"

    // ---- Reminders ----
    const val NOTIF_MASTER = "notif_master_enabled"
    const val NOTIF_BEFORE_MINUTES = "notif_before_minutes"
    const val NOTIF_FAJR = "notif_fajr"
    const val NOTIF_DHUHR = "notif_dhuhr"
    const val NOTIF_ASR = "notif_asr"
    const val NOTIF_MAGHRIB = "notif_maghrib"
    const val NOTIF_ISHA = "notif_isha"

    // ---- Calculation / high latitude ----
    const val HIGH_LAT_RULE = "high_lat_rule"
    const val ROUNDING_METHOD = "calc_rounding_method"
    const val MIDNIGHT_METHOD = "calc_midnight_method"
    const val POLAR_RESOLUTION = "calc_polar_resolution"
    const val SHAFAQ = "calc_shafaq"
    const val CUSTOM_FAJR_ANGLE = "calc_custom_fajr"
    const val CUSTOM_ISHA_ANGLE = "calc_custom_isha"
    const val CUSTOM_ISHA_INTERVAL = "calc_custom_isha_interval"

    // ---- Feedback ----
    const val VIBRATION_ENABLED = "vibration_enabled"
    const val SOUND_ENABLED = "sound_enabled"
    const val TASBIH_SOUND = "tasbih_sound"
    const val SYSTEM_SOUND_ENABLED = "system_sound_enabled"
    const val SYSTEM_HAPTICS_ENABLED = "system_haptics_enabled"

    // ---- Tasbih ----
    const val TASBIH_RENDER_STYLE = "tasbih_render_style"
    const val TASBIH_THEME_PRESET = "tasbih_theme_preset"
    const val TASBIH_STATE_VERSION = "tasbih_state_version"

    // ---- Runtime / version counters ----
    const val APP_FOREGROUND_TICK = "app_foreground_tick"
    const val PRAYER_STATE_VERSION = "prayer_state_version"
    const val CALC_SETTINGS_VERSION = "calc_settings_version"
    const val HIJRI_CALENDAR_VERSION = "hijri_calendar_version"
    const val TAB_REFRESH_TICK = "tab_refresh_tick"
    const val NAV_TARGET_TAB = "nav_target_tab"
    const val PRAYER_HIGHLIGHT_TARGET = "prayer_highlight_target"
    const val SETTINGS_INITIAL_CATEGORY = "settings_initial_category"
    const val DISMISSED_PRAYERS = "dismissed_prayers"

    // ---- Hijri calendar ----
    const val HIJRI_OFFSET = "hijri_offset"
    const val HIJRI_CALENDAR_TYPE = "hijri_calendar_type"

    // ---- Ramadan ----
    const val AUTO_SHOW_RAMADAN_VIEW = "auto_show_ramadan_view"
    const val RAMADAN_LOG = "ramadan_log"
    const val RAMADAN_STATE_VERSION = "ramadan_state_version"

    // ---- Duas / custom events ----
    const val DUA_BINDINGS_VERSION = "dua_bindings_version"
    const val CUSTOM_EVENTS_VERSION = "custom_events_version"

    // ---- Database extraction ----
    const val CORE_DB_VERSION = "core_db_version"
    const val QURAN_DB_VERSION = "quran_db_version"
    const val HADITH_DB_VERSION_PREFIX = "hadith_db_version_"
    const val MOSQUE_DB_VERSION_PREFIX = "mosque_db_version_"

    // ---- Per-timing visibility: prayer list ----
    const val SHOW_IMSAK_LIST = "show_imsak_list"
    const val SHOW_FIRST_THIRD_LIST = "show_first_third_list"
    const val SHOW_MIDNIGHT_LIST = "show_midnight_list"
    const val SHOW_LAST_THIRD_LIST = "show_last_third_list"

    // ---- Per-timing visibility: sun path ----
    const val SHOW_IMSAK_SUNPATH = "show_imsak_sunpath"
    const val SHOW_FIRST_THIRD_SUNPATH = "show_first_third_sunpath"
    const val SHOW_MIDNIGHT_SUNPATH = "show_midnight_sunpath"
    const val SHOW_LAST_THIRD_SUNPATH = "show_last_third_sunpath"

    // ---- Legacy keys, still read for migration ----
    const val SHOW_EXTRA_TIMINGS_LIST = "show_extra_timings_list"
    const val SHOW_EXTRA_TIMINGS_SUNPATH = "show_extra_timings_sunpath"
    const val SHOW_EXTRA_TIMINGS = "show_extra_timings"
    const val SHOW_IMSAK = "show_imsak"
    const val SHOW_FIRST_THIRD = "show_first_third"
    const val SHOW_MIDNIGHT = "show_midnight"
    const val SHOW_LAST_THIRD = "show_last_third"
}
