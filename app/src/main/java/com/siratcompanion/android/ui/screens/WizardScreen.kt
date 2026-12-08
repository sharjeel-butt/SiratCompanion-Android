// app/src/main/java/com/siratcompanion/android/ui/screens/WizardScreen.kt
//
// Ported 1:1 from entry/src/main/ets/pages/WizardPage.ets.
//
// ============================================================================
// SHAPE OF THE PORT
// ============================================================================
//
// ArkTS `@State` fields -> Compose `remember { mutableStateOf(...) }` locals in
// `WizardScreen`. The single `@State step` still drives everything: TOTAL_STEPS
// is 6 and every step is a branch of one `when`.
//
// | WizardPage.ets                        | here                              |
// |---------------------------------------|-----------------------------------|
// | `tr(key)` / `L.get(key, lang)`         | `LocalWizardText` -> `L.get`      |
// | `.direction(isRtl ? Rtl : Ltr)`        | `LocalLayoutDirection` provided   |
// | `Scroll { ... }` + `layoutWeight(1)`   | `verticalScroll` + `weight(1f)`   |
// | `PickerOverlay(...)` bottom sheet      | `PickerOverlay` in-tree overlay   |
// | `promptAction.showDialog`              | `AlertDialog` (`MessageDialog`)   |
// | `promptAction.showToast`               | `Toast`                           |
// | `router.replaceUrl('pages/MainTabs')`  | `onFinish()` (navigation is the    |
// |                                        | caller's; the wizard owns none)    |
// | `@StorageLink` watchers                | `LocalStrings` + `AppState`, whose |
// |                                        | revision the app root observes     |
//
// The screen renders full-screen (no Scaffold), so it can be dropped straight
// into the navigation graph as the first-launch destination.
//
// ============================================================================
// PERSISTED WRITES — each step writes the moment the user acts, exactly as the
// source does (the wizard is a live preview, not a form submitted at the end)
// ============================================================================
//
//  0 Language      SettingsHelper.saveLanguage(raw, L::resolveOverride,
//                                                L::applySystemLanguage)
//                  -> app_language_override (raw pick) + app_language (resolved)
//                  + L.applySystemLanguage; then reschedules reminders for the
//                  new language (NotificationHelper.scheduleRescheduleNow in the
//                  source -> PrayerReminderService.rescheduleAllAsync).
//  2 Theme         SettingsHelper.saveAppTheme(preset) -> app_theme_preset
//  3 Location GPS  LocationCache.save(lat, lng, city) -> gps_lat/gps_lng/gps_city
//                  + gps_refresh, then saveLocationMode(GPS) -> location_mode
//    "use default" LocationCache.save(FALLBACK_LOCATION) + saveLocationMode(GPS)
//    Manual        saveManualCoords(lat, lng, city) -> manual_lat/manual_lng/
//                  manual_city/manual_refresh, then saveLocationMode(Manual)
//  4 Convention    saveMethod / saveAsrRule / saveSource -> calc_method /
//                  asr_rule / calc_source
//  5 Notifications saveNotifMaster(true) -> notif_master, then
//                  PrayerReminderService.rescheduleAll
//  finish          SettingsHelper.markWizardCompleted() -> wizard_completed
//
// ============================================================================
// LOCALISATION
// ============================================================================
//
// Every user-visible string is a catalogue key resolved through `L.get(key, tag)`
// (`res/values*/strings_hos.xml`). `tag` follows `LocalStrings` (the app root's
// `ProvideStrings`) and is overridden locally for the one frame it takes the
// root to react to a language pick, so the whole wizard re-renders immediately
// even when it is hosted without that provider.

package com.siratcompanion.android.ui.screens

import android.Manifest
import android.app.Activity
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.Breakpoints
import com.siratcompanion.android.core.currentBreakpoint
import com.siratcompanion.android.i18n.AppLanguage
import com.siratcompanion.android.i18n.L
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.legal.PrivacyPolicyProvider
import com.siratcompanion.android.location.FALLBACK_LOCATION
import com.siratcompanion.android.location.LocationCache
import com.siratcompanion.android.location.LocationException
import com.siratcompanion.android.location.LocationProvider
import com.siratcompanion.android.location.LocationRequestMode
import com.siratcompanion.android.prayer.AsrShadowRule
import com.siratcompanion.android.prayer.CalculationMethod
import com.siratcompanion.android.prayer.PrayerReminderService
import com.siratcompanion.android.settings.CalculationSource
import com.siratcompanion.android.settings.LocationMode
import com.siratcompanion.android.settings.PickerItem
import com.siratcompanion.android.settings.SettingsHelper
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.PageTheme
import com.siratcompanion.android.ui.theme.Theme
import com.siratcompanion.android.ui.theme.ThemeColors
import com.siratcompanion.android.ui.theme.ThemePreset
import kotlinx.coroutines.launch
import java.util.Locale

/** `TOTAL_STEPS` in `WizardPage.ets`. */
private const val TOTAL_STEPS = 6

/** `WizardPage.MAX_NOTIF_ATTEMPTS`: stops a Grant/deny loop from spinning forever. */
private const val MAX_NOTIFICATION_ATTEMPTS = 3

private const val TAG = "WizardScreen"

/** Step indices, in source order. */
private object WizardStep {
    const val LANGUAGE = 0
    const val PRIVACY = 1
    const val THEME = 2
    const val LOCATION = 3
    const val CONVENTION = 4
    const val NOTIFICATIONS = 5
}

/** The source's `locationStatus` strings, typed. */
private enum class LocationStatus { IDLE, READY, FAILED }

/** Which bottom-sheet picker is open (three `@State show*Picker` booleans in ArkTS). */
private enum class WizardPicker { NONE, METHOD, ASR, SOURCE }

/** Trailing selection glyph of an [OptionRow]. */
private enum class OptionIndicator { RADIO, CHECK }

/** One language row: `LanguageOption` in `WizardPage.ets`. */
private data class LanguageOption(
    val id: String,
    val nativeName: String,
    val localizedName: String
)

/**
 * `tr(key)` for this subtree.
 *
 * A CompositionLocal rather than a parameter on nine composables: it carries the
 * *effective* language of the wizard, so a pick made on step 0 re-renders the
 * whole wizard in that language even before the app root's `ProvideStrings`
 * swaps. `compositionLocalOf` (not `static…`) is required so readers recompose.
 */
private val LocalWizardText: ProvidableCompositionLocal<(String) -> String> =
    compositionLocalOf { { key: String -> key } }

// ============================================================
// SCREEN
// ============================================================

/**
 * The first-launch wizard: language, privacy consent, theme, location,
 * calculation convention, notifications.
 *
 * @param onFinish invoked once the user completes step 5. The wizard has already
 *   persisted every choice and called [SettingsHelper.markWizardCompleted]; the
 *   caller owns the navigation to the main tabs.
 */
