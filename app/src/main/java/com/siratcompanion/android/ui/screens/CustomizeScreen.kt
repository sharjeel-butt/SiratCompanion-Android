package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.annotation.DrawableRes
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.Breakpoints
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.core.currentBreakpoint
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.i18n.AppLanguage
import com.siratcompanion.android.i18n.ContentLanguages
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.settings.SettingsHelper
import com.siratcompanion.android.tasbih.SoundHelper
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.TypographyHelper

private data class CustomizeChoice(val id: String, val label: String, val subtitle: String = "")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomizeScreen(modifier: Modifier = Modifier, onNavigate: (String) -> Unit = {}) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val breakpoint = currentBreakpoint()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { SoundHelper.init(context) }
    var expanded by remember { mutableStateOf<String?>("UI Customization") }
    var pickerTitle by remember { mutableStateOf<String?>(null) }
    var pickerItems by remember { mutableStateOf(emptyList<CustomizeChoice>()) }
    var pickerSelected by remember { mutableStateOf("") }
    var pickerAction by remember { mutableStateOf<(String) -> Unit>({}) }
    var pickerPreview by remember { mutableStateOf<((String) -> Unit)?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    val preferencesRevision = PreferencesHelper.revision
    val t: (String, String) -> String =
        { key, fallback -> strings.t(key).let { if (it == key) fallback else it } }

    fun choose(
        title: String,
        selected: String,
        items: List<CustomizeChoice>,
        preview: ((String) -> Unit)? = null,
        action: (String) -> Unit
    ) {
        pickerTitle = title
        pickerSelected = selected
        pickerItems = items
        pickerPreview = preview
        pickerAction = action
    }

    // Preserve the original four-argument call shape used by all non-sound
    // pickers. Without this overload their fourth positional callback is resolved
    // as the optional preview callback, leaving the required action unmatched.
    fun choose(
        title: String, selected: String, items: List<CustomizeChoice>, action: (String) -> Unit
    ) = choose(title, selected, items, preview = null, action = action)

    fun saveBool(key: String, value: Boolean) {
        when (key) {
            StorageKeys.SHOW_IMSAK_LIST -> SettingsHelper.saveShowImsakList(value)
            StorageKeys.SHOW_FIRST_THIRD_LIST -> SettingsHelper.saveShowFirstThirdList(value)
            StorageKeys.SHOW_MIDNIGHT_LIST -> SettingsHelper.saveShowMidnightList(value)
            StorageKeys.SHOW_LAST_THIRD_LIST -> SettingsHelper.saveShowLastThirdList(value)
            StorageKeys.SHOW_IMSAK_SUNPATH -> SettingsHelper.saveShowImsakSunpath(value)
            StorageKeys.SHOW_FIRST_THIRD_SUNPATH -> SettingsHelper.saveShowFirstThirdSunpath(value)
            StorageKeys.SHOW_MIDNIGHT_SUNPATH -> SettingsHelper.saveShowMidnightSunpath(value)
            StorageKeys.SHOW_LAST_THIRD_SUNPATH -> SettingsHelper.saveShowLastThirdSunpath(value)
            else -> PreferencesHelper.setBoolean(key, value)
        }
        AppState.tickTabRefresh()
        revision++
    }

    @Suppress("UNUSED_VARIABLE") val recompose = revision + preferencesRevision

    Column(
        modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
            .testTag("customize_root")
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = Breakpoints.maxContentWidth(breakpoint).dp)
                .padding(
                    horizontal = if (Breakpoints.isTablet(breakpoint)) 28.dp else 16.dp,
                    vertical = 20.dp
                )
        ) {
            CustomizeAccordion(
                "UI Customization",
                t("category_ui_customization", "UI Customization"),
                R.drawable.ic_ui_customize,
                expanded == "UI Customization"
            ) {
                expanded = if (expanded == "UI Customization") null else "UI Customization"
            }
            if (expanded == "UI Customization") {
                CustomizePanel {
                    Subsection(t("subsection_home_ui", "Home Page UI"))
                    ToggleCard(
                        t("show_islamic_events", "Show Islamic Events"),
                        t("show_islamic_events_desc", "Upcoming Islamic events on home screen"),
                        PreferencesHelper.getBoolean(StorageKeys.SHOW_ISLAMIC_EVENTS, true)
                    ) {
                        SettingsHelper.saveShowIslamicEvents(it); AppState.bump(StorageKeys.EVENT_SETTINGS_VERSION); revision++
                    }
                    ToggleCard(
                        t("auto_show_ramadan_view", "Auto Show Ramadan View"),
                        t(
                            "auto_show_ramadan_view_desc",
                            "Hide until 60 days remain. Turn off to always show the card."
                        ),
                        PreferencesHelper.getBoolean(StorageKeys.AUTO_SHOW_RAMADAN_VIEW, true)
                    ) {
                        SettingsHelper.saveAutoShowRamadanView(it); AppState.tickTabRefresh(); revision++
                    }
                    ChoiceCard(
                        t("event_perspective", "Event Tradition"),
                        t(
                            "event_perspective_desc",
                            "Choose whether Home shows events shared by all Muslims, or also those particular to the Sunni and Shia traditions."
                        ),
                        eventLabel(SettingsHelper.getEventPerspective(), t)
                    ) {
                        val selected = SettingsHelper.getEventPerspective(); choose(
                        t(
                            "event_perspective",
                            "Event Tradition"
                        ), selected, eventItems(selected, t)
                    ) { SettingsHelper.saveEventPerspective(it); AppState.tickTabRefresh(); revision++ }
                    }

                    Subsection(t("subsection_prayer_ui", "Prayer UI"))
                    Subsection(t("subsection_prayer_list", "SHOW IN PRAYER LIST"), compact = true)
                    TimingCard(
                        "show_imsak",
                        "Imsak",
                        "show_imsak_desc",
                        "Pre-dawn cutoff, ten minutes before Fajr",
                        StorageKeys.SHOW_IMSAK_LIST,
                        t,
                        ::saveBool
                    )
                    TimingCard(
                        "show_first_third",
                        "First Third",
                        "show_first_third_desc",
                        "Start of the night’s first third, after Maghrib",
                        StorageKeys.SHOW_FIRST_THIRD_LIST,
                        t,
                        ::saveBool
                    )
                    TimingCard(
                        "show_midnight",
                        "Midnight",
                        "show_midnight_desc",
                        "Islamic midnight — halfway through the night",
                        StorageKeys.SHOW_MIDNIGHT_LIST,
                        t,
                        ::saveBool
                    )
                    TimingCard(
                        "show_last_third",
                        "Last Third",
                        "show_last_third_desc",
                        "Start of the night’s last third, a time for Qiyam",
                        StorageKeys.SHOW_LAST_THIRD_LIST,
                        t,
                        ::saveBool
                    )
                    Subsection(t("subsection_sun_path", "SHOW ON SUN PATH"), compact = true)
                    TimingCard(
                        "show_imsak",
                        "Imsak",
                        "show_imsak_desc",
                        "Pre-dawn cutoff, ten minutes before Fajr",
                        StorageKeys.SHOW_IMSAK_SUNPATH,
                        t,
                        ::saveBool
                    )
                    TimingCard(
                        "show_first_third",
                        "First Third",
                        "show_first_third_desc",
                        "Start of the night’s first third, after Maghrib",
                        StorageKeys.SHOW_FIRST_THIRD_SUNPATH,
                        t,
                        ::saveBool
                    )
                    TimingCard(
                        "show_midnight",
                        "Midnight",
                        "show_midnight_desc",
                        "Islamic midnight — halfway through the night",
                        StorageKeys.SHOW_MIDNIGHT_SUNPATH,
                        t,
                        ::saveBool
                    )
                    TimingCard(
                        "show_last_third",
                        "Last Third",
                        "show_last_third_desc",
                        "Start of the night’s last third, a time for Qiyam",
                        StorageKeys.SHOW_LAST_THIRD_SUNPATH,
                        t,
                        ::saveBool
                    )

                    Subsection(t("subsection_feedback", "Sound & Feedback"))
                    ToggleCard(
                        t("haptic_feedback", "Vibration"),
                        t("haptic_feedback_desc", "Vibrate when counting Tasbih"),
                        PreferencesHelper.getBoolean(StorageKeys.VIBRATION_ENABLED, true)
                    ) { SettingsHelper.saveVibrationEnabled(it); AppState.tickTabRefresh(); revision++ }
                    val soundEnabled = PreferencesHelper.getBoolean(StorageKeys.SOUND_ENABLED, true)
                    ToggleCard(
                        t("sound_feedback", "Sound"),
                        t("sound_feedback_desc", "Play a click when counting Tasbih"),
                        soundEnabled
                    ) { SettingsHelper.saveSoundEnabled(it); AppState.tickTabRefresh(); revision++ }
                    if (soundEnabled) ChoiceCard(
                        t("sound_style", "Sound Style"),
                        t("sound_style_desc", "Choose the click sound"),
                        soundLabel(SettingsHelper.getTasbihSound())
                    ) {
                        val selected = SettingsHelper.getTasbihSound()
                        choose(
                            title = t("sound_style", "Sound Style"),
                            selected = selected,
                            items = soundItems(t),
                            preview = SoundHelper::preview
                        ) { id ->
                            SettingsHelper.saveTasbihSound(id)
                            AppState.tickTabRefresh()
                            revision++
                        }
                    }

                    Subsection(t("subsection_language", "Language"))
                    ChoiceCard(
                        t("language", "Language"),
                        t("language_desc", "Choose your preferred language"),
                        com.siratcompanion.android.i18n.L.getLanguageLabel(AppState.language),
                        t(
                            "lang_supported_hint",
                            "Supported languages: English, Arabic, Chinese, Indonesian, Urdu, Turkish, Bengali"
                        )
                    ) {
                        choose(
                            t("language", "Language"),
                            AppState.language,
                            AppLanguage.SUPPORTED.map {
                                CustomizeChoice(
                                    it.code,
                                    it.displayLabel
                                )
                            }) {
                            SettingsHelper.saveLanguage(
                                it,
                                com.siratcompanion.android.i18n.L::resolveOverride,
                                com.siratcompanion.android.i18n.L::applySystemLanguage
                            ); AppState.setLanguage(it); revision++
                        }
                    }
                    TranslationChoice(
                        t("hadith_translation_lang", "Hadith Translation"),
                        t("hadith_translation_lang_desc", "Choose translation language for Hadith"),
                        ContentLanguages.rawHadithLanguage(),
                        false,
                        t,
                        ::choose
                    ) { lang -> ContentLanguages.setHadithLanguage(lang); AppState.bump(StorageKeys.HADITH_DB_VERSION_PREFIX + lang); AppState.tickTabRefresh(); revision++ }
                    TranslationChoice(
                        t("dua_translation_lang", "Dua Translation"),
                        t("dua_translation_lang_desc", "Choose translation language for Dua"),
                        ContentLanguages.rawDuaLanguage(),
                        true,
                        t,
                        ::choose
                    ) { lang -> ContentLanguages.setDuaLanguage(lang); AppState.tickTabRefresh(); revision++ }
                    val time = pref(StorageKeys.TIME_FORMAT, "System")
                    ChoiceCard(
                        t("time_format", "Time Format"),
                        t("time_format_desc", "How prayer times are displayed"),
                        timeLabel(time, t)
                    ) {
                        choose(
                            t("time_format", "Time Format"),
                            time,
                            listOf(
                                CustomizeChoice(
                                    "System",
                                    t("time_format_system", "Use System Settings")
                                ),
                                CustomizeChoice("12h", t("time_format_12h", "12 hour")),
                                CustomizeChoice("24h", t("time_format_24h", "24 hour"))
                            )
                        ) { AppState.setTimeFormat(it); AppState.tickTabRefresh(); revision++ }
                    }

                    Subsection(t("category_quran_reading", "Quran Reading"))
                    QuranCard(t, ::choose) { revision++ }
                }
            }
            Spacer(Modifier.height(12.dp))
            CustomizeAccordion(
                "Appearance",
                t("category_appearance", "Appearance"),
                R.drawable.ic_ui_appearance,
                expanded == "Appearance"
            ) { expanded = if (expanded == "Appearance") null else "Appearance" }
            if (expanded == "Appearance") CustomizePanel {
                val theme = AppState.appTheme
                ChoiceCard(
                    t("theme_preset", "Theme Preset"),
                    themeDescription(theme),
                    themeName(theme, t)
                ) {
                    choose(
                        t("theme_preset", "Theme Preset"), theme, listOf(
                            CustomizeChoice(
                                "sirat",
                                t("theme_emerald", "Sirat"),
                                t("theme_emerald_desc", "Sirat theme")
                            ),
                            CustomizeChoice(
                                "charcoal",
                                t("theme_charcoal", "Charcoal"),
                                t("theme_charcoal_desc", "Charcoal theme")
                            ),
                            CustomizeChoice(
                                "sky",
                                t("theme_sky", "Sky"),
                                t("theme_sky_desc", "Sky theme")
                            ),
                            CustomizeChoice(
                                "amethyst",
                                t("theme_amethyst", "Amethyst"),
                                t("theme_amethyst_desc", "Amethyst theme")
                            ),
                            CustomizeChoice(
                                "rose",
                                t("theme_rose", "Rose"),
                                t("theme_rose_desc", "Rose theme")
                            ),
                            CustomizeChoice(
                                "cobalt",
                                t("theme_cobalt", "Cobalt"),
                                t("theme_cobalt_desc", "Cobalt theme")
                            ),
                            CustomizeChoice(
                                "navy",
                                t("theme_navy", "Navy"),
                                t("theme_navy_desc", "Navy theme")
                            ),
                            CustomizeChoice(
                                "violet",
                                t("theme_violet", "Violet"),
                                t("theme_violet_desc", "Violet theme")
                            ),
                            CustomizeChoice(
                                "lime",
                                t("theme_lime", "Lime"),
                                t("theme_lime_desc", "Lime theme")
                            ),
                            CustomizeChoice(
                                "teal",
                                t("theme_teal", "Teal"),
                                t("theme_teal_desc", "Teal theme")
                            ),
                            CustomizeChoice(
                                "pine",
                                t("theme_pine", "Pine"),
                                t("theme_pine_desc", "Pine theme")
                            ),
                            CustomizeChoice(
                                "olive",
                                t("theme_olive", "Olive"),
                                t("theme_olive_desc", "Olive theme")
                            ),
                            CustomizeChoice(
                                "sunflower",
                                t("theme_sunflower", "Sunflower"),
                                t("theme_sunflower_desc", "Sunflower theme")
                            ),
                            CustomizeChoice(
                                "sand",
                                t("theme_sand", "Sand"),
                                t("theme_sand_desc", "Sand theme")
                            ),
                            CustomizeChoice(
                                "umber",
                                t("theme_umber", "Umber"),
                                t("theme_umber_desc", "Umber theme")
                            ),
                            CustomizeChoice(
                                "wine",
                                t("theme_wine", "Wine"),
                                t("theme_wine_desc", "Wine theme")
                            ),
                            CustomizeChoice(
                                "mustard",
                                t("theme_mustard", "Mustard"),
                                t("theme_mustard_desc", "Mustard theme")
                            ),
                            CustomizeChoice(
                                "coral",
                                t("theme_coral", "Coral"),
                                t("theme_coral_desc", "Coral theme")
                            ),
                            CustomizeChoice(
                                "crimson",
                                t("theme_crimson", "Crimson"),
                                t("theme_crimson_desc", "Crimson theme")
                            ),
                            CustomizeChoice(
                                "tangerine",
                                t("theme_tangerine", "Tangerine"),
                                t("theme_tangerine_desc", "Tangerine theme")
                            )
                        )
                    ) { SettingsHelper.saveAppTheme(it); AppState.setAppTheme(it); AppState.tickTabRefresh(); revision++ }
                }
                val arabic = pref("arabic_font_family", "auto")
                ChoiceCard(
                    t("arabic_font", "Arabic Font"),
                    t("arabic_font_desc", "Select the font used for Arabic text"),
                    fontLabel(arabic)
                ) {
                    choose(
                        t("arabic_font", "Arabic Font"),
                        arabic,
                        arabicFontItems(arabic)
                    ) { AppState.setArabicFont(it); AppState.tickTabRefresh(); revision++ }
                }
                ChoiceCard(
                    t("dark_mode", "Dark Mode"),
                    t("dark_mode_desc", "Choose how the app looks"),
                    themeModeLabel(AppState.themeMode, t)
                ) {
                    val mode = AppState.themeMode; choose(
                    t("dark_mode", "Dark Mode"),
                    mode,
                    listOf(
                        CustomizeChoice("System", t("theme_system", "Use System Settings")),
                        CustomizeChoice("Light", t("theme_light", "Light")),
                        CustomizeChoice("Dark", t("theme_dark", "Dark"))
                    )
                ) { SettingsHelper.saveThemeMode(it); AppState.setThemeMode(it); AppState.tickTabRefresh(); revision++ }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
    pickerTitle?.let {
        BottomPicker(
            title = it,
            items = pickerItems,
            selected = pickerSelected,
            onDismiss = { pickerTitle = null; pickerPreview = null },
            onPreview = pickerPreview
        ) { id ->
            pickerSelected = id
            pickerAction(id)
            revision++
            pickerTitle = null
            pickerPreview = null
        }
    }
}

@Composable
private fun CustomizeAccordion(
    id: String,
    title: String,
    @DrawableRes iconRes: Int,
    open: Boolean,
    onClick: () -> Unit
) {
    val c = LocalThemeColors.current; Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.cardDark)
            .border(1.dp, c.borderSoft, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(c.tintSoft)
                .border(1.dp, c.borderSoft, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = c.accentGold,
                modifier = Modifier.size(20.dp)
            )
        }; Text(
        title,
        color = c.textWhite,
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .weight(1f)
            .padding(horizontal = 14.dp)
    ); Text(if (open) "⌃" else "⌄", color = c.accentGold, fontSize = 17.sp)
    }
}

