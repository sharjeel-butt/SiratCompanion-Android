package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.annotation.DrawableRes
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.provider.Settings
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.content.pm.PackageManager
import androidx.compose.runtime.DisposableEffect
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.backup.UserBackupService
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.Breakpoints
import com.siratcompanion.android.core.currentBreakpoint
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.hijricalendar.HijriCalendarHelper
import com.siratcompanion.android.hijricalendar.MAX_HIJRI_OFFSET
import com.siratcompanion.android.hijricalendar.stepHijriOffset
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.location.LocationProvider
import com.siratcompanion.android.location.LocationCache
import com.siratcompanion.android.prayer.AsrShadowRule
import com.siratcompanion.android.prayer.CalculationMethod
import com.siratcompanion.android.prayer.PrayerOffsetsHelper
import com.siratcompanion.android.prayer.OffsetKey
import com.siratcompanion.android.prayer.HighLatitudeRule
import com.siratcompanion.android.settings.LocationMode
import com.siratcompanion.android.settings.CalculationSource
import com.siratcompanion.android.settings.NotificationsSettings
import com.siratcompanion.android.settings.PrayerOffsets
import com.siratcompanion.android.settings.PickerItem
import com.siratcompanion.android.settings.SettingsHelper
import com.siratcompanion.android.ui.theme.LocalThemeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date