@Composable
fun WizardScreen(onFinish: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalThemeColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // ---- Effective language ------------------------------------------------
    // `providedStrings.languageTag` is the app root's resolved tag. `pendingTag`
    // holds a pick for the frames before the root's preference revision lands;
    // it is dropped as soon as the provided tag moves.
    val providedStrings = LocalStrings.current
    var pendingTag by rememberSaveable { mutableStateOf<String?>(null) }
    val languageTag: String = pendingTag ?: providedStrings.languageTag
    val localize: (String) -> String = remember(languageTag) {
        { key: String -> L.get(key, languageTag) }
    }
    val isRtl = L.isRtlLang(languageTag)

    var step by rememberSaveable { mutableIntStateOf(WizardStep.LANGUAGE) }
    var selectedLanguage by rememberSaveable { mutableStateOf(L.currentOverride()) }
    var privacyAccepted by rememberSaveable { mutableStateOf(false) }
    var policyText by remember { mutableStateOf("") }
    var showOfflinePrivacyPolicy by rememberSaveable { mutableStateOf(false) }
    var selectedTheme by rememberSaveable {
        mutableStateOf(ThemePreset.SIRAT.value)
    }

    /*
     * Keep enum states mutable. Existing code assigns to these properties.
     * Do not change them into derived vals.
     */
    var method by remember { mutableStateOf(CalculationMethod.KARACHI) }
    var asrRule by remember { mutableStateOf(AsrShadowRule.STANDARD) }
    var source by remember { mutableStateOf(CalculationSource.LOCAL) }
    var openPicker by remember { mutableStateOf(WizardPicker.NONE) }
    var locationMode by remember { mutableStateOf(LocationMode.GPS) }
    var locationStatus by remember { mutableStateOf(LocationStatus.IDLE) }

    var detectedCity by rememberSaveable { mutableStateOf("") }
    var usedDefaultLocation by rememberSaveable { mutableStateOf(false) }
    var locationBusy by remember { mutableStateOf(false) }
    var manualLat by rememberSaveable { mutableStateOf("") }
    var manualLng by rememberSaveable { mutableStateOf("") }
    var manualCity by rememberSaveable { mutableStateOf("") }

    /*
     * Must start with a non-suspending default.
     * The persisted value is loaded in LaunchedEffect(Unit).
     */
    var notifEnabled by rememberSaveable { mutableStateOf(false) }
    var notifRequesting by remember { mutableStateOf(false) }
    var notifAttempts by rememberSaveable { mutableIntStateOf(0) }

    var showGpsOffDialog by rememberSaveable { mutableStateOf(false) }
    var showLocationPermissionDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showNotifDeniedDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showBatteryOptimizationDialog by rememberSaveable { mutableStateOf(false) }

    var locationPermissionResult by remember {
        mutableStateOf<Boolean?>(null)
    }
    var notificationPermissionResult by remember {
        mutableStateOf<Boolean?>(null)
    }

    var finishing by remember { mutableStateOf(false) }


    // ---- Defaults (aboutToAppear -> reloadDefaults) ------------------------
    LaunchedEffect(Unit) {
        runCatching {
            SettingsHelper.loadAll()
        }.onSuccess { loaded ->
            method = loaded.method
            asrRule = loaded.asr
            source = loaded.source
        }.onFailure { error ->
            AppLogger.warn(
                TAG,
                "loadAll failed: ${error.message}"
            )
        }

        runCatching {
            val savedMode = SettingsHelper.getLocationMode()
            locationMode = savedMode

            when (savedMode) {
                LocationMode.GPS -> {
                    val cached = LocationCache.load()

                    if (cached != null) {
                        val isFallbackLocation =
                            cached.latitude == FALLBACK_LOCATION.latitude &&
                                    cached.longitude == FALLBACK_LOCATION.longitude

                        usedDefaultLocation = isFallbackLocation

                        detectedCity = if (isFallbackLocation) {
                            ""
                        } else {
                            cached.cityName.ifBlank {
                                String.format(
                                    Locale.US,
                                    "%.2f, %.2f",
                                    cached.latitude,
                                    cached.longitude
                                )
                            }
                        }

                        locationStatus = LocationStatus.READY
                    }
                }

                LocationMode.MANUAL -> {
                    val saved = SettingsHelper.getManualCoords()
                    val hasSavedCoordinates =
                        saved.lat != 0.0 || saved.lng != 0.0

                    if (
                        hasSavedCoordinates &&
                        saved.lat in -90.0..90.0 &&
                        saved.lng in -180.0..180.0
                    ) {
                        manualLat = saved.lat.toString()
                        manualLng = saved.lng.toString()
                        manualCity = saved.cityName

                        detectedCity = saved.cityName.ifBlank {
                            String.format(
                                Locale.US,
                                "%.2f, %.2f",
                                saved.lat,
                                saved.lng
                            )
                        }

                        usedDefaultLocation = false
                        locationStatus = LocationStatus.READY
                    }
                }
            }
        }.onFailure { error ->
            AppLogger.warn(
                TAG,
                "location initialization failed: ${error.message}"
            )
        }

        runCatching {
            SettingsHelper.getAppTheme()
        }.onSuccess { savedTheme ->
            selectedTheme = savedTheme
        }.onFailure { error ->
            AppLogger.warn(
                TAG,
                "getAppTheme failed: ${error.message}"
            )
        }

        runCatching {
            SettingsHelper.getNotificationSettings()
        }.onSuccess { settings ->
            notifEnabled =
                settings.masterEnabled &&
                        hasNotificationPermission(context)
        }.onFailure { error ->
            AppLogger.warn(
                TAG,
                "getNotificationSettings failed: ${error.message}"
            )
        }
    }

    // The provided tag caught up with the pick: hand control back to it.
    LaunchedEffect(providedStrings.languageTag) { pendingTag = null }

    // Privacy policy for the current language. `preload` is the provider's
    // startup warm-up (it also sets the context `load` needs); calling it here
    // defends against a cold start that opens the wizard before EntryAbility's
    // equivalent ran, exactly as the source's `loadPrivacyPolicy` does.
    LaunchedEffect(languageTag) {
        PrivacyPolicyProvider.preload(context, languageTag)
        policyText = runCatching { PrivacyPolicyProvider.load(languageTag).body }
            .onFailure { AppLogger.warn(TAG, "privacy load failed: ${it.message}") }
            .getOrDefault("")
    }

    // ---- Location work -----------------------------------------------------

    suspend fun fetchGpsLocation() {
        if (locationBusy) return
        locationBusy = true
        usedDefaultLocation = false
        detectedCity = ""
        locationStatus = LocationStatus.IDLE
        try {
            val data = LocationProvider.fetchLocationData(
                context = context,
                mode = LocationRequestMode.INTERACTIVE,
                activity = context.findActivity()
            )
            LocationCache.save(
                data.latitude,
                data.longitude,
                data.cityName
            )
            SettingsHelper.saveLocationMode(LocationMode.GPS)

            locationMode = LocationMode.GPS
            detectedCity = data.cityName.ifBlank {
                localize("default_location")
            }
            usedDefaultLocation = false
            locationStatus = LocationStatus.READY
        } catch (error: LocationException) {
            locationStatus = LocationStatus.FAILED
            when (error.code) {
                LocationException.GPS_OFF -> showGpsOffDialog = true
                LocationException.PERMISSION_DENIED -> showLocationPermissionDialog = true
                else -> AppLogger.warn(TAG, "location fix failed: ${error.code}")
            }
        } catch (error: Exception) {
            locationStatus = LocationStatus.FAILED
            AppLogger.warn(TAG, "location fix failed: ${error.message}")
        } finally {
            locationBusy = false
        }
    }

    /**
     * Escape hatch, verbatim from `useDefaultLocation`: save the fallback
     * coordinates so a user who will not grant location is never stuck on step 3.
     */
    suspend fun applyDefaultLocation() {
        if (locationBusy) return
        locationBusy = true
        try {
            val fallbackName = localize("default_location")
            LocationCache.save(
                FALLBACK_LOCATION.latitude,
                FALLBACK_LOCATION.longitude,
                fallbackName
            )
            SettingsHelper.saveLocationMode(LocationMode.GPS)
            locationMode = LocationMode.GPS
            detectedCity = fallbackName
            usedDefaultLocation = true
            locationStatus = LocationStatus.READY
        } catch (error: Exception) {
            locationStatus = LocationStatus.FAILED
            usedDefaultLocation = false
            AppLogger.warn(TAG, "useDefaultLocation failed: ${error.message}")
        } finally {
            locationBusy = false
        }
    }

    suspend fun saveManualLocation() {
        val lat = manualLat.trim().toDoubleOrNull()
        if (lat == null || lat < -90.0 || lat > 90.0) {
            toast(context, localize("latitude_hint"))
            return
        }
        val lng = manualLng.trim().toDoubleOrNull()
        if (lng == null || lng < -180.0 || lng > 180.0) {
            toast(context, localize("longitude_hint"))
            return
        }

        locationBusy = true
        usedDefaultLocation = false
        try {
            var cityName = manualCity.trim()
            if (cityName.isEmpty()) {
                cityName = runCatching { LocationProvider.reverseGeocode(lat, lng) }
                    .getOrDefault("")
                if (cityName.isEmpty() || cityName == LocationProvider.UNKNOWN_LOCATION) {
                    cityName = String.format(Locale.US, "%.2f, %.2f", lat, lng)
                }
            }
            SettingsHelper.saveManualCoords(lat, lng, cityName)
            SettingsHelper.saveLocationMode(LocationMode.MANUAL)

            locationMode = LocationMode.MANUAL
            manualCity = cityName
            detectedCity = cityName
            usedDefaultLocation = false
            locationStatus = LocationStatus.READY
            toast(context, "${localize("save")}: $cityName")
        } catch (error: Exception) {
            locationStatus = LocationStatus.FAILED
            AppLogger.warn(TAG, "saveManualCoords failed: ${error.message}")
        } finally {
            locationBusy = false
        }
    }

    // ---- Notifications work ------------------------------------------------

    suspend fun enableNotifications() {
        notifRequesting = true
        try {
            SettingsHelper.saveNotifMaster(true)
            PrayerReminderService.rescheduleAll(context)
            notifEnabled = true
            notifAttempts = 0
            val powerManager = context.getSystemService(android.os.PowerManager::class.java)
            if (!powerManager.isIgnoringBatteryOptimizations(context.packageName)) showBatteryOptimizationDialog = true
        } catch (error: Exception) {
            notifEnabled = false
            runCatching { SettingsHelper.saveNotifMaster(false) }
            AppLogger.warn(TAG, "enable notifications failed: ${error.message}")
        } finally {
            notifRequesting = false
        }
    }

    // ---- Permission launchers ---------------------------------------------

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        locationPermissionResult =
            grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationPermissionResult = granted
    }

    LaunchedEffect(locationPermissionResult) {
        when (locationPermissionResult) {
            true -> {
                locationPermissionResult = null
                fetchGpsLocation()
            }
            false -> {
                locationPermissionResult = null
                detectedCity = ""
                usedDefaultLocation = false
                locationStatus = LocationStatus.FAILED
                showLocationPermissionDialog = true
            }
            else -> Unit
        }
    }

    LaunchedEffect(notificationPermissionResult) {
        when (notificationPermissionResult) {
            true -> {
                notificationPermissionResult = null
                enableNotifications()
            }
            false -> {
                notificationPermissionResult = null
                notifEnabled = false
                showNotifDeniedDialog = true
            }
            else -> Unit
        }
    }

    // ---- Actions -----------------------------------------------------------

    fun requestGpsLocation() {
        if (locationBusy) return
        if (!LocationProvider.isLocationEnabled(context)) {
            detectedCity = ""
            usedDefaultLocation = false
            locationStatus = LocationStatus.FAILED
            showGpsOffDialog = true
            return
        }
        if (LocationProvider.checkLocationPermission(context)) {
            scope.launch { fetchGpsLocation() }
            return
        }
        locationPermissionLauncher.launch(LocationProvider.REQUIRED_PERMISSIONS.toTypedArray())
    }

    fun requestNotifications() {
        if (notifRequesting || notifEnabled) return
        // Same budget as the source: after MAX attempts the follow-up dialog
        // stops offering another grant round.
        if (notifAttempts >= MAX_NOTIFICATION_ATTEMPTS) {
            toast(context, localize("notification_permission_denied"), long = true)
            return
        }
        notifAttempts += 1

        if (hasNotificationPermission(context)) {
            scope.launch { enableNotifications() }
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            // No runtime permission exists below 33; the OS switch governs it.
            scope.launch { enableNotifications() }
            return
        }
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun pickLanguage(id: String) {
        selectedLanguage = id
        // Resolve immediately so the wizard re-renders in the picked language
        // even if the root has not swapped `ProvideStrings` yet.
        pendingTag = L.resolveOverride(id)
        SettingsHelper.saveLanguage(id, L::resolveOverride, L::applySystemLanguage)
        // The source reschedules reminders so the notification text follows the
        // new language; on Android this is the same fire-and-forget entry point.
        PrayerReminderService.rescheduleAllAsync(context)
    }

    fun openPolicy() {
        val url = PrivacyPolicyProvider.getFullUrl(languageTag)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching { context.startActivity(intent) }.isSuccess
        if (!opened) {
            // No browser: show the URL so it can be copied, as the source does.
            AppLogger.warn(TAG, "no activity for privacy policy at $url")
            toast(context, url, long = true)
        }
    }

    // ---- Progress rules (canProceed) ---------------------------------------

    val canProceed = when (step) {
        WizardStep.PRIVACY -> privacyAccepted
        WizardStep.LOCATION -> locationStatus == LocationStatus.READY
        else -> true
    }

    fun goNext() {
        if (!canProceed || finishing) return

        if (step < TOTAL_STEPS - 1) {
            step += 1
            return
        }

        finishing = true

        runCatching {
            SettingsHelper.markWizardCompleted()
            onFinish()
        }.onFailure { error ->
            finishing = false
            AppLogger.warn(
                TAG,
                "wizard completion failed: ${error.message}"
            )
            toast(
                context,
                localize("generic_error"),
                long = true
            )
        }
    }


    fun goBack() {
        if (step > 0) step -= 1
    }

    // The default-location label is looked up on every render so it follows a
    // language change (the source re-labels `detectedCity` in its @Watch).
    val cityLabel = if (usedDefaultLocation) localize("default_location") else detectedCity

    // ---- UI ----------------------------------------------------------------

    CompositionLocalProvider(
        LocalWizardText provides localize,
        LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        Box(modifier = modifier.fillMaxSize().background(colors.primaryGreen)) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                WizardHeader(
                    step = step,
                    isRtl = isRtl,
                    onBack = { goBack() }
                )

                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(Modifier.wizardContentWidth().fillMaxWidth()) {
                        StepHeading(
                            title = localize(stepTitleKey(step)),
                            description = localize(stepDescriptionKey(step))
                        )

                        Box(Modifier.fillMaxWidth().weight(1f)) {
                            when (step) {
                                WizardStep.LANGUAGE -> LanguageStep(
                                    selectedId = selectedLanguage,
                                    onPick = { pickLanguage(it) }
                                )
                                WizardStep.PRIVACY -> PrivacyStep(
                                    accepted = privacyAccepted,
                                    onToggle = { privacyAccepted = !privacyAccepted },
                                    onViewFull = { showOfflinePrivacyPolicy = true }
                                )
                                WizardStep.THEME -> ThemeStep(
                                    selectedId = selectedTheme,
                                    onPick = { preset ->
                                        selectedTheme = preset
                                        SettingsHelper.saveAppTheme(preset)
                                        AppState.setAppTheme(preset)
                                        AppState.tickTabRefresh()
                                    }
                                )
                                WizardStep.LOCATION -> LocationStep(
                                    mode = locationMode,
                                    status = locationStatus,
                                    busy = locationBusy,
                                    cityLabel = cityLabel,
                                    manualLat = manualLat,
                                    manualLng = manualLng,
                                    manualCity = manualCity,
                                    onModeChange = { mode ->
                                        locationMode = mode
                                        locationStatus = LocationStatus.IDLE
                                        detectedCity = ""
                                        usedDefaultLocation = false

                                        SettingsHelper.saveLocationMode(mode)
                                    },
                                    onLatChange = { manualLat = it },
                                    onLngChange = { manualLng = it },
                                    onCityChange = { manualCity = it },
                                    onRequestGps = { requestGpsLocation() },
                                    onUseDefault = { scope.launch { applyDefaultLocation() } },
                                    onSaveManual = { scope.launch { saveManualLocation() } }
                                )
                                WizardStep.CONVENTION -> ConventionStep(
                                    method = method,
                                    asrRule = asrRule,
                                    source = source,
                                    onOpenMethod = { openPicker = WizardPicker.METHOD },
                                    onOpenAsr = { openPicker = WizardPicker.ASR },
                                    onOpenSource = { openPicker = WizardPicker.SOURCE }
                                )
                                else -> NotificationsStep(
                                    enabled = notifEnabled,
                                    requesting = notifRequesting,
                                    onEnable = { requestNotifications() }
                                )
                            }
                        }
                    }
                }

                WizardFooter(
                    step = step,
                    canProceed = canProceed && !finishing,
                    showLocationHint = step == WizardStep.LOCATION &&
                            locationStatus != LocationStatus.READY,
                    onNext = { goNext() },
                    onBack = { goBack() }
                )
            }

            when (openPicker) {
                WizardPicker.METHOD -> PickerOverlay(
                    title = localize("convention"),
                    iconRes = R.drawable.ic_nav_mosque,
                    items = SettingsHelper.buildMethodPickerItems(method) { key -> localize(key) },
                    onSelect = { id ->
                        val picked = CalculationMethod.fromValue(id)
                        method = picked
                        SettingsHelper.saveMethod(picked)
                        openPicker = WizardPicker.NONE
                    },
                    onCancel = { openPicker = WizardPicker.NONE }
                )
                WizardPicker.ASR -> PickerOverlay(
                    title = localize("madhab"),
                    iconRes = R.drawable.ic_asr_rule,
                    items = SettingsHelper.buildAsrPickerItems(asrRule) { key -> localize(key) },
                    onSelect = { id ->
                        val picked = AsrShadowRule.fromValue(
                            id.toIntOrNull() ?: AsrShadowRule.STANDARD.value
                        )
                        asrRule = picked
                        SettingsHelper.saveAsrRule(picked)
                        openPicker = WizardPicker.NONE
                    },
                    onCancel = { openPicker = WizardPicker.NONE }
                )
                WizardPicker.SOURCE -> PickerOverlay(
                    title = localize("source"),
                    iconRes = R.drawable.ic_language,
                    items = SettingsHelper.buildSourcePickerItems(source) { key -> localize(key) },
                    onSelect = { id ->
                        val picked = CalculationSource.fromValue(id)
                        if (picked == CalculationSource.API) {
                            // The online provider is not shipped; the source
                            // refuses the pick and closes the sheet.
                            toast(context, localize("coming_soon"))
                        } else {
                            source = picked
                            SettingsHelper.saveSource(picked)
                        }
                        openPicker = WizardPicker.NONE
                    },
                    onCancel = { openPicker = WizardPicker.NONE }
                )
                WizardPicker.NONE -> Unit
            }
            if (showOfflinePrivacyPolicy) {
                OfflinePrivacyPolicyOverlay(
                    policyText = policyText,
                    onClose = { showOfflinePrivacyPolicy = false },
                    onViewOnline = { openPolicy() }
                )
            }
        }
        if (showGpsOffDialog) {
            InfoDialog(
                title = localize("dialog_gps_off_title"),
                message = localize("dialog_gps_off_message"),
                confirmLabel = localize("ok"),
                onDismiss = { showGpsOffDialog = false }
            )
        }

        if (showLocationPermissionDialog) {
            InfoDialog(
                title = localize("dialog_permission_title"),
                message = localize("dialog_permission_message"),
                confirmLabel = localize("ok"),
                onDismiss = { showLocationPermissionDialog = false }
            )
        }

        if (showBatteryOptimizationDialog) {
            ConfirmDialog(
                title = "Allow reliable prayer reminders",
                message = "Disable battery optimization for Sirat Companion so Android does not delay prayer notifications.",
                confirmLabel = "Continue",
                dismissLabel = "Not now",
                onConfirm = {
                    showBatteryOptimizationDialog = false
                    val intent = Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                    runCatching { context.startActivity(intent) }.onFailure { context.startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                },
                onDismiss = { showBatteryOptimizationDialog = false }
            )
        }
        if (showNotifDeniedDialog) {
            ConfirmDialog(
                title = localize("permission_required"),
                message = localize("notification_permission_denied"),
                confirmLabel = localize("grant"),
                dismissLabel = localize("cancel"),
                onConfirm = {
                    showNotifDeniedDialog = false
                    requestNotifications()
                },
                onDismiss = {
                    // A deliberate cancel resets the budget, as in the source.
                    showNotifDeniedDialog = false
                    notifAttempts = 0
                }
            )
        }
    }
}