@Composable
private fun CustomizePanel(content: @Composable ColumnScope.() -> Unit) {
    val c = LocalThemeColors.current; Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(c.cardDark)
            .border(1.dp, c.borderSoft, RoundedCornerShape(16.dp))
            .padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content
    )
}

@Composable
private fun Subsection(title: String, compact: Boolean = false) {
    val c = LocalThemeColors.current; Text(
        title,
        color = c.accentGold,
        fontSize = if (compact) 12.sp else 14.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = if (compact) 1.sp else .7.sp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (compact) 8.dp else 12.dp, bottom = 2.dp, start = 4.dp)
    )
}

@Composable
private fun ChoiceCard(
    title: String, desc: String, value: String, hint: String = "", onClick: () -> Unit
) {
    val c = LocalThemeColors.current;
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl; Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(c.tintSubtle)
            .clickable(onClick = onClick)
            .padding(16.dp, 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title, color = c.textWhite, fontSize = 15.sp, fontWeight = FontWeight.Medium
            ); if (desc.isNotBlank()) Text(
            desc,
            color = c.textMuted,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 2.dp),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        ); Text(
            value,
            color = c.accentGold,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 6.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        ); if (hint.isNotBlank()) Text(
            hint,
            color = c.textMuted,
            fontSize = 10.sp,
            modifier = Modifier.padding(top = 4.dp),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        }; Text(
        if (rtl) "‹" else "›",
        color = c.accentGold.copy(alpha = .7f),
        fontSize = 22.sp,
        modifier = Modifier.padding(start = 12.dp)
    )
    }
}