/**
 * Settings, condensed from `pages/SettingsPage.ets` (80 KB).
 *
 * The original is a category accordion with ~40 rows, each opening its own
 * picker. This port keeps the same settings and the same façade
 * ([SettingsHelper]) but flattens the accordion into one scrollable list with
 * inline dropdowns — the interaction is shorter and every value still routes
 * through the same setter, so behaviour is identical.
 *
 * Sections: Appearance · Language · Location · Calculation · Calendar ·
 * Notifications.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(modifier: Modifier = Modifier, onNavigate: (String) -> Unit = {}, initialCategory: String = "Location") {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    var expandedCategory by remember(initialCategory) { mutableStateOf<String?>(initialCategory) }
    var showPrayerOffsets by remember { mutableStateOf(false) }
    var notificationDiagnostic by remember { mutableStateOf<String?>(null) }
    var calculationSourceNotice by remember { mutableStateOf<String?>(null) }
    var showBatteryOptimizationDialog by remember { mutableStateOf(false) }
    val localize: (String) -> String = { key -> strings.t(key) }

    // Values that live behind suspending getters.
    var locationModeLabel by remember { mutableStateOf("") }
    var notifSettings by remember { mutableStateOf(NotificationsSettings(false, 10, true, true, true, true, true)) }
    var prayerOffsets by remember { mutableStateOf(PrayerOffsetsHelper.ZERO) }
    var calendarTypeLabel by remember { mutableStateOf("") }
    var methodLabel by remember { mutableStateOf("") }
    var asrLabel by remember { mutableStateOf("") }
    var highLatLabel by remember { mutableStateOf("") }

    var currentMethod by remember { mutableStateOf(CalculationMethod.KARACHI) }
    var currentAsr by remember { mutableStateOf(AsrShadowRule.STANDARD) }
    var currentHighLat by remember { mutableStateOf(HighLatitudeRule.NONE) }
    var currentCalendarType by remember { mutableStateOf("UmmAlQura") }
    var currentSource by remember { mutableStateOf(CalculationSource.LOCAL) }

    suspend fun reload() = withContext(Dispatchers.IO) {
        runCatching {
            // One façade call returns the whole calculation trio, so the pickers
            // and their labels can never disagree with what is persisted.
            val loadedSettings = SettingsHelper.loadAll()
            val locationMode = SettingsHelper.getLocationMode()
            val notif = SettingsHelper.getNotificationSettings()
            val highLat = SettingsHelper.getHighLatRule()
            val calendarType = SettingsHelper.getHijriCalendarType()
            val offsets = SettingsHelper.getPrayerOffsets()

            withContext(Dispatchers.Main) {
                currentMethod = loadedSettings.method
                currentAsr = loadedSettings.asr
                currentSource = if (loadedSettings.source == CalculationSource.API) {
                    SettingsHelper.saveSource(CalculationSource.LOCAL)
                    CalculationSource.LOCAL
                } else loadedSettings.source
                prayerOffsets = offsets
                currentHighLat = highLat
                currentCalendarType = calendarType

                locationModeLabel = SettingsHelper.getLocationModeLabel(locationMode, localize)
                notifSettings = notif
                calendarTypeLabel = SettingsHelper.getHijriCalendarTypeLabel(calendarType, localize)
                methodLabel = SettingsHelper.getCalcMethodLabel(loadedSettings.method, localize)
                asrLabel = SettingsHelper.getAsrRuleLabel(loadedSettings.asr, localize)
                highLatLabel = SettingsHelper.getHighLatRuleLabel(highLat, localize)
            }
        }
    }

    val settingsRevision = PreferencesHelper.revision
    LaunchedEffect(settingsRevision) {
        reload()
    }

    val appearanceSection: @Composable () -> Unit = {
        Column(Modifier.testTag("settings_appearance_section"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ---------------- Appearance ----------------
                SectionHeader(strings.t("category_appearance"))
                TextRow(
                    label = strings.t("category_ui_customization"),
                    value = "›",
                    hint = strings.t("theme_preset"),
                    onClick = { onNavigate("customize") }
                )
                PickerRow(
                    label = strings.t("theme_preset"),
                    value = SettingsHelper.getAppThemeLabel(AppState.appTheme, localize),
                    options = SettingsHelper.buildAppThemePickerItems(AppState.appTheme, localize),
                    onSelect = { id ->
                        SettingsHelper.saveAppTheme(id)
                        AppState.setAppTheme(id)
                    }
                )
                PickerRow(
                    label = strings.t("dark_mode"),
                    value = SettingsHelper.getThemeModeLabel(AppState.themeMode, localize),
                    options = SettingsHelper.buildThemePickerItems(AppState.themeMode, localize),
                    onSelect = { id ->
                        SettingsHelper.saveThemeMode(id)
                        AppState.setThemeMode(id)
                    }
                )
        }
    }
    val languageSection: @Composable () -> Unit = {
        Column(Modifier.testTag("settings_language_section"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ---------------- Language ----------------
                SectionHeader(strings.t("language"))
                PickerRow(
                    label = strings.t("language"),
                    value = com.siratcompanion.android.i18n.L.getLanguageLabel(AppState.language),
                    options = com.siratcompanion.android.i18n.AppLanguage.SUPPORTED.map { lang ->
                        PickerItem(lang.code, lang.displayLabel, lang.code == AppState.language)
                    },
                    onSelect = { lang ->
                        SettingsHelper.saveLanguage(
                            lang,
                            com.siratcompanion.android.i18n.L::resolveOverride,
                            com.siratcompanion.android.i18n.L::applySystemLanguage
                        )
                        AppState.setLanguage(lang)
                    }
                )
        }
    }
    val locationSection: @Composable () -> Unit = {
        Column(Modifier.testTag("settings_location_section"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ---------------- Location ----------------
                SectionHeader(strings.t("category_location"))
                SettingsLocationContent(
                    modeLabel = locationModeLabel,
                    onChanged = { scope.launch { reload() } }
                )
        }
    }
    val calculationSection: @Composable () -> Unit = {
        Column(Modifier.testTag("settings_calculation_section"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ---------------- Calculation ----------------
                SectionHeader(strings.t("category_prayer_times"))
                PickerRow(
                    label = strings.t("convention"),
                    value = methodLabel,
                    options = SettingsHelper.buildMethodPickerItems(currentMethod, localize),
                    onSelect = { id ->
                        CalculationMethod.fromValue(id)?.let { method ->
                            SettingsHelper.saveMethod(method)
                            AppState.bump(com.siratcompanion.android.core.StorageKeys.CALC_SETTINGS_VERSION)
                        }
                    }
                )
                PickerRow(
                    label = strings.t("madhab"),
                    value = asrLabel,
                    options = SettingsHelper.buildAsrPickerItems(currentAsr, localize),
                    onSelect = { id ->
                        val rule = AsrShadowRule.fromValue(id.toIntOrNull() ?: 1)
                        SettingsHelper.saveAsrRule(rule)
                        AppState.bump(com.siratcompanion.android.core.StorageKeys.CALC_SETTINGS_VERSION)
                    }
                )
                PickerRow(
                    label = "Source",
                    value = SettingsHelper.getCalcSourceLabel(currentSource, localize),
                    options = SettingsHelper.buildSourcePickerItems(currentSource, localize),
                    onSelect = { id ->
                        val selectedSource = CalculationSource.fromValue(id)
                        calculationSourceNotice = if (selectedSource == CalculationSource.API) {
                            "API (Online) is coming soon. Local calculation will continue to be used."
                        } else null
                        currentSource = CalculationSource.LOCAL
                        SettingsHelper.saveSource(CalculationSource.LOCAL)
                        AppState.bump(com.siratcompanion.android.core.StorageKeys.CALC_SETTINGS_VERSION)
                    }
                )
                calculationSourceNotice?.let { notice ->
                    Text(notice, color = colors.accentGold, fontSize = 11.sp, lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(colors.tintSubtle).padding(horizontal = 12.dp, vertical = 10.dp))
                }
                TextRow(
                    label = "Prayer Offsets",
                    value = if (prayerOffsets == PrayerOffsetsHelper.ZERO) "" else "Adjusted",
                    hint = "Manually shift calculated timings",
                    onClick = { showPrayerOffsets = !showPrayerOffsets }
                )
                if (showPrayerOffsets) {
                    PrayerOffsetsEditor(prayerOffsets) { updated ->
                        prayerOffsets = updated
                        scope.launch { SettingsHelper.saveAllOffsets(updated) }
                    }
                }
                TextRow(
                    label = "Advanced Calculation",
                    value = "",
                    hint = "Rounding Method · Midnight Method · High Latitude",
                    onClick = { onNavigate("advanced-calculation") }
                )
        }
    }
    val calendarSection: @Composable () -> Unit = {
        Column(Modifier.testTag("settings_calendar_section"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ---------------- Calendar ----------------
                SectionHeader(strings.t("title_hijri_calendar"))
                PickerRow(
                    label = "Calendar Type",
                    value = calendarTypeLabel,
                    options = SettingsHelper.buildHijriCalendarTypePickerItems(currentCalendarType, localize),
                    onSelect = { id ->
                        SettingsHelper.saveHijriCalendarType(id)
                        AppState.bump(com.siratcompanion.android.core.StorageKeys.HIJRI_CALENDAR_VERSION)
                    }
                )
                StepperRow(
                    label = strings.t("hijri_offset"),
                    value = AppState.hijriOffset.toString(),
                    onMinus = { AppState.setHijriOffset(stepHijriOffset(AppState.hijriOffset, -1)) },
                    onPlus = { AppState.setHijriOffset(stepHijriOffset(AppState.hijriOffset, 1)) },
                    canMinus = AppState.hijriOffset > -MAX_HIJRI_OFFSET,
                    canPlus = AppState.hijriOffset < MAX_HIJRI_OFFSET
                )
        }
    }
    val notificationsSection: @Composable () -> Unit = {
        Column(Modifier.testTag("settings_notifications_section"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ToggleRow("Enable Notifications", notifSettings.masterEnabled) { value ->
                notifSettings = notifSettings.copy(masterEnabled = value)
                notificationDiagnostic = null
                scope.launch {
                    SettingsHelper.saveNotifMaster(value)
                    com.siratcompanion.android.prayer.PrayerReminderService.rescheduleAllAsync(com.siratcompanion.android.SiratApplication.instance)
                    if (value) {
                        val app = com.siratcompanion.android.SiratApplication.instance
                        val permissionGranted = android.os.Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(app, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        val notificationsEnabled = androidx.core.app.NotificationManagerCompat.from(app).areNotificationsEnabled()
                        val powerManager = app.getSystemService(android.os.PowerManager::class.java)
                        if (permissionGranted && notificationsEnabled && !powerManager.isIgnoringBatteryOptimizations(app.packageName)) showBatteryOptimizationDialog = true
                    }
                }
            }
            if (notifSettings.masterEnabled) {
                Button(onClick = {
                    val app = com.siratcompanion.android.SiratApplication.instance
                    if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(app, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        notificationDiagnostic = "Notification permission is disabled. Enable it in Android app settings."
                        app.startActivity(LocationProvider.appSettingsIntent(app))
                    } else if (!androidx.core.app.NotificationManagerCompat.from(app).areNotificationsEnabled()) {
                        notificationDiagnostic = "Notifications are disabled for Sirat Companion in Android settings."
                        app.startActivity(LocationProvider.appSettingsIntent(app))
                    } else {
                        com.siratcompanion.android.prayer.reminder.ReminderScheduler.postNotification(app, "fajr", "settings_test_${System.currentTimeMillis()}")
                        notificationDiagnostic = "Test notification sent."
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Send Test Notification") }
                notificationDiagnostic?.let { Text(it, color = colors.textMuted, fontSize = 11.sp, modifier = Modifier.padding(10.dp)) }
                StepperRow("Notify Before", "${notifSettings.beforeMinutes} min",
                    onMinus = { val n=(notifSettings.beforeMinutes-1).coerceAtLeast(0); notifSettings=notifSettings.copy(beforeMinutes=n); scope.launch { SettingsHelper.saveNotifBeforeMinutes(n); com.siratcompanion.android.prayer.PrayerReminderService.rescheduleAllAsync(com.siratcompanion.android.SiratApplication.instance) } },
                    onPlus = { val n=(notifSettings.beforeMinutes+1).coerceAtMost(60); notifSettings=notifSettings.copy(beforeMinutes=n); scope.launch { SettingsHelper.saveNotifBeforeMinutes(n); com.siratcompanion.android.prayer.PrayerReminderService.rescheduleAllAsync(com.siratcompanion.android.SiratApplication.instance) } }, canMinus=notifSettings.beforeMinutes>0, canPlus=notifSettings.beforeMinutes<60)
                Text("Prayer Reminders", color=colors.textWhite, fontSize=15.sp, fontWeight=FontWeight.Bold, modifier=Modifier.padding(top=8.dp))
                listOf("fajr" to "Fajr", "dhuhr" to "Dhuhr", "asr" to "Asr", "maghrib" to "Maghrib", "isha" to "Isha").forEach { (id,label) ->
                    val checked=when(id){"fajr"->notifSettings.fajrEnabled;"dhuhr"->notifSettings.dhuhrEnabled;"asr"->notifSettings.asrEnabled;"maghrib"->notifSettings.maghribEnabled;else->notifSettings.ishaEnabled}
                    ToggleRow(label,checked){value->
                        notifSettings=when(id){"fajr"->notifSettings.copy(fajrEnabled=value);"dhuhr"->notifSettings.copy(dhuhrEnabled=value);"asr"->notifSettings.copy(asrEnabled=value);"maghrib"->notifSettings.copy(maghribEnabled=value);else->notifSettings.copy(ishaEnabled=value)}
                        scope.launch { SettingsHelper.saveNotifPrayer(id,value); com.siratcompanion.android.prayer.PrayerReminderService.rescheduleAllAsync(com.siratcompanion.android.SiratApplication.instance) }
                    }
                }
                Text("Reminders are scheduled from your current settings and refreshed whenever a setting changes.", color=colors.textMuted, fontSize=11.sp, modifier=Modifier.padding(12.dp))
            }
        }
    }
    val setupSection: @Composable () -> Unit = {
        Column(Modifier.testTag("settings_setup_section"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ---------------- Setup ----------------
                SectionHeader(strings.t("title_settings"))
                TextRow(
                    label = "Progress",
                    value = "›",
                    hint = "Prayer streaks and monthly history",
                    onClick = { onNavigate("progress") }
                )
        }
    }

    if (showBatteryOptimizationDialog) AlertDialog(
        onDismissRequest = { showBatteryOptimizationDialog = false },
        title = { Text("Allow reliable prayer reminders") },
        text = { Text("Disable battery optimization for Sirat Companion so Android does not delay prayer notifications.") },
        dismissButton = { TextButton(onClick = { showBatteryOptimizationDialog = false }) { Text("Not now") } },
        confirmButton = { Button(onClick = {
            showBatteryOptimizationDialog = false
            val app = com.siratcompanion.android.SiratApplication.instance
            val intent = android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:${app.packageName}"))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { app.startActivity(intent) }.onFailure {
                app.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }) { Text("Continue") } }
    )
    val breakpoint = currentBreakpoint()
    val scrollState = rememberScrollState()
    LaunchedEffect(initialCategory) {
        if (initialCategory == "Prayer Times") {
            expandedCategory = "Prayer Times"
            scrollState.animateScrollTo(420)
        }
    }

    fun toggleCategory(key: String) {
        expandedCategory = if (expandedCategory == key) null else key
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
            .testTag("settings_root")
    ) {

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = Breakpoints.maxContentWidth(breakpoint).dp)
                .padding(
                    horizontal = if (Breakpoints.isTablet(breakpoint)) 28.dp else 14.dp,
                    vertical = 10.dp
                )
        ) {
            HarmonySettingsCategory(R.drawable.ic_pin, strings.t("category_location"), "Location", expandedCategory, ::toggleCategory) {
                locationSection()
            }
            HarmonySettingsCategory(R.drawable.ic_clock, strings.t("category_prayer_times"), "Prayer Times", expandedCategory, ::toggleCategory) {
                calculationSection()
            }
            HarmonySettingsCategory(R.drawable.ic_bell, strings.t("category_notifications"), "Notifications", expandedCategory, ::toggleCategory) {
                notificationsSection()
            }
            HarmonySettingsCategory(R.drawable.ic_hijri_type, strings.t("category_hijri_calendar"), "Hijri Calendar", expandedCategory, ::toggleCategory) {
                calendarSection()
            }
            HarmonySettingsCategory(R.drawable.ic_save, strings.t("category_backup_restore"), "Backup & Restore", expandedCategory, ::toggleCategory) {
                BackupRestoreCard()
            }
            HarmonySettingsCategory(R.drawable.ic_log, "Diagnostic Logs", "Logs", expandedCategory, ::toggleCategory) {
                SettingsLogsContent()
            }
            HarmonySettingsCategory(R.drawable.ic_info, strings.t("category_about"), "About", expandedCategory, ::toggleCategory) {
                SettingsAboutContent(onNavigate)
            }
            Spacer(Modifier.height(40.dp))
        }
    }

}


@Composable
private fun SettingsLocationContent(modeLabel: String, onChanged: () -> Unit) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferencesRevision = PreferencesHelper.revision
    var mode by remember { mutableStateOf(LocationMode.GPS) }
    var latitude by remember { mutableStateOf("") }
    var longitude by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("Not available") }
    var displayLatitude by remember { mutableStateOf("Not available") }
    var displayLongitude by remember { mutableStateOf("Not available") }
    var lastUpdatedAt by remember { mutableStateOf("Not available") }
    var status by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var showBackgroundLocationDialog by remember { mutableStateOf(false) }
    var backgroundLocationGranted by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    fun hasBackgroundLocationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    val foregroundPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.any { it } || LocationProvider.checkLocationPermission(context)
        if (granted) showBackgroundLocationDialog = true
        else status = strings.t("location_permission_required")
    }

    val backgroundPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        backgroundLocationGranted = granted || hasBackgroundLocationPermission()
        status = strings.t(
            if (backgroundLocationGranted) "background_location_enabled"
            else "background_location_not_enabled"
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                backgroundLocationGranted = hasBackgroundLocationPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun formatUpdatedAt(timestamp: Long): String = if (timestamp > 0L) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(timestamp))
    } else {
        "Not available"
    }

    fun updatePanel(name: String, lat: Double, lng: Double, timestamp: Long) {
        displayName = name.ifBlank { LocationProvider.UNKNOWN_LOCATION }
        displayLatitude = lat.toString()
        displayLongitude = lng.toString()
        lastUpdatedAt = formatUpdatedAt(timestamp)
    }

    suspend fun reloadLocationPanel() {
        mode = SettingsHelper.getLocationMode()
        val manual = SettingsHelper.getManualCoords()
        latitude = if (manual.lat == 0.0) "" else manual.lat.toString()
        longitude = if (manual.lng == 0.0) "" else manual.lng.toString()
        city = manual.cityName
        if (mode == LocationMode.MANUAL && (manual.lat != 0.0 || manual.lng != 0.0)) {
            updatePanel(manual.cityName, manual.lat, manual.lng, manual.refresh)
            return
        }
        val cached = LocationCache.load()
        if (cached != null) {
            updatePanel(cached.cityName, cached.latitude, cached.longitude, cached.lastRefreshTime)
        } else {
            displayName = when {
                !LocationProvider.checkLocationPermission(context) -> strings.t("location_permission_required")
                !LocationProvider.isLocationEnabled(context) -> strings.t("location_disabled")
                else -> strings.t("getting_location")
            }
            displayLatitude = "Not available"
            displayLongitude = "Not available"
            lastUpdatedAt = "Not available"
        }
    }

    LaunchedEffect(modeLabel, preferencesRevision) {
        reloadLocationPanel()
        if (mode == LocationMode.GPS && LocationCache.load() == null &&
            LocationProvider.checkLocationPermission(context) && LocationProvider.isLocationEnabled(context)
        ) {
            runCatching { LocationProvider.fetchLocationData(context) }
                .onSuccess { data ->
                    LocationCache.save(data.latitude, data.longitude, data.cityName)
                    reloadLocationPanel()
                    status = strings.t("location_updated")
                }
                .onFailure { error -> status = error.message ?: strings.t("unknown_error") }
        }
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(colors.cardDark).border(1.dp, colors.borderSoft, RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(strings.t("location_desc"), color = colors.textMuted, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(colors.tintMedium)
                    .border(1.dp, colors.borderStrong, RoundedCornerShape(10.dp))
                    .clickable(enabled = !refreshing) {
                        scope.launch {
                            refreshing = true
                            status = strings.t("getting_location")
                            if (!LocationProvider.checkLocationPermission(context)) {
                                status = strings.t("location_permission_required")
                                context.startActivity(LocationProvider.appSettingsIntent(context))
                            } else if (!LocationProvider.isLocationEnabled(context)) {
                                status = strings.t("location_disabled")
                                context.startActivity(LocationProvider.locationSettingsIntent())
                            } else {
                                runCatching { LocationProvider.fetchLocationData(context) }
                                    .onSuccess { data ->
                                        mode = LocationMode.GPS
                                        SettingsHelper.saveLocationMode(mode)
                                        LocationCache.save(data.latitude, data.longitude, data.cityName)
                                        reloadLocationPanel()
                                        status = strings.t("location_updated")
                                        onChanged()
                                    }
                                    .onFailure { status = it.message ?: strings.t("unknown_error") }
                            }
                            refreshing = false
                        }
                    }, contentAlignment = Alignment.Center
            ) { Text(if (refreshing) "…" else "↻", color = colors.accentGold, fontSize = 18.sp) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LocationModeButton(strings.t("gps"), mode == LocationMode.GPS, Modifier.weight(1f)) {
                mode = LocationMode.GPS
                SettingsHelper.saveLocationMode(mode)
                onChanged()
            }
            LocationModeButton(strings.t("manual_location"), mode == LocationMode.MANUAL, Modifier.weight(1f)) {
                mode = LocationMode.MANUAL
                SettingsHelper.saveLocationMode(mode)
                onChanged()
            }
        }
        if (mode == LocationMode.MANUAL) {
            Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(latitude, { latitude = it }, label = { Text(strings.t("latitude_hint")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(longitude, { longitude = it }, label = { Text(strings.t("longitude_hint")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(city, { city = it }, label = { Text(strings.t("city_optional")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(onClick = {
                    val lat = latitude.toDoubleOrNull()
                    val lng = longitude.toDoubleOrNull()
                    status = when {
                        lat == null || lat !in -90.0..90.0 -> strings.t("invalid_latitude")
                        lng == null || lng !in -180.0..180.0 -> strings.t("invalid_longitude")
                        else -> {
                            scope.launch {
                                val saved = SettingsHelper.saveManualCoords(lat, lng, city.trim())
                                SettingsHelper.saveLocationMode(LocationMode.MANUAL)
                                updatePanel(saved.cityName, saved.lat, saved.lng, saved.refresh)
                                status = strings.t("saved")
                                onChanged()
                            }
                            strings.t("saving")
                        }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(strings.t("save")) }
            }
        }
        if (mode == LocationMode.GPS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(12.dp))
                    .background(colors.tintSubtle).border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(strings.t("background_location_title"), color = colors.textWhite, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(
                        strings.t(if (backgroundLocationGranted) "background_location_enabled_desc" else "background_location_desc"),
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
                if (!backgroundLocationGranted) {
                    TextButton(onClick = {
                        if (LocationProvider.checkLocationPermission(context)) {
                            showBackgroundLocationDialog = true
                        } else {
                            foregroundPermissionLauncher.launch(LocationProvider.REQUIRED_PERMISSIONS.toTypedArray())
                        }
                    }) {
                        Text(strings.t("enable"), color = colors.accentGold)
                    }
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(12.dp))
                .background(colors.tintSubtle).padding(16.dp)
        ) {
            Text(strings.t("current_location"), color = colors.accentGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            LocationInfoField("Location Name", displayName)
            LocationInfoField("Latitude", displayLatitude)
            LocationInfoField("Longitude", displayLongitude)
            LocationInfoField("Last updated at", lastUpdatedAt)
            status?.let { Text(it, color = colors.textMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp)) }
        }
    }

    if (showBackgroundLocationDialog) {
        AlertDialog(
            onDismissRequest = { showBackgroundLocationDialog = false },
            title = { Text(strings.t("background_location_dialog_title")) },
            text = { Text(strings.t("background_location_dialog_message")) },
            dismissButton = {
                TextButton(onClick = { showBackgroundLocationDialog = false }) {
                    Text(strings.t("not_now"))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showBackgroundLocationDialog = false
                    if (!LocationProvider.checkLocationPermission(context)) {
                        status = strings.t("location_permission_required")
                    } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                        backgroundPermissionLauncher.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    } else {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }) { Text(strings.t("continue_action")) }
            }
        )
    }
}

@Composable
private fun LocationInfoField(label: String, value: String) {
    val colors = LocalThemeColors.current
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(label, color = colors.textMuted, fontSize = 11.sp, modifier = Modifier.widthIn(min = 104.dp))
        Text(value, color = colors.textWhite, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun LocationModeButton(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalThemeColors.current
    Box(
        modifier.clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.tintMedium else colors.tintSubtle)
            .border(1.dp, if (selected) colors.accentGold else colors.borderSoft, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(if (selected) "✓  $label" else label, color = if (selected) colors.accentGold else colors.textMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}


@Composable
private fun PrayerOffsetsEditor(offsets: PrayerOffsets, onChange: (PrayerOffsets) -> Unit) {
    val colors = LocalThemeColors.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.cardDark).padding(14.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("Shift timings in minutes (−60 to +60)", color=colors.textMuted, fontSize=11.sp)
        listOf("Fajr" to OffsetKey.FAJR, "Dhuhr" to OffsetKey.DHUHR, "Asr" to OffsetKey.ASR, "Maghrib" to OffsetKey.MAGHRIB, "Isha" to OffsetKey.ISHA).forEach { (label,key) ->
            val value=PrayerOffsetsHelper.get(offsets,key)
            StepperRow(label,PrayerOffsetsHelper.format(value), {onChange(PrayerOffsetsHelper.set(offsets,key,PrayerOffsetsHelper.clamp(value-1)))},{onChange(PrayerOffsetsHelper.set(offsets,key,PrayerOffsetsHelper.clamp(value+1)))},value>-60,value<60)
        }
        OutlinedButton(onClick={onChange(PrayerOffsetsHelper.ZERO)},modifier=Modifier.fillMaxWidth()){Text("Reset All Offsets")}
    }
}

@Composable
private fun BackupRestoreCard() {
    val colors = LocalThemeColors.current
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var askRestart by remember { mutableStateOf(false) }
    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) { UserBackupService.write(context, uri) }
            message = result.fold({ "Backup saved successfully." }, { it.message ?: "Backup failed." })
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) { UserBackupService.restore(context, uri) }
            result.onSuccess { askRestart = true }
                .onFailure { message = it.message ?: "Restore failed." }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HarmonyActionRow("▣", "Backup to File", "Save all your settings, prayer progress, and tasbih data to a file you can keep.") {
            val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            backupLauncher.launch("SiratBackup_${date}.json")
        }
        HarmonyActionRow("▣", "Restore from File", "Load a previously saved backup and replace all current data.") {
            restoreLauncher.launch(arrayOf("application/json", "text/json", "text/plain"))
        }
        Text("The backup does not include your diagnostic log or any device-specific identifiers.", color=colors.textMuted, fontSize=11.sp, fontStyle=androidx.compose.ui.text.font.FontStyle.Italic, modifier=Modifier.padding(horizontal=8.dp, vertical=4.dp))
        message?.let { Text(it, color=colors.textMuted, fontSize=11.sp, modifier=Modifier.padding(horizontal=8.dp)) }
    }
    if (askRestart) AlertDialog(
        onDismissRequest = { askRestart = false },
        title = { Text("Restart App") },
        text = { Text("Backup restored successfully. Restart the app now to apply all restored data?") },
        dismissButton = { TextButton(onClick={askRestart=false}) { Text("No") } },
        confirmButton = { Button(onClick={
            askRestart=false
            val launchIntent=context.packageManager.getLaunchIntentForPackage(context.packageName)
            launchIntent?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
            if(launchIntent!=null) context.startActivity(launchIntent)
            activity?.finishAffinity()
        }) { Text("Yes") } }
    )
}

@Composable
private fun HarmonyActionRow(icon:String,title:String,description:String,onClick:()->Unit){
    val colors=LocalThemeColors.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.tintSubtle).clickable(onClick=onClick).padding(horizontal=20.dp,vertical=20.dp),verticalAlignment=Alignment.CenterVertically){
        Text(icon,color=Color(0xFF19C463),fontSize=22.sp,modifier=Modifier.padding(end=16.dp))
        Column(Modifier.weight(1f)){Text(title,color=colors.textWhite,fontSize=17.sp,fontWeight=FontWeight.Medium);Text(description,color=colors.textMuted,fontSize=12.sp,lineHeight=16.sp,modifier=Modifier.padding(top=3.dp))}
        Text("›",color=Color(0xFF19C463),fontSize=24.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsLogsContent() {
    val colors = LocalThemeColors.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var revision by remember { mutableStateOf(0) }
    var exportMessage by remember { mutableStateOf<String?>(null) }
    fun fullLogText(): String = AppLogger.logFile()?.takeIf { it.exists() }?.readText().orEmpty()
        .ifBlank { AppLogger.recentLines(Int.MAX_VALUE).joinToString("\n") }
        .ifBlank { "No diagnostic entries yet." }
    fun visibleLogText(): String {
        val allLines = fullLogText().lineSequence().toList()
        return allLines.takeLast(500).joinToString("\n")
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter(Charsets.UTF_8).use {
                    it.write(fullLogText())
                }
            }.onSuccess { exportMessage = "Diagnostic log exported." }
                .onFailure { exportMessage = it.message ?: "Log export failed." }
        }
    }
    Text("View, copy, clear, or export the app log file",color=colors.textMuted,fontSize=12.sp,modifier=Modifier.padding(bottom=8.dp))
    HarmonyActionRow("▤","Diagnostic Logs","View, copy, clear, or export the app log file"){open=true}
    if(open) ModalBottomSheet(onDismissRequest={open=false},containerColor=colors.cardDark,shape=RoundedCornerShape(topStart=30.dp,topEnd=30.dp)){
        val text=remember(revision){visibleLogText()}
        Column(Modifier.fillMaxWidth().heightIn(max=760.dp).padding(horizontal=24.dp,vertical=8.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){Text("▤",color=Color(0xFF19C463),fontSize=25.sp);Text("Diagnostic Logs",color=colors.textWhite,fontSize=22.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f).padding(start=16.dp));Text("×",color=colors.textMuted,fontSize=28.sp,modifier=Modifier.clickable{open=false}.padding(8.dp))}
            Text(AppLogger.logFile()?.absolutePath.orEmpty(),color=colors.textMuted,fontSize=11.sp,maxLines=2,modifier=Modifier.padding(vertical=10.dp))
            HorizontalDivider(color=colors.borderSoft)
            Box(Modifier.fillMaxWidth().weight(1f).padding(vertical=14.dp).clip(RoundedCornerShape(14.dp)).background(colors.tintSubtle).border(1.dp,colors.borderSoft,RoundedCornerShape(14.dp)).verticalScroll(rememberScrollState()).padding(18.dp)){Text(text,color=colors.textWhite,fontSize=12.sp,lineHeight=18.sp)}
            Text("Showing the latest 500 lines",color=colors.textMuted,fontSize=11.sp,modifier=Modifier.padding(bottom=10.dp))
            Row(Modifier.fillMaxWidth().padding(bottom=18.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Button(onClick={clipboard.setText(AnnotatedString(text))},modifier=Modifier.weight(1f).height(48.dp),shape=RoundedCornerShape(12.dp)){Text("Copy",maxLines=1)}
                Button(onClick={
                    val date=SimpleDateFormat("yyyy-MM-dd",Locale.US).format(Date())
                    exportLauncher.launch("SiratDiagnosticLog_${date}.txt")
                },modifier=Modifier.weight(1f).height(48.dp),shape=RoundedCornerShape(12.dp)){Text("Export",maxLines=1)}
                Button(onClick={AppLogger.clear();revision++;exportMessage="Diagnostic log cleared."},modifier=Modifier.weight(1f).height(48.dp),shape=RoundedCornerShape(12.dp),colors=androidx.compose.material3.ButtonDefaults.buttonColors(containerColor=colors.tintSoft)){Text("Clear",color=colors.textWhite,maxLines=1)}
            }
            exportMessage?.let { Text(it,color=colors.textMuted,fontSize=11.sp,modifier=Modifier.padding(bottom=12.dp)) }
        }
    }
}

@Composable
private fun SettingsAboutContent(onNavigate: (String) -> Unit) {
    val colors = LocalThemeColors.current
    val context = LocalContext.current
    val info = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull() }
    val version = info?.versionName ?: "Unknown"
    val code = if (android.os.Build.VERSION.SDK_INT >= 28) info?.longVersionCode?.toString()
        else @Suppress("DEPRECATION") info?.versionCode?.toString()

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(colors.cardDark).border(1.dp, colors.borderSoft, RoundedCornerShape(16.dp))
            .padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(com.siratcompanion.android.R.drawable.ic_launcher_foreground),
            contentDescription = "Sirat Companion logo",
            modifier = Modifier.size(82.dp).clip(RoundedCornerShape(22.dp)),
            contentScale = ContentScale.Fit
        )
        Text("Sirat Companion", color = colors.textWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
        Text("Prayer, Quran and daily worship companion", color = colors.textMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp, bottom = 16.dp))

        AboutInfoLine("Version", version)
        AboutInfoLine("Build", code ?: "Unknown")
        AboutInfoLine("Package", context.packageName)
        AboutInfoLine("Developer", "Sharjeel Idris")
        AboutInfoLine("Platform", "Android")

        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(colors.borderSoft))
        AboutActionLine("Feature requests and issues") {
            openExternalUrl(
                context,
                "https://github.com/sharjeel-butt/SiratCompanion-Android/issues"
            )
        }

        AboutActionLine("Telegram channel") {
            openExternalUrl(
                context,
                "https://t.me/siratcompanionhos"
            )
        }
        AboutActionLine("Privacy Policy") { onNavigate("privacy") }
        AboutActionLine("Data Sources & Licenses") { onNavigate("licenses") }
    }
}

@Composable
private fun AboutInfoLine(label: String, value: String) {
    val colors = LocalThemeColors.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = colors.textMuted,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.width(92.dp)
        )
        Text(
            text = value,
            color = colors.textWhite,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun openExternalUrl(
    context: android.content.Context,
    url: String
) {
    val intent = android.content.Intent(
        android.content.Intent.ACTION_VIEW,
        android.net.Uri.parse(url)
    )

    runCatching {
        context.startActivity(intent)
    }
}

@Composable
private fun AboutActionLine(label: String, onClick: () -> Unit) {
    val colors = LocalThemeColors.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = colors.accentGold, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Text("›", color = colors.accentGold, fontSize = 16.sp)
    }
}


@Composable
private fun HarmonySettingsCategory(
    @DrawableRes iconRes: Int,
    title: String,
    key: String,
    expandedCategory: String?,
    toggle: (String) -> Unit,
    content: @Composable () -> Unit
) {
    val colors = LocalThemeColors.current
    val open = expandedCategory == key
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.cardDark)
            .border(1.dp, colors.borderSoft, RoundedCornerShape(16.dp)).clickable { toggle(key) }
            .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(colors.tintSoft)
                .border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = colors.accentGold,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(title, color = colors.textWhite, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(horizontal = 14.dp), maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            Text(if (open) "⌃" else "⌄", color = colors.accentGold, fontSize = 17.sp)
        }
        if (open) {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp))
                .background(colors.cardDark).border(1.dp, colors.borderSoft, RoundedCornerShape(16.dp))
                .padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    val colors = LocalThemeColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp, end = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(colors.accentGold))
        Text(
            text = title,
            color = colors.accentGold,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp,
            modifier = Modifier.padding(start = 8.dp)
        )
        Box(Modifier.weight(1f).padding(start = 10.dp).height(1.dp).background(colors.accentGold.copy(alpha = 0.20f)))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickerRow(
    label: String,
    value: String,
    options: List<PickerItem>,
    onSelect: (String) -> Unit
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var expanded by remember { mutableStateOf(false) }
    var selectedId by remember(label) { mutableStateOf(options.firstOrNull { it.selected }?.id.orEmpty()) }
    var selectedLabel by remember(label) { mutableStateOf(value) }
    LaunchedEffect(value, options) {
        selectedId = options.firstOrNull { it.selected }?.id ?: selectedId
        selectedLabel = value
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.tintSubtle)
            .clickable { expanded = true }.padding(16.dp, 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = colors.textWhite, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(selectedLabel, color = colors.accentGold, fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(if (isRtl) "‹" else "›", color = colors.accentGold.copy(alpha = .7f),
            fontSize = 22.sp, modifier = Modifier.padding(start = 12.dp))
    }
    if (expanded) {
        ModalBottomSheet(onDismissRequest = { expanded = false }, containerColor = colors.cardDark,
            contentColor = colors.textWhite, scrimColor = colors.overlayDim,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Box(Modifier.widthIn(min = 44.dp).height(4.dp).clip(CircleShape)
                    .background(colors.overlayDimSoft).align(Alignment.CenterHorizontally))
                Text(label, color = colors.textWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(12.dp, 20.dp))
                HorizontalDivider(color = colors.borderSoft)
                Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    options.forEach { item ->
                        val selected = item.id == selectedId
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (selected) colors.tintSoft else Color.Transparent)
                            .clickable {
                                selectedId = item.id
                                selectedLabel = item.label
                                onSelect(item.id)
                                expanded = false
                            }.padding(20.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(22.dp).border(if (selected) 2.dp else 1.5.dp,
                                if (selected) colors.accentGold else colors.borderStrong, CircleShape),
                                contentAlignment = Alignment.Center) {
                                if (selected) Box(Modifier.size(10.dp).background(colors.accentGold, CircleShape))
                            }
                            Text(item.label, color = if (selected) colors.accentGold else colors.textWhite,
                                fontSize = 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f).padding(start = 14.dp), maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Text(strings.t("cancel"), color = colors.textWhite, fontSize = 15.sp,
                    fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp).clip(RoundedCornerShape(12.dp))
                        .background(colors.tintSoft).clickable { expanded = false }.padding(14.dp))
            }
        }
    }
}

@Composable
private fun TextRow(
    label: String,
    value: String,
    hint: String? = null,
    onClick: (() -> Unit)? = null
) {
    val colors = LocalThemeColors.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.tintSubtle)
            
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                color = colors.textWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2
            )
            if (!hint.isNullOrEmpty()) {
                Text(
                    text = hint,
                    color = colors.textMuted,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (value.isNotEmpty()) {
                Text(
                    text = value,
                    color = colors.accentGold,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
        if (onClick != null) {
            Text(
                text = if (isRtl) "‹" else "›",
                color = colors.accentGold.copy(alpha = 0.7f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    canMinus: Boolean,
    canPlus: Boolean
) {
    val colors = LocalThemeColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.tintSubtle)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = colors.textWhite,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier.widthIn(min = 120.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            StepChip("−", canMinus, onMinus)
            Text(
                text = value,
                color = colors.accentGold,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 12.dp),
                maxLines = 1
            )
            StepChip("+", canPlus, onPlus)
        }
    }
}

@Composable
private fun StepChip(text: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalThemeColors.current
    Box(
        Modifier
            .size(48.dp)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(if (enabled) colors.tintMedium else colors.tintSubtle.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center
        ) {
            Text(text, color = if (enabled) colors.textWhite else colors.textMuted, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = LocalThemeColors.current
    var localChecked by remember(label) { mutableStateOf(checked) }
    LaunchedEffect(checked) { localChecked = checked }

    fun update(next: Boolean) {
        localChecked = next
        onCheckedChange(next)
    }

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.tintSubtle)
            .clickable { update(!localChecked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = colors.textWhite,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Switch(
            checked = localChecked,
            modifier = Modifier.widthIn(min = 52.dp),
            onCheckedChange = { update(it) },
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.textOnAccent,
                checkedTrackColor = colors.accentGold,
                checkedBorderColor = colors.accentGold,
                uncheckedThumbColor = colors.textMuted,
                uncheckedTrackColor = colors.tintSoft,
                uncheckedBorderColor = colors.borderSoft
            )
        )
    }
}