// ============================================================
// HEADER / HEADING / FOOTER
// ============================================================

/**
 * Progress header: back affordance plus `Step n / 6`.
 *
 * The Arrow is direction-locked to the physical left (the source wraps the row
 * in `.direction(Direction.Ltr)` and rotates the chevron 180 deg), so in RTL the
 * counter sits opposite the arrow instead of mirroring next to it.
 */
@Composable
private fun WizardHeader(step: Int, isRtl: Boolean, onBack: () -> Unit) {
    val colors = LocalThemeColors.current
    val t = LocalWizardText.current
    val canGoBack = step > 0
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(42.dp).clip(CircleShape)
                        .background(if (canGoBack) colors.tintSoft else Color.Transparent)
                        .border(1.dp, if (canGoBack) colors.borderSoft else Color.Transparent, CircleShape)
                        .clickable(enabled = canGoBack, onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(R.drawable.ic_chevron_right), null,
                        tint = if (canGoBack) colors.textWhite else colors.textMuted.copy(alpha = .35f),
                        modifier = Modifier.size(18.dp).rotate(180f))
                }
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier.clip(RoundedCornerShape(16.dp)).background(colors.tintSubtle)
                        .border(1.dp, colors.borderSoft, RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(t("wizard_step"), color = colors.textMuted, fontSize = 11.sp, letterSpacing = .8.sp)
                    Text("${step + 1} / $TOTAL_STEPS", color = colors.accentGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(TOTAL_STEPS) { index ->
                    Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp))
                        .background(if (index <= step) colors.accentGold else colors.tintMedium))
                }
            }
        }
    }
}
/** The step title + description block above every step body. */
@Composable
private fun StepHeading(title: String, description: String) {
    val colors = LocalThemeColors.current
    val pad = screenPadding()
    val stepNumber = when (title) {
        LocalWizardText.current("wizard_language_title") -> 1
        LocalWizardText.current("wizard_privacy_title") -> 2
        LocalWizardText.current("wizard_theme_title") -> 3
        LocalWizardText.current("wizard_location_title") -> 4
        LocalWizardText.current("wizard_convention_title") -> 5
        else -> 6
    }
    Column(Modifier.fillMaxWidth().padding(start = pad, end = pad, top = 4.dp, bottom = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(colors.accentGold), contentAlignment = Alignment.Center) {
                Text("$stepNumber", color = colors.textOnAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Text(title, color = colors.textWhite, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 10.dp))
        }
        Text(description, color = colors.textMuted, fontSize = 14.sp, lineHeight = 21.sp,
            maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}
/** Pinned Next / Finish bar, with the "location required" hint from the source. */
@Composable
private fun WizardFooter(step: Int, canProceed: Boolean, showLocationHint: Boolean, onNext: () -> Unit, onBack: () -> Unit) {
    val colors = LocalThemeColors.current
    val t = LocalWizardText.current
    val pad = screenPadding()
    Column(
        Modifier.fillMaxWidth().background(colors.cardDark)
            .border(BorderStroke(1.dp, colors.borderSoft), RoundedCornerShape(topStart = 1.dp, topEnd = 1.dp))
            .padding(start = pad, end = pad, top = 12.dp, bottom = 18.dp)
    ) {
        if (showLocationHint) Text(t("wizard_location_required_hint"), color = colors.textMuted, fontSize = 11.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (step > 0) Button(onClick = onBack, modifier = Modifier.size(52.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.tintSoft, contentColor = colors.textWhite)) { Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(18.dp).rotate(180f)) }
            Button(onClick = onNext, enabled = canProceed, modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentGold, contentColor = colors.textOnAccent,
                    disabledContainerColor = colors.tintMedium, disabledContentColor = colors.textMuted)) {
                Text(if (step < TOTAL_STEPS - 1) t("wizard_next") else t("wizard_finish"), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (step < TOTAL_STEPS - 1) { Spacer(Modifier.width(8.dp)); Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(17.dp)) }
            }
        }
    }
}
// ============================================================
// STEP 0 — LANGUAGE
// ============================================================