@Composable
private fun ToggleCard(
    title: String,
    desc: String,
    value: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    val c = LocalThemeColors.current;
    var checked by remember(title) { mutableStateOf(value) }; LaunchedEffect(value) {
        checked = value
    }; Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else .5f)
            .clip(RoundedCornerShape(12.dp))
            .background(c.tintSubtle)
            .clickable(enabled = enabled) { checked = !checked; onChange(checked) }
            .padding(16.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                title,
                color = c.textWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            ); if (desc.isNotBlank()) Text(
            desc,
            color = c.textMuted,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 2.dp),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        }; Switch(
        checked = checked,
        onCheckedChange = { checked = it; onChange(it) },
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedTrackColor = c.accentGold,
            checkedThumbColor = c.textOnAccent,
            uncheckedTrackColor = c.tintSoft,
            uncheckedThumbColor = c.textMuted,
            uncheckedBorderColor = c.borderSoft
        )
    )
    }
}

@Composable
private fun TimingCard(
    titleKey: String,
    titleFallback: String,
    descKey: String,
    descFallback: String,
    key: String,
    t: (String, String) -> String,
    save: (String, Boolean) -> Unit
) {
    ToggleCard(
        t(titleKey, titleFallback),
        t(descKey, descFallback),
        PreferencesHelper.getBoolean(key, true)
    ) { save(key, it) }
}