@Composable
private fun LanguageStep(selectedId: String, onPick: (String) -> Unit) {
    val colors = LocalThemeColors.current
    val t = LocalWizardText.current
    val pad = screenPadding()
    val options = languageOptions(t)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = pad, end = pad, bottom = 24.dp)
    ) {
        // Welcome banner
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.tintSubtle)
                .border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp))
                .padding(14.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = t("wizard_welcome_title"),
                color = colors.accentGold,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = t("wizard_welcome_desc"),
                color = colors.textMuted,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            )
        }

        Spacer(Modifier.height(16.dp))

        options.forEach { option ->
            val selected = option.id == selectedId
            OptionRow(
                label = option.nativeName,
                labelSize = 18.sp,
                labelColor = colors.textWhite,
                secondary = option.localizedName,
                secondarySize = 11.sp,
                selected = selected,
                indicator = OptionIndicator.RADIO,
                ringSize = 24.dp,
                dotSize = 12.dp,
                background = colors.cardDark,
                border = BorderStroke(
                    if (selected) 2.dp else 1.dp,
                    if (selected) colors.accentGold else colors.borderSoft
                ),
                modifier = Modifier.padding(bottom = 10.dp),
                onClick = { onPick(option.id) }
            )
        }

        Text(
            text = t("lang_supported_hint"),
            color = colors.textMuted,
            fontSize = 11.sp,
            fontStyle = FontStyle.Italic,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 24.dp)
        )
    }
}

/** `getLanguageOptions()`: System first, then the seven concrete languages. */
private fun languageOptions(t: (String) -> String): List<LanguageOption> =
    AppLanguage.PICKER_ORDER.map { language ->
        if (language == AppLanguage.SYSTEM) {
            LanguageOption(
                id = AppLanguage.SYSTEM.code,
                nativeName = t("lang_system"),
                localizedName = t("lang_system_desc")
            )
        } else {
            LanguageOption(
                id = language.code,
                nativeName = language.nativeName,
                localizedName = t("lang_${language.code}")
            )
        }
    }

// ============================================================
// STEP 1 — PRIVACY
// ============================================================

@Composable
private fun PrivacyStep(
    accepted: Boolean,
    onToggle: () -> Unit,
    onViewFull: () -> Unit
) {
    val colors = LocalThemeColors.current
    val t = LocalWizardText.current
    val pad = screenPadding()
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = pad, end = pad, bottom = 24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().shadow(6.dp, RoundedCornerShape(24.dp))
                .clip(RoundedCornerShape(24.dp)).background(colors.cardDark)
                .border(1.dp, colors.borderSoft, RoundedCornerShape(24.dp))
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(58.dp).clip(RoundedCornerShape(19.dp))
                    .background(colors.tintSoft)
                    .border(1.dp, colors.borderSoft, RoundedCornerShape(19.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(R.drawable.ic_check), null, tint = colors.accentGold,
                    modifier = Modifier.size(26.dp))
            }
            Text(t("wizard_privacy_title"), color = colors.textWhite, fontSize = 20.sp,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
            Text(t("wizard_privacy_desc"), color = colors.textMuted, fontSize = 13.sp,
                lineHeight = 20.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                .clip(RoundedCornerShape(18.dp)).background(colors.cardDark)
                .border(1.dp, colors.borderSoft, RoundedCornerShape(18.dp))
                .clickable(onClick = onViewFull).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(colors.tintSoft),
                contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_chevron_right), null, tint = colors.accentGold,
                    modifier = Modifier.size(18.dp).rotate(if (LocalLayoutDirection.current == LayoutDirection.Rtl) 180f else 0f))
            }
            Column(Modifier.weight(1f)) {
                Text(t("privacy_view_full"), color = colors.textWhite, fontSize = 15.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
                Text(t("wizard_privacy_desc"), color = colors.textMuted, fontSize = 11.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 3.dp))
            }
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = colors.textMuted,
                modifier = Modifier.size(16.dp).rotate(if (LocalLayoutDirection.current == LayoutDirection.Rtl) 180f else 0f))
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                .shadow(if (accepted) 6.dp else 3.dp, RoundedCornerShape(18.dp))
                .clip(RoundedCornerShape(18.dp))
                .background(if (accepted) colors.tintSoft else colors.cardDark)
                .border(1.dp, if (accepted) colors.accentGold else colors.borderSoft, RoundedCornerShape(18.dp))
                .clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier.size(30.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (accepted) colors.accentGold else colors.tintSoft)
                    .border(1.5.dp, if (accepted) colors.accentGold else colors.borderStrong, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (accepted) Icon(painterResource(R.drawable.ic_check), null,
                    tint = colors.textOnAccent, modifier = Modifier.size(16.dp))
            }
            Text(t("privacy_agree_label"), color = colors.textWhite, fontSize = 14.sp,
                lineHeight = 20.sp, fontWeight = if (accepted) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier.weight(1f))
            if (accepted) {
                Text(t("wizard_next"), color = colors.accentGold, fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(colors.tintSoft)
                        .padding(horizontal = 9.dp, vertical = 5.dp))
            }
        }
    }
}