@Composable
private fun TranslationChoice(
    title: String,
    desc: String,
    current: String,
    all: Boolean,
    t: (String, String) -> String,
    choose: (String, String, List<CustomizeChoice>, (String) -> Unit) -> Unit,
    onSave: (String) -> Unit
) {
    ChoiceCard(title, desc, translationLabel(current, t)) {
        choose(
            title,
            current,
            translationItems(current, all, t),
            onSave
        )
    }
}

@Composable
private fun QuranCard(
    t: (String, String) -> String,
    choose: (String, String, List<CustomizeChoice>, (String) -> Unit) -> Unit,
    changed: () -> Unit
) {
    val c = LocalThemeColors.current;
    val script = AppState.quranScript;
    val q = SettingsHelper.getQuranTranslationLang();
    val font = AppState.translationFont; Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, c.borderSoft, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ChoiceCard(
            t("quran_script_title", "Regional Quran Script"),
            t("quran_script_desc", "Choose the printed Quran style used for Arabic verses."),
            if (script == "uthmani") "Uthmani (Hafs)" else "South Asia (IndoPak Nastaleeq)"
        ) {
            choose(
                t("quran_script_title", "Regional Quran Script"),
                script,
                listOf(
                    CustomizeChoice("uthmani", "Uthmani (Hafs)"),
                    CustomizeChoice("indopak", "South Asia (IndoPak Nastaleeq)")
                )
            ) { AppState.setQuranScript(it); changed() }
        }; Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(c.tintSubtle)
            .padding(12.dp)
    ) {
        Text(t("quran_script_preview", "Preview"), color = c.textMuted, fontSize = 11.sp); Text(
        if (script == "uthmani") "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ" else "بِسْمِ اللّٰهِ الرَّحْمٰنِ الرَّحِيْمِ",
        color = c.accentGold,
        fontSize = 25.sp,
        fontFamily = TypographyHelper.getQuranFontByScript(script),
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
    ); Text(
        if (script == "uthmani") "Recommended for Middle East and most regions" else "Recommended for Pakistan, India and Bangladesh",
        color = c.textMuted,
        fontSize = 10.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
    }; ChoiceCard(
        t("quran_translation_lang", "Quran Translation"),
        t("quran_translation_lang_desc", "Choose translation language for Quran"),
        translationLabel(q, t)
    ) {
        choose(
            t("quran_translation_lang", "Quran Translation"),
            q,
            translationItems(q, true, t)
        ) { SettingsHelper.saveQuranTranslationLang(it); changed() }
    }; ChoiceCard(
        t("translation_font", "Translation Font"),
        t("translation_font_desc", "Select the font used for translated text"),
        translationFontLabel(font)
    ) {
        choose(
            t("translation_font", "Translation Font"),
            font,
            fontItems(font)
        ) { AppState.setTranslationFont(it); changed() }
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BottomPicker(
    title: String,
    items: List<CustomizeChoice>,
    selected: String,
    onDismiss: () -> Unit,
    onPreview: ((String) -> Unit)? = null,
    onSelect: (String) -> Unit
) {
    val c = LocalThemeColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.cardDark,
        contentColor = c.textWhite,
        scrimColor = c.overlayDim,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Box(
                Modifier
                    .width(44.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(c.overlayDimSoft)
                    .align(Alignment.CenterHorizontally)
            )
            Text(
                title,
                color = c.textWhite,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(12.dp, 20.dp)
            )
            HorizontalDivider(color = c.borderSoft)
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items.forEach { item ->
                    val isSelected = item.id == selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) c.tintSoft else Color.Transparent)
                            .clickable { onSelect(item.id) }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (onPreview != null) {
                            Box(
                                Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(c.tintSubtle)
                                    .border(1.dp, c.borderSoft, CircleShape)
                                    .clickable { onPreview(item.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("▶", color = c.accentGold, fontSize = 14.sp)
                            }
                            Spacer(Modifier.width(14.dp))
                        } else {
                            Box(
                                Modifier
                                    .size(22.dp)
                                    .border(
                                        if (isSelected) 2.dp else 1.5.dp,
                                        if (isSelected) c.accentGold else c.borderStrong,
                                        CircleShape
                                    ), contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) Box(
                                    Modifier
                                        .size(10.dp)
                                        .background(c.accentGold, CircleShape)
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.label,
                                color = if (isSelected) c.accentGold else c.textWhite,
                                fontSize = 15.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                            if (item.subtitle.isNotBlank()) Text(
                                item.subtitle,
                                color = c.textMuted,
                                fontSize = 11.sp
                            )
                        }
                        if (isSelected && onPreview != null) {
                            Text(
                                "✓",
                                color = c.accentGold,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            Text(
                "Cancel",
                color = c.textWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.tintSoft)
                    .clickable(onClick = onDismiss)
                    .padding(14.dp)
            )
        }
    }
}

private fun pref(key: String, def: String) = PreferencesHelper.getString(key, def)
private fun eventLabel(id: String, t: (String, String) -> String) = when (id) {
    "sunni" -> t("event_perspective_sunni", "Sunni"); "shia" -> t(
        "event_perspective_shia",
        "Shia"
    ); "all" -> t(
        "event_perspective_all",
        "All traditions"
    ); else -> t("event_perspective_universal", "Universal only")
}

private fun eventItems(selected: String, t: (String, String) -> String) =
    listOf("all", "universal", "sunni", "shia").map { CustomizeChoice(it, eventLabel(it, t)) }

private fun translationLabel(id: String, t: (String, String) -> String) =
    if (id == "default" || id.isBlank()) t("lang_app_default", "App language") else t(
        "lang_$id",
        mapOf(
            "en" to "English",
            "ar" to "Arabic",
            "ur" to "اردو (Urdu)",
            "tr" to "Turkish",
            "bn" to "Bengali",
            "id" to "Indonesian",
            "zh" to "Chinese"
        )[id] ?: id.uppercase()
    )

private fun translationItems(selected: String, all: Boolean, t: (String, String) -> String) =
    listOf("default", "en", "ar", "ur", "tr", "bn", "id", "zh").filter { all || it != "zh" }
        .map { CustomizeChoice(it, translationLabel(it, t)) }

private fun fontLabel(id: String) = mapOf(
    "auto" to "Automatic",
    "uthmanic" to "QPC Hafs (Uthmani)",
    "indopak" to "Indo-Pak",
    "naskh" to "Naskh"
)[id] ?: id

private fun arabicFontItems(selected: String) =
    listOf("auto", "uthmanic", "indopak", "naskh").map { CustomizeChoice(it, fontLabel(it)) }

private fun translationFontLabel(id: String) = mapOf(
    "auto" to "Automatic",
    "system" to "System",
    "noto" to "Noto Sans",
    "serif" to "Serif"
)[id] ?: id

private fun fontItems(selected: String) =
    listOf("auto", "system", "noto", "serif").map { CustomizeChoice(it, translationFontLabel(it)) }

private fun soundLabel(id: String) = when (id) {
    "glass_tap" -> "Glass Tap"
    "light_chime" -> "Light Chime"
    "muted_bead" -> "Muted Bead"
    "soft_click" -> "Soft Click"
    "warm_knock" -> "Warm Knock"
    else -> id.replace('_', ' ').split(' ')
        .joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
}

private fun soundItems(t: (String, String) -> String) = listOf(
    CustomizeChoice(
        "glass_tap",
        t("sound_glass_tap_name", "Glass Tap"),
        t("sound_glass_tap_desc", "Glass tap sound")
    ),
    CustomizeChoice(
        "light_chime",
        t("sound_light_chime_name", "Light Chime"),
        t("sound_light_chime_desc", "Light chime sound")
    ),
    CustomizeChoice(
        "muted_bead",
        t("sound_muted_bead_name", "Muted Bead"),
        t("sound_muted_bead_desc", "Muted bead sound")
    ),
    CustomizeChoice(
        "soft_click",
        t("sound_soft_click_name", "Soft Click"),
        t("sound_soft_click_desc", "Soft click sound")
    ),
    CustomizeChoice(
        "warm_knock",
        t("sound_warm_knock_name", "Warm Knock"),
        t("sound_warm_knock_desc", "Warm knock sound")
    )
)

private fun timeLabel(id: String, t: (String, String) -> String) = when (id.lowercase()) {
    "12h" -> t("time_format_12h", "12 hour"); "24h" -> t(
        "time_format_24h",
        "24 hour"
    ); else -> t("time_format_system", "Use System Settings")
}

private fun themeModeLabel(id: String, t: (String, String) -> String) = when (id.lowercase()) {
    "light" -> t("theme_light", "Light"); "dark" -> t(
        "theme_dark",
        "Dark"
    ); else -> t("theme_system", "Use System Settings")
}

private val harmonyThemeKeys = mapOf(
    "sirat" to ("theme_emerald" to "theme_emerald_desc"),
    "charcoal" to ("theme_charcoal" to "theme_charcoal_desc"),
    "sky" to ("theme_sky" to "theme_sky_desc"),
    "amethyst" to ("theme_amethyst" to "theme_amethyst_desc"),
    "rose" to ("theme_rose" to "theme_rose_desc"),
    "cobalt" to ("theme_cobalt" to "theme_cobalt_desc"),
    "navy" to ("theme_navy" to "theme_navy_desc"),
    "violet" to ("theme_violet" to "theme_violet_desc"),
    "lime" to ("theme_lime" to "theme_lime_desc"),
    "teal" to ("theme_teal" to "theme_teal_desc"),
    "pine" to ("theme_pine" to "theme_pine_desc"),
    "olive" to ("theme_olive" to "theme_olive_desc"),
    "sunflower" to ("theme_sunflower" to "theme_sunflower_desc"),
    "sand" to ("theme_sand" to "theme_sand_desc"),
    "umber" to ("theme_umber" to "theme_umber_desc"),
    "wine" to ("theme_wine" to "theme_wine_desc"),
    "mustard" to ("theme_mustard" to "theme_mustard_desc"),
    "coral" to ("theme_coral" to "theme_coral_desc"),
    "crimson" to ("theme_crimson" to "theme_crimson_desc"),
    "tangerine" to ("theme_tangerine" to "theme_tangerine_desc")
)

private fun themeName(id: String, t: (String, String) -> String): String {
    val key = harmonyThemeKeys[id.lowercase()]?.first ?: return id; return t(
        key,
        id.replaceFirstChar { it.uppercase() })
}

private fun themeDescription(id: String): String {
    val key = harmonyThemeKeys[id.lowercase()]?.second
        ?: return "Classic Sirat appearance"; return key.replace("theme_", "").replace("_desc", "")
        .replace("_", " ").replaceFirstChar { it.uppercase() } + " theme"
}