@Composable
private fun BoxScope.OfflinePrivacyPolicyOverlay(
    policyText: String,
    onClose: () -> Unit,
    onViewOnline: () -> Unit
) {
    val colors = LocalThemeColors.current
    val t = LocalWizardText.current
    Column(Modifier.fillMaxSize().background(colors.cardDark)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(colors.tintSoft),
                contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_check), null, tint = colors.accentGold,
                    modifier = Modifier.size(22.dp))
            }
            Text(t("wizard_privacy_title"), color = colors.textWhite, fontSize = 20.sp,
                fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
            Button(onClick = onClose, shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.tintSoft, contentColor = colors.accentGold),
                contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.height(40.dp)) {
                Text(t("cancel"), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
        HorizontalDivider(color = colors.borderSoft)
        if (policyText.isNotEmpty()) {
            Text(policyText, color = colors.textWhite, fontSize = 13.sp, lineHeight = 21.sp,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                    .padding(horizontal = if (Breakpoints.isTablet(currentBreakpoint())) 32.dp else 20.dp,
                        vertical = 18.dp))
        } else {
            Column(Modifier.fillMaxWidth().weight(1f).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                CircularProgressIndicator(color = colors.accentGold, modifier = Modifier.size(36.dp))
                Text(t("wizard_privacy_desc"), color = colors.textMuted, fontSize = 13.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
            }
        }
        Button(onClick = onViewOnline, modifier = Modifier.fillMaxWidth().height(48.dp)
            .padding(horizontal = 20.dp), shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.tintSoft, contentColor = colors.accentGold)) {
            Text(t("privacy_view_full"), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(18.dp))
    }
}

// ============================================================
// STEP 2 — THEME
// ============================================================

@Composable
private fun ThemeStep(selectedId: String, onPick: (String) -> Unit) {
    val colors = LocalThemeColors.current
    val t = LocalWizardText.current
    val pad = screenPadding()
    val systemDark = PageTheme.isSystemDark(LocalConfiguration.current)
    val choices = listOf(
        WizardThemeChoice("sirat", t("theme_emerald"), t("theme_emerald_desc")),
        WizardThemeChoice("charcoal", t("theme_charcoal"), t("theme_charcoal_desc")),
        WizardThemeChoice("sky", t("theme_sky"), t("theme_sky_desc")),
        WizardThemeChoice("amethyst", t("theme_amethyst"), t("theme_amethyst_desc")),
        WizardThemeChoice("rose", t("theme_rose"), t("theme_rose_desc")),
        WizardThemeChoice("cobalt", t("theme_cobalt"), t("theme_cobalt_desc")),
        WizardThemeChoice("navy", t("theme_navy"), t("theme_navy_desc")),
        WizardThemeChoice("violet", t("theme_violet"), t("theme_violet_desc")),
        WizardThemeChoice("lime", t("theme_lime"), t("theme_lime_desc")),
        WizardThemeChoice("teal", t("theme_teal"), t("theme_teal_desc")),
        WizardThemeChoice("pine", t("theme_pine"), t("theme_pine_desc")),
        WizardThemeChoice("olive", t("theme_olive"), t("theme_olive_desc")),
        WizardThemeChoice("sunflower", t("theme_sunflower"), t("theme_sunflower_desc")),
        WizardThemeChoice("sand", t("theme_sand"), t("theme_sand_desc")),
        WizardThemeChoice("umber", t("theme_umber"), t("theme_umber_desc")),
        WizardThemeChoice("wine", t("theme_wine"), t("theme_wine_desc")),
        WizardThemeChoice("mustard", t("theme_mustard"), t("theme_mustard_desc")),
        WizardThemeChoice("coral", t("theme_coral"), t("theme_coral_desc")),
        WizardThemeChoice("crimson", t("theme_crimson"), t("theme_crimson_desc")),
        WizardThemeChoice("tangerine", t("theme_tangerine"), t("theme_tangerine_desc")),
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = pad, end = pad, bottom = 24.dp)) {
        choices.forEach { choice ->
            val selected = choice.id.equals(selectedId, true)
            val preview = Theme.getColors(AppState.themeMode, systemDark, choice.id)
            val shape = RoundedCornerShape(18.dp)
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).shadow(if(selected) 8.dp else 4.dp, shape)
                .clip(shape).background(colors.cardDark).border(1.dp, if(selected) colors.accentGold else colors.borderSoft, shape)
                .clickable { onPick(choice.id) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(preview.primaryGreen)
                    .border(if(selected) 2.dp else 1.dp, if(selected) colors.accentGold else colors.borderSoft, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center) { Box(Modifier.size(18.dp).clip(CircleShape).background(preview.accentGold)) }
                Column(Modifier.weight(1f)) {
                    Text(choice.name, color=if(selected) colors.accentGold else colors.textWhite, fontSize=16.sp, fontWeight=FontWeight.Bold)
                    Text(choice.description, color=colors.textMuted, fontSize=11.sp, maxLines=2, overflow=TextOverflow.Ellipsis, modifier=Modifier.padding(top=4.dp))
                }
                Box(Modifier.size(24.dp).clip(CircleShape).then(if(selected) Modifier.background(colors.accentGold) else Modifier.border(1.5.dp, colors.borderStrong, CircleShape)), contentAlignment=Alignment.Center) {
                    if(selected) Icon(painterResource(R.drawable.ic_check),null,Modifier.size(14.dp),tint=colors.textOnAccent)
                }
            }
        }
    }
}
private data class WizardThemeChoice(val id:String,val name:String,val description:String)
// ============================================================
// STEP 3 — LOCATION
// ============================================================

@Composable
private fun LocationStep(
    mode: LocationMode,
    status: LocationStatus,
    busy: Boolean,
    cityLabel: String,
    manualLat: String,
    manualLng: String,
    manualCity: String,
    onModeChange: (LocationMode) -> Unit,
    onLatChange: (String) -> Unit,
    onLngChange: (String) -> Unit,
    onCityChange: (String) -> Unit,
    onRequestGps: () -> Unit,
    onUseDefault: () -> Unit,
    onSaveManual: () -> Unit
) {
    val t = LocalWizardText.current
    val pad = screenPadding()
    val ready = status == LocationStatus.READY && cityLabel.isNotBlank()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = pad, end = pad, bottom = 24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LocationModeButton(
                label = t("gps"),
                selected = mode == LocationMode.GPS,
                modifier = Modifier.weight(1f),
                onClick = { onModeChange(LocationMode.GPS) }
            )
            LocationModeButton(
                label = t("manual_location"),
                selected = mode == LocationMode.MANUAL,
                modifier = Modifier.weight(1f),
                onClick = { onModeChange(LocationMode.MANUAL) }
            )
        }

        if (mode == LocationMode.GPS) {
            when {
                ready -> GpsReadyCard(
                    cityLabel = cityLabel,
                    onRetry = onRequestGps
                )
                status == LocationStatus.FAILED -> GpsFailedCard(
                    onRetry = onRequestGps,
                    onUseDefault = onUseDefault
                )
                else -> GpsIdleCard(
                    busy = busy,
                    onRequest = onRequestGps,
                    onUseDefault = onUseDefault
                )
            }
        } else {
            ManualLocationCard(
                busy = busy,
                ready = ready,
                cityLabel = cityLabel,
                latitude = manualLat,
                longitude = manualLng,
                city = manualCity,
                onLatChange = onLatChange,
                onLngChange = onLngChange,
                onCityChange = onCityChange,
                onSave = onSaveManual
            )
        }
    }
}

@Composable
private fun LocationModeButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = LocalThemeColors.current
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.accentGold else colors.tintSoft)
            .then(
                if (selected) {
                    Modifier
                } else {
                    Modifier.border(1.dp, colors.borderSoft, RoundedCornerShape(10.dp))
                }
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) colors.textOnAccent else colors.textWhite,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

@Composable
private fun GpsReadyCard(cityLabel: String, onRetry: () -> Unit) {
    val colors = LocalThemeColors.current
    val t = LocalWizardText.current
    val shape = RoundedCornerShape(14.dp)

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.cardDark)
                .border(1.dp, colors.borderSoft, shape)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colors.accentGold
            )
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    text = t("wizard_location_ready"),
                    color = colors.accentGold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = cityLabel,
                    color = colors.textWhite,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = onRetry,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().height(44.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.tintSoft,
                contentColor = colors.accentGold
            )
        ) {
            Text(text = t("wizard_retry"), fontSize = 14.sp)
        }
    }
}

@Composable
private fun GpsFailedCard(onRetry: () -> Unit, onUseDefault: () -> Unit) {
    val colors = LocalThemeColors.current
    val t = LocalWizardText.current
    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, shape)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_warning),
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = colors.statusExpress
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = t("wizard_location_failed"),
            color = colors.textWhite,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onRetry,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().height(44.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accentGold,
                contentColor = colors.textOnAccent
            )
        ) {
            Text(
                text = t("wizard_retry"),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = t("wizard_use_default_location"),
            color = colors.textMuted,
            fontSize = 12.sp,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.clickable(onClick = onUseDefault)
        )
    }
}

@Composable
private fun GpsIdleCard(busy: Boolean, onRequest: () -> Unit, onUseDefault: () -> Unit) {
    val colors = LocalThemeColors.current
    val t = LocalWizardText.current
    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, shape)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_pin),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = colors.accentGold
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (busy) t("wizard_getting_location") else t("wizard_location_desc"),
            color = colors.textMuted,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onRequest,
            enabled = !busy,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().height(46.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accentGold,
                contentColor = colors.textOnAccent,
                disabledContainerColor = colors.tintMedium,
                disabledContentColor = colors.textMuted
            )
        ) {
            if (busy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        color = colors.textOnAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = t("wizard_getting_location"),
                        fontSize = 14.sp,
                        color = colors.textOnAccent
                    )
                }
            } else {
                Text(
                    text = t("wizard_grant_permission"),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = t("wizard_use_default_location"),
            color = colors.textMuted,
            fontSize = 12.sp,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.clickable(onClick = onUseDefault)
        )
    }
}

@Composable
private fun ManualLocationCard(
    busy: Boolean,
    ready: Boolean,
    cityLabel: String,
    latitude: String,
    longitude: String,
    city: String,
    onLatChange: (String) -> Unit,
    onLngChange: (String) -> Unit,
    onCityChange: (String) -> Unit,
    onSave: () -> Unit
) {
    val colors = LocalThemeColors.current
    val t = LocalWizardText.current
    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, shape)
            .padding(16.dp)
    ) {
        ManualField(
            label = t("latitude_hint"),
            value = latitude,
            numeric = true,
            onValueChange = onLatChange,
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
        )
        ManualField(
            label = t("longitude_hint"),
            value = longitude,
            numeric = true,
            onValueChange = onLngChange,
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
        )
        ManualField(
            label = t("city_name_optional"),
            value = city,
            numeric = false,
            placeholder = t("city_name_placeholder"),
            onValueChange = onCityChange,
            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)
        )

        Button(
            onClick = onSave,
            enabled = !busy,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().height(46.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accentGold,
                contentColor = colors.textOnAccent,
                disabledContainerColor = colors.tintMedium,
                disabledContentColor = colors.textMuted
            )
        ) {
            if (busy) {
                CircularProgressIndicator(
                    color = colors.textOnAccent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Text(
                    text = t("save_coordinates"),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (ready) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colors.accentGold
                )
                Text(
                    text = cityLabel,
                    color = colors.accentGold,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}

/**
 * One labelled text field.
 *
 * The coordinate fields are direction-locked to LTR (the source applies
 * `direction(Direction.Ltr)` and `inputFilter('[\\-0-9\\.]')`).
 */
@Composable
private fun ManualField(
    label: String,
    value: String,
    numeric: Boolean,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null
) {
    val colors = LocalThemeColors.current

    Column(modifier) {
        Text(
            text = label,
            color = colors.textMuted,
            fontSize = 11.sp,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.tintSoft)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = { raw ->
                        onValueChange(
                            if (numeric) {
                                raw.filter { it.isDigit() || it == '-' || it == '.' }
                            } else {
                                raw
                            }
                        )
                    },
                    singleLine = true,
                    textStyle = TextStyle(color = colors.textWhite, fontSize = 14.sp),
                    cursorBrush = SolidColor(colors.accentGold),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { innerTextField ->
                        Box {
                            if (value.isEmpty() && placeholder != null) {
                                Text(
                                    text = placeholder,
                                    color = colors.placeholder,
                                    fontSize = 14.sp
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            }
        }
    }
}

// ============================================================
// STEP 4 — CONVENTION
// ============================================================

@Composable
private fun ConventionStep(
    method: CalculationMethod,
    asrRule: AsrShadowRule,
    source: CalculationSource,
    onOpenMethod: () -> Unit,
    onOpenAsr: () -> Unit,
    onOpenSource: () -> Unit
) {
    val t = LocalWizardText.current
    val pad = screenPadding()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = pad, end = pad, bottom = 24.dp)
    ) {
        PickerFieldRow(
            title = t("convention"),
            description = t("convention_desc"),
            value = SettingsHelper.getCalcMethodLabel(method) { key -> t(key) },
            isRtl = isRtl,
            onClick = onOpenMethod,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        PickerFieldRow(
            title = t("madhab"),
            description = t("madhab_desc"),
            value = SettingsHelper.getAsrRuleLabel(asrRule) { key -> t(key) },
            isRtl = isRtl,
            onClick = onOpenAsr,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        PickerFieldRow(
            title = t("source"),
            description = t("source_desc"),
            value = SettingsHelper.getCalcSourceLabel(source) { key -> t(key) },
            isRtl = isRtl,
            onClick = onOpenSource
        )
    }
}

/** A tappable card that shows the current value and opens one of the pickers. */
@Composable
private fun PickerFieldRow(
    title: String,
    description: String,
    value: String,
    isRtl: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val shape = RoundedCornerShape(14.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, shape)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.textWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = description,
                color = colors.textMuted,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
            Text(
                text = value,
                color = colors.accentGold,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            modifier = Modifier.size(16.dp).rotate(if (isRtl) 180f else 0f),
            tint = colors.accentGold.copy(alpha = 0.7f)
        )
    }
}

// ============================================================
// STEP 5 — NOTIFICATIONS
// ============================================================

@Composable
private fun NotificationsStep(enabled: Boolean, requesting: Boolean, onEnable: () -> Unit) {
    val colors = LocalThemeColors.current
    val t = LocalWizardText.current
    val pad = screenPadding()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = pad, end = pad, bottom = 24.dp)) {
        Column(
            Modifier.fillMaxWidth().shadow(6.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp))
                .background(colors.cardDark).border(1.dp, colors.borderSoft, RoundedCornerShape(24.dp))
                .padding(if (Breakpoints.isTablet(currentBreakpoint())) 28.dp else 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(colors.tintSoft)
                .border(1.dp, colors.borderSoft, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_check), null, tint = colors.accentGold, modifier = Modifier.size(28.dp))
            }
            Text(t("notif_step_title"), color = colors.textWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
            Text(t("notif_step_desc"), color = colors.textMuted, fontSize = 13.sp, lineHeight = 20.sp,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            Spacer(Modifier.height(22.dp))
            if (enabled) {
                Row(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(16.dp)).background(colors.tintSoft)
                    .border(1.dp, colors.borderMedium, RoundedCornerShape(16.dp)),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Icon(painterResource(R.drawable.ic_check), null, tint = colors.accentGold, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(t("notifications_master"), color = colors.accentGold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(onClick = onEnable, enabled = !requesting, modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = colors.accentGold,
                        contentColor = colors.textOnAccent, disabledContainerColor = colors.tintMedium)) {
                    if (requesting) CircularProgressIndicator(color = colors.textOnAccent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    else Text(t("notifications_master"), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
// ============================================================
// SHARED ROW / GLYPHS
// ============================================================

/**
 * The one selectable row the language, theme, method, Asr and source lists all
 * use (`OptionRow` in the port's design notes).
 *
 * @param leading optional leading slot (the theme preview swatch)
 * @param indicator trailing selection glyph
 * @param labelColor explicit label colour for the "gold when selected" lists
 */
@Composable
private fun OptionRow(
    label: String,
    modifier: Modifier = Modifier,
    labelSize: TextUnit = 16.sp,
    labelColor: Color? = null,
    secondary: String? = null,
    secondarySize: TextUnit = 11.sp,
    secondaryMaxLines: Int = 2,
    selected: Boolean = false,
    background: Color = Color.Transparent,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    leading: (@Composable () -> Unit)? = null,
    indicator: OptionIndicator = OptionIndicator.RADIO,
    ringSize: Dp = 22.dp,
    dotSize: Dp = 10.dp,
    onClick: () -> Unit
) {
    val colors = LocalThemeColors.current
    val shape = RoundedCornerShape(14.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        leading?.invoke()

        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                color = labelColor ?: colors.textWhite,
                fontSize = labelSize,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            if (secondary != null) {
                Text(
                    text = secondary,
                    color = colors.textMuted,
                    fontSize = secondarySize,
                    maxLines = secondaryMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                )
            }
        }

        when (indicator) {
            OptionIndicator.RADIO -> RadioMark(
                selected = selected,
                ringSize = ringSize,
                dotSize = dotSize
            )
            OptionIndicator.CHECK -> CheckMark(selected = selected)
        }
    }
}

/** Ring plus dot, used by the language list and the picker sheet. */
@Composable
private fun RadioMark(selected: Boolean, ringSize: Dp, dotSize: Dp) {
    val colors = LocalThemeColors.current
    Box(
        modifier = Modifier
            .size(ringSize)
            .clip(CircleShape)
            .border(
                BorderStroke(
                    if (selected) 2.dp else 1.5.dp,
                    if (selected) colors.accentGold else colors.borderStrong
                ),
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Box(Modifier.size(dotSize).clip(CircleShape).background(colors.accentGold))
        }
    }
}

/** Filled accent circle with a check, used by the theme list. */
@Composable
private fun CheckMark(selected: Boolean) {
    val colors = LocalThemeColors.current
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.background(colors.accentGold)
                } else {
                    Modifier.border(1.5.dp, colors.borderStrong, CircleShape)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = colors.textOnAccent
            )
        }
    }
}

/** The privacy consent square. */
@Composable
private fun CheckSquare(checked: Boolean, onToggle: () -> Unit) {
    val colors = LocalThemeColors.current
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(shape)
            .background(if (checked) colors.accentGold else Color.Transparent)
            .border(if (checked) 0.dp else 1.5.dp, colors.borderStrong, shape)
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = colors.textOnAccent
            )
        }
    }
}

// ============================================================
// PICKER OVERLAY
// ============================================================

/**
 * Bottom-sheet picker, ported from `WizardPage.PickerOverlay`.
 *
 * Rendered in-tree (not a `Dialog`) so it keeps the wizard's palette, its
 * `LayoutDirection` and its state; the dim backdrop is a full-screen sibling
 * that also closes on tap, exactly like the source's `overlayDim` `Column`.
 */
@Composable
private fun BoxScope.PickerOverlay(
    title: String,
    iconRes: Int,
    items: List<PickerItem>,
    onSelect: (String) -> Unit,
    onCancel: () -> Unit
) {
    val colors = LocalThemeColors.current
    val t = LocalWizardText.current
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    // Dim backdrop (click-away)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.overlayDim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCancel
            )
    )

    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .heightIn(max = screenHeight * 0.85f)
            .shadow(
                elevation = 24.dp,
                shape = sheetShape,
                ambientColor = colors.shadowFloating,
                spotColor = colors.shadowFloating
            )
            .clip(sheetShape)
            .background(colors.cardDark)
            // Absorb taps on the sheet's own surface: without this, a tap on a
            // gap between rows would fall through to the backdrop and dismiss
            // the sheet. The source's sheet is above its dim layer too.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { }
            .navigationBarsPadding()
            .padding(top = 10.dp)
    ) {
        // Drag handle
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(44.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colors.overlayDimSoft)
        )

        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.tintSoft)
                    .border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = colors.accentGold
                )
            }
            Text(
                text = title,
                color = colors.textWhite,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
        }

        HorizontalDivider(
            modifier = Modifier.fillMaxWidth(0.9f).align(Alignment.CenterHorizontally),
            color = colors.borderSoft
        )

        // Options
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 12.dp)
        ) {
            items.forEach { item ->
                OptionRow(
                    label = item.label,
                    labelSize = 15.sp,
                    labelColor = if (item.selected) colors.accentGold else colors.textWhite,
                    selected = item.selected,
                    indicator = OptionIndicator.RADIO,
                    background = if (item.selected) colors.tintSoft else Color.Transparent,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                    modifier = Modifier.padding(bottom = 4.dp),
                    onClick = { onSelect(item.id) }
                )
            }
        }

        // Cancel
        Box(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Button(
                onClick = onCancel,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(0.9f).height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.tintSoft,
                    contentColor = colors.textWhite
                )
            ) {
                Text(
                    text = t("cancel"),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

// ============================================================
// DIALOGS
// ============================================================

/** Single-action dialog: `promptAction.showDialog` with one button. */
@Composable
private fun InfoDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit
) {
    val colors = LocalThemeColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                color = colors.textWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = message,
                color = colors.textMuted,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = confirmLabel,
                    color = colors.accentGold,
                    fontWeight = FontWeight.Medium
                )
            }
        },
        containerColor = colors.cardDark,
        shape = RoundedCornerShape(20.dp)
    )
}

/** Two-action dialog: cancel (muted) + confirm (accent), as the source shows. */
@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalThemeColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                color = colors.textWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = message,
                color = colors.textMuted,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirmLabel,
                    color = colors.accentGold,
                    fontWeight = FontWeight.Medium
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = dismissLabel, color = colors.dialogCancel)
            }
        },
        containerColor = colors.cardDark,
        shape = RoundedCornerShape(20.dp)
    )
}

// ============================================================
// STEP TITLE / DESCRIPTION KEYS
// ============================================================

/** `stepTitle()` in the source. */
private fun stepTitleKey(step: Int): String = when (step) {
    WizardStep.LANGUAGE -> "wizard_language_title"
    WizardStep.PRIVACY -> "wizard_privacy_title"
    WizardStep.THEME -> "wizard_theme_title"
    WizardStep.LOCATION -> "wizard_location_title"
    WizardStep.CONVENTION -> "wizard_convention_title"
    else -> "notif_step_title"
}

/** `stepDescription()` in the source. */
private fun stepDescriptionKey(step: Int): String = when (step) {
    WizardStep.LANGUAGE -> "wizard_language_desc"
    WizardStep.PRIVACY -> "wizard_privacy_desc"
    WizardStep.THEME -> "wizard_theme_desc"
    WizardStep.LOCATION -> "wizard_location_desc"
    WizardStep.CONVENTION -> "wizard_convention_desc"
    else -> "notif_step_desc"
}

// ============================================================
// PLATFORM HELPERS
// ============================================================

/** Side margin: 32 dp on tablet-class windows, 24 dp on phones (source `isTablet()`). */
@Composable
private fun screenPadding(): Dp =
    if (Breakpoints.isTablet(currentBreakpoint())) 32.dp else 24.dp

/**
 * The source's `constraintSize({ maxWidth: Breakpoints.maxContentWidth(bp) })`.
 * Phones are unconstrained (the helper returns +inf), tablets are capped and the
 * caller centres the column.
 */
@Composable
private fun Modifier.wizardContentWidth(): Modifier {
    val maxWidth = Breakpoints.maxContentWidth(currentBreakpoint())
    return if (maxWidth.isFinite()) this.widthIn(max = maxWidth.dp) else this
}

/** True when prayer-reminder notifications can be posted right now. */
private fun hasNotificationPermission(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

/**
 * The hosting [Activity], needed for the interactive location permission flow.
 * Returns null when the wizard is rendered from a non-Activity context, which
 * `LocationProvider` handles by falling back to the current grant state.
 */
private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

/** `promptAction.showToast`; Android has two durations, so ms map to short/long. */
private fun toast(context: Context, message: String, long: Boolean = false) {
    Toast.makeText(context, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}
