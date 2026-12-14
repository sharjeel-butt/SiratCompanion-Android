package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.siratcompanion.android.location.LocationCache
import com.siratcompanion.android.location.LocationProvider
import com.siratcompanion.android.location.LocationRequestMode
import com.siratcompanion.android.settings.LocationMode
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch
import com.siratcompanion.android.location.TimezoneResolver
import com.siratcompanion.android.hijricalendar.HijriCalendarHelper
import com.siratcompanion.android.core.PrayerPdfRow
import com.siratcompanion.android.core.PrayerPdfModel
import com.siratcompanion.android.core.PdfExportHelper
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.siratcompanion.android.core.Breakpoints
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.ClockFormatHelper
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.hijricalendar.HIJRI_MONTH_NAMES
import com.siratcompanion.android.i18n.L
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.i18n.Strings
import com.siratcompanion.android.prayer.AsrShadowRule
import com.siratcompanion.android.prayer.CalculationMethod
import com.siratcompanion.android.prayer.ExtraTiming
import com.siratcompanion.android.prayer.PrayerManager
import com.siratcompanion.android.prayer.PrayerReminderService
import com.siratcompanion.android.prayer.PrayerModel
import com.siratcompanion.android.prayer.PrayerStatus
import com.siratcompanion.android.prayer.PrayerTimeCalculator
import com.siratcompanion.android.prayer.PrayerValidityPolicy
import com.siratcompanion.android.duas.DuaService
import com.siratcompanion.android.tasbih.TasbihManager
import com.siratcompanion.android.tasbih.TasbihStorage
import com.siratcompanion.android.ui.components.PageHeader
import com.siratcompanion.android.ui.components.PrayerSunPath
import com.siratcompanion.android.ramadan.RamadanHelper
import com.siratcompanion.android.ramadan.RamadanInfo
import com.siratcompanion.android.settings.CalculationSource
import com.siratcompanion.android.settings.LoadedSettings
import com.siratcompanion.android.settings.SettingsHelper
import com.siratcompanion.android.ui.screens.prayer.PrayerDay
import com.siratcompanion.android.ui.screens.prayer.rememberPrayerDay
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.ThemeColors
import com.siratcompanion.android.ui.theme.TypographyHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DEFAULT_SETTINGS = LoadedSettings(
    method = CalculationMethod.KARACHI,
    asr = AsrShadowRule.STANDARD,
    source = CalculationSource.LOCAL,
    showImsakList = true,
    showFirstThirdList = true,
    showMidnightList = true,
    showLastThirdList = true,
    showImsakSunpath = true,
    showFirstThirdSunpath = true,
    showMidnightSunpath = true,
    showLastThirdSunpath = true,
    showIslamicEvents = true,
    autoShowRamadanView = true
)

/**
 * Prayers tab screen, ported from `pages/Prayer.ets`.
 */
@Composable
fun PrayersScreen(modifier: Modifier = Modifier, onNavigate: (String) -> Unit = {}) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var pendingPdf by remember { mutableStateOf<PrayerPdfModel?>(null) }
    var isExporting by remember { mutableStateOf(false) }
    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val model = pendingPdf
        if (uri != null && model != null) {
            runCatching {
                PdfExportHelper.writePrayerTimetable(context.contentResolver, uri, model)
            }.onFailure {
                AppLogger.warn("PrayersScreen", "PDF write failed: ${it.message}")
            }
        }
        pendingPdf = null
        isExporting = false
    }
    val hijriOffset = AppState.hijriOffset
    val targetPrayer = AppState.prayerHighlightTarget
    var highlightedPrayerId by remember { mutableStateOf("") }

    LaunchedEffect(targetPrayer) {
        if (targetPrayer.isBlank()) return@LaunchedEffect
        highlightedPrayerId = targetPrayer
        AppState.consumePrayerHighlightTarget()
        delay(3_600)
        highlightedPrayerId = ""
    }

    val prayerStateVersion = AppState.version(StorageKeys.PRAYER_STATE_VERSION)
    val calcSettingsVersion = AppState.version(StorageKeys.CALC_SETTINGS_VERSION)
    val locationVersion = AppState.version(StorageKeys.LOCATION_VERSION) + prayerStateVersion
    val foregroundTick = AppState.version(StorageKeys.APP_FOREGROUND_TICK)
    var lifecycleLocationVersion by remember { mutableIntStateOf(0) }
    val calendarVersion = AppState.version(StorageKeys.HIJRI_CALENDAR_VERSION)
    val settingsRevision = PreferencesHelper.revision
    val tabRefreshTick = AppState.version(StorageKeys.TAB_REFRESH_TICK)
    val tasbihStateVersion = AppState.version(StorageKeys.TASBIH_STATE_VERSION)
    val prayerBindings by produceState(
        initialValue = emptyMap<String, Pair<Int, Int>>(),
        settingsRevision, tasbihStateVersion, strings.languageTag
    ) {
        value = withContext(Dispatchers.IO) {
            val tasbihs = TasbihStorage.load(TasbihManager.createDefaults()).tasbihs
            val duaLanguage = SettingsHelper.getDuaTranslationLang().let {
                if (it.isBlank() || it == "default") strings.languageTag else it
            }
            val duas = DuaService.loadDuas(context, duaLanguage, strings.languageTag)
            listOf("fajr", "dhuhr", "asr", "maghrib", "isha").associateWith { prayerId ->
                tasbihs.count { prayerId in it.boundPrayerIds } to
                    duas.count { prayerId in it.boundPrayerIds }
            }
        }
    }

    var dateOffset by rememberSaveable { mutableIntStateOf(0) }
    var dateRolloverVersion by remember { mutableIntStateOf(0) }
    var currentDeviceDate by remember { mutableStateOf(LocalDate.now()) }

    // HarmonyOS keeps the user's selected day unless it is Today. When the
    // screen remains mounted across midnight, force a rebuild only for Today
    // so prayer state is never read from or saved under yesterday's date key.
    LaunchedEffect(dateOffset) {
        while (true) {
            val latestDate = LocalDate.now()
            if (latestDate != currentDeviceDate) {
                currentDeviceDate = latestDate
                if (dateOffset == 0) {
                    dateRolloverVersion += 1
                }
            }
            delay(60_000)
        }
    }

    val todayDay = rememberPrayerDay(
        dayOffset = 0,
        calcSettingsVersion = calcSettingsVersion,
        locationVersion = locationVersion + dateRolloverVersion + lifecycleLocationVersion,
        hijriOffset = hijriOffset
    )
    val day = rememberPrayerDay(
        dayOffset = dateOffset,
        calcSettingsVersion = calcSettingsVersion,
        locationVersion = locationVersion + dateRolloverVersion + lifecycleLocationVersion,
        hijriOffset = hijriOffset
    )

    val settings by produceState(
        initialValue = DEFAULT_SETTINGS,
        settingsRevision,
        tabRefreshTick,
        calcSettingsVersion,
        strings.languageTag
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching { SettingsHelper.loadAll() }.getOrElse { DEFAULT_SETTINGS }
        }
    }

    // Visibility choices are UI state, not calculation data. Read them directly
    // on every preference revision so the already-mounted Prayers tab updates in
    // the same frame and never waits for the asynchronous loadAll round-trip.
    val liveSettings = settings.copy(
        showImsakList = PreferencesHelper.getBoolean(StorageKeys.SHOW_IMSAK_LIST, true),
        showFirstThirdList = PreferencesHelper.getBoolean(StorageKeys.SHOW_FIRST_THIRD_LIST, true),
        showMidnightList = PreferencesHelper.getBoolean(StorageKeys.SHOW_MIDNIGHT_LIST, true),
        showLastThirdList = PreferencesHelper.getBoolean(StorageKeys.SHOW_LAST_THIRD_LIST, true),
        showImsakSunpath = PreferencesHelper.getBoolean(StorageKeys.SHOW_IMSAK_SUNPATH, true),
        showFirstThirdSunpath = PreferencesHelper.getBoolean(StorageKeys.SHOW_FIRST_THIRD_SUNPATH, true),
        showMidnightSunpath = PreferencesHelper.getBoolean(StorageKeys.SHOW_MIDNIGHT_SUNPATH, true),
        showLastThirdSunpath = PreferencesHelper.getBoolean(StorageKeys.SHOW_LAST_THIRD_SUNPATH, true),
        showIslamicEvents = PreferencesHelper.getBoolean(StorageKeys.SHOW_ISLAMIC_EVENTS, true),
        autoShowRamadanView = PreferencesHelper.getBoolean(StorageKeys.AUTO_SHOW_RAMADAN_VIEW, true)
    )

    LaunchedEffect(lifecycleOwner, foregroundTick, strings.languageTag) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val changed = refreshGpsLocationSilently(context)
                if (changed) lifecycleLocationVersion += 1
                delay(15 * 60 * 1_000L)
            }
        }
    }

    val ramadanInfo by produceState<RamadanInfo?>(
        initialValue = null,
        hijriOffset,
        calendarVersion
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching { RamadanHelper.getRamadanInfo(hijriOffset) }.getOrNull()
        }
    }

    var nowMinutes by remember(todayDay) { mutableIntStateOf(nowInMinutes()) }
    LaunchedEffect(todayDay) {
        while (true) {
            nowMinutes = nowInMinutes()
            delay(30_000)
        }
    }

    val prayerState = remember(todayDay, nowMinutes) {
        todayDay?.let { resolvePrayerState(day = it, nowMinutes = nowMinutes) }
    }

    var countdown by remember { mutableStateOf("--:--:--") }
    LaunchedEffect(prayerState) {
        while (true) {
            countdown = prayerState?.let {
                formatCountdown(
                    nextPrayerEpochMillis(it.nextMinutes) - System.currentTimeMillis()
                )
            } ?: "--:--:--"
            delay(1_000)
        }
    }

    val monthNames = strings.array("hijri_months").takeIf { it.size == 12 } ?: HIJRI_MONTH_NAMES
    val hijriDate = if (todayDay != null) {
        buildString {
            append(monthNames.getOrElse(todayDay.hijri.month - 1) { "" })
            append(" ")
            append(todayDay.hijri.day)
            append(", ")
            append(todayDay.hijri.year)
            append(" ")
            append(strings.t("hijri_year_suffix"))
        }
    } else ""

    val isRamadan = ramadanInfo?.isRamadanNow == true
    val fastingEndTime = if (isRamadan && todayDay != null) {
        todayDay.prayers.firstOrNull { it.id == "maghrib" }?.time ?: ""
    } else ""

    val currentPrayerCanonical =
        prayerState?.current?.name.orEmpty()

    val currentPrayerPreferredUntil =
        if (
            todayDay != null &&
            currentPrayerCanonical.isNotBlank()
        ) {
            PrayerTimeCalculator.getPreferredPrayerWindowEnd(
                prayerName = currentPrayerCanonical,
                times = todayDay.times
            )
        } else {
            ""
        }

    val currentPrayerValidUntil =
        if (
            todayDay != null &&
            currentPrayerCanonical.isNotBlank()
        ) {
            PrayerTimeCalculator.getPrayerWindowEnd(
                prayerName = currentPrayerCanonical,
                times = todayDay.times,
                validityPolicy =
                    PrayerValidityPolicy.STANDARD
            )
        } else {
            ""
        }

    val currentPrayerValidUntilTomorrow = false

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
            .testTag("prayers_screen")
    ) {

        PageHeader(
            currentLanguage = strings.languageTag,
            hijriDateString = hijriDate,
            currentLocation = todayDay?.location?.cityName ?: "",
            isLoadingLocation = (todayDay == null),
            todayCurrentPrayerName = prayerState?.current?.let { prayerLabel(it, strings) } ?: "—",
            todayCurrentPrayerTime = prayerState?.current?.time ?: "--:--",
            todayNextPrayerName = prayerState?.next?.let { prayerLabel(it, strings) } ?: "—",
            todayNextPrayerTime = prayerState?.next?.time ?: "--:--",
            nextPrayerCountdown = countdown,
            currentPrayerPreferredUntil = currentPrayerPreferredUntil,
            currentPrayerValidUntil = currentPrayerValidUntil,
            currentPrayerValidUntilTomorrow = currentPrayerValidUntilTomorrow,
            calcMethod = settings.method,
            asrRule = settings.asr,
            calcSource = settings.source,
            isRamadan = isRamadan,
            fastingEndTime = fastingEndTime,
            formatTime = { ClockFormatHelper.reformat(it) }
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .testTag("prayers_scrollable_content")
        ) {
            Spacer(Modifier.height(16.dp))

            if (day != null) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth()
            ) {
                val availableWidth = this.maxWidth
                val breakpoint = Breakpoints.forWidth(availableWidth.value)
                val isTablet = Breakpoints.isTablet(breakpoint)

                if (isTablet) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .widthIn(max = Breakpoints.maxContentWidth(breakpoint).dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        PrayersTimelineSection(
                            day = day,
                            dateOffset = dateOffset,
                            strings = strings,
                            colors = colors,
                            showImsak = liveSettings.showImsakList,
                            showFirstThird = liveSettings.showFirstThirdList,
                            showMidnight = liveSettings.showMidnightList,
                            showLastThird = liveSettings.showLastThirdList,
                            highlightedPrayerId = highlightedPrayerId,
                            onPreviousDay = { dateOffset -= 1 },
                            onNextDay = { dateOffset += 1 },
                            onToday = { dateOffset = 0 },
                            onExportPdf = {
                                if (!isExporting) {
                                    isExporting = true
                                    scope.launch {
                                        val model = withContext(Dispatchers.IO) {
                                            buildPrayerPdfModel(day, settings, hijriOffset, strings)
                                        }
                                        if (model == null) {
                                            isExporting = false
                                        } else {
                                            pendingPdf = model
                                            pdfLauncher.launch("Prayer_Timetable_${day.hijri.year}_${day.hijri.month}.pdf")
                                        }
                                    }
                                }
                            },
                            isExporting = isExporting,
                            onMarkAll = { markAllPrayed(context, day) },
                            onTogglePrayer = { prayerId, checked ->
                                markPrayer(context, day, prayerId, checked)
                            },
                            prayerBindings = prayerBindings,
                            onOpenTasbih = { prayerId -> onNavigate("tasbih/$prayerId") },
                            onOpenDuas = { prayerId -> onNavigate("duas/$prayerId") },
                            modifier = Modifier.weight(if (Breakpoints.isLarge(breakpoint)) 0.85f else 1f).testTag("prayer_supporting_pane")
                        )

                        if (settings.source == CalculationSource.LOCAL) {
                            PrayerSunPathForDay(
                                day = day,
                                settings = liveSettings,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth().testTag("prayer_primary_pane")) {
                        if (settings.source == CalculationSource.LOCAL) {
                            PrayerSunPathForDay(
                                day = day,
                                settings = liveSettings,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            Spacer(Modifier.height(14.dp))
                        }

                        PrayersTimelineSection(
                            day = day,
                            dateOffset = dateOffset,
                            strings = strings,
                            colors = colors,
                            showImsak = liveSettings.showImsakList,
                            showFirstThird = liveSettings.showFirstThirdList,
                            showMidnight = liveSettings.showMidnightList,
                            showLastThird = liveSettings.showLastThirdList,
                            highlightedPrayerId = highlightedPrayerId,
                            onPreviousDay = { dateOffset -= 1 },
                            onNextDay = { dateOffset += 1 },
                            onToday = { dateOffset = 0 },
                            onExportPdf = {
                                if (!isExporting) {
                                    isExporting = true
                                    scope.launch {
                                        val model = withContext(Dispatchers.IO) {
                                            buildPrayerPdfModel(day, settings, hijriOffset, strings)
                                        }
                                        if (model == null) {
                                            isExporting = false
                                        } else {
                                            pendingPdf = model
                                            pdfLauncher.launch("Prayer_Timetable_${day.hijri.year}_${day.hijri.month}.pdf")
                                        }
                                    }
                                }
                            },
                            isExporting = isExporting,
                            onMarkAll = { markAllPrayed(context, day) },
                            onTogglePrayer = { prayerId, checked ->
                                markPrayer(context, day, prayerId, checked)
                            },
                            prayerBindings = prayerBindings,
                            onOpenTasbih = { prayerId -> onNavigate("tasbih/$prayerId") },
                            onOpenDuas = { prayerId -> onNavigate("duas/$prayerId") }
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun PrayerSunPathForDay(
    day: PrayerDay,
    settings: LoadedSettings,
    modifier: Modifier = Modifier
) {
    PrayerSunPath(
        prayers = day.prayers,
        sunriseTime = day.extraTime("sunrise"),
        sunsetTime = day.extraTime("sunset"),
        imsakTime = day.extraTime("imsak"),
        firstThirdTime = day.extraTime("firstThird"),
        midnightTime = day.extraTime("midnight"),
        lastThirdTime = day.extraTime("lastThird"),
        showImsakGuide = settings.showImsakSunpath,
        showFirstThirdGuide = settings.showFirstThirdSunpath,
        showMidnightGuide = settings.showMidnightSunpath,
        showLastThirdGuide = settings.showLastThirdSunpath,
        modifier = modifier.testTag("prayer_sun_path")
    )
}

private fun PrayerDay.extraTime(id: String): String {
    val stored = extras.firstOrNull { it.id.equals(id, ignoreCase = true) }?.time
    if (!stored.isNullOrBlank() && stored != "--:--") return stored

    // Some PrayerDay producers omit derived extra rows even though the Sun Path
    // supports them. Derive the missing values from the core astronomical times
    // so an enabled guide always has a drawable time.
    val fajr = prayers.firstOrNull { it.id.equals("fajr", true) }
        ?.time?.let(::minutesFromTime)
    val sunrise = extras.firstOrNull { it.id.equals("sunrise", true) }
        ?.time?.let(::minutesFromTime)
    val sunset = extras.firstOrNull { it.id.equals("sunset", true) }
        ?.time?.let(::minutesFromTime)
    val derivedMinutes = when (id) {
        "imsak" -> fajr?.minus(10)
        "firstThird", "midnight", "lastThird" -> {
            if (sunrise == null || sunset == null) null else {
                val nextSunrise = if (sunrise <= sunset) sunrise + MINUTES_PER_DAY else sunrise
                val nightLength = nextSunrise - sunset
                when (id) {
                    "firstThird" -> sunset + nightLength / 3
                    "midnight" -> sunset + nightLength / 2
                    else -> sunset + (nightLength * 2) / 3
                }
            }
        }
        else -> null
    } ?: return "--:--"
    val normalized = ((derivedMinutes % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
    return String.format(Locale.US, "%02d:%02d", normalized / 60, normalized % 60)
}

private data class TimelineRow(
    val kind: TimelineRowKind,
    val id: String,
    val time: String,
    val sortMinutes: Int,
    val prayer: PrayerModel? = null,
    val extra: ExtraTiming? = null
)

private enum class TimelineRowKind {
    PRAYER,
    EXTRA
}

private val NIGHT_EXTRA_IDS = setOf("firstThird", "midnight", "lastThird")

private data class HeaderPrayerState(
    val current: PrayerModel,
    val next: PrayerModel,
    val nextMinutes: Int
)

private const val MINUTES_PER_DAY = 24 * 60

private fun nowInMinutes(): Int {
    val now = LocalTime.now()
    return now.hour * 60 + now.minute
}

private fun minutesFromTime(time: String?): Int? {
    if (time.isNullOrBlank() || time == "--:--") return null
    val parts = time.trim().split(" ")
    val hm = parts[0].split(":")
    if (hm.size != 2) return null
    var hours = hm[0].toIntOrNull() ?: return null
    val minutes = hm[1].toIntOrNull() ?: return null
    if (parts.size == 2) {
        when (parts[1].uppercase(Locale.US)) {
            "PM" -> if (hours != 12) hours += 12
            "AM" -> if (hours == 12) hours = 0
        }
    }
    if (hours !in 0..23 || minutes !in 0..59) return null
    return hours * 60 + minutes
}

private fun resolvePrayerState(day: PrayerDay, nowMinutes: Int): HeaderPrayerState? {
    val rows = day.prayers.mapNotNull { prayer ->
        val minutes = minutesFromTime(prayer.time) ?: return@mapNotNull null
        prayer to minutes
    }
    if (rows.isEmpty()) return null

    val nextIndex = rows.indexOfFirst { it.second > nowMinutes }
    return when {
        nextIndex < 0 -> HeaderPrayerState(
            current = rows.last().first,
            next = rows.first().first,
            nextMinutes = rows.first().second + MINUTES_PER_DAY
        )
        nextIndex == 0 -> HeaderPrayerState(
            current = rows.last().first,
            next = rows.first().first,
            nextMinutes = rows.first().second
        )
        else -> HeaderPrayerState(
            current = rows[nextIndex - 1].first,
            next = rows[nextIndex].first,
            nextMinutes = rows[nextIndex].second
        )
    }
}

private fun nextPrayerEpochMillis(nextMinutes: Int): Long {
    val dayOffset = (nextMinutes / MINUTES_PER_DAY).toLong()
    val normalizedMinutes = nextMinutes % MINUTES_PER_DAY
    return LocalDate.now()
        .plusDays(dayOffset)
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli() + normalizedMinutes * 60_000L
}

private fun formatCountdown(remainingMillis: Long): String {
    val totalSeconds = (remainingMillis / 1_000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
}

private fun prayerLabel(prayer: PrayerModel, strings: Strings): String {
    // The persistent id remains "dhuhr" on Friday; PrayerManager changes only
    // the display name. Honour that name before translating by the stable id.
    if (prayer.id.equals("dhuhr", ignoreCase = true) &&
        prayer.name.equals("Jummah", ignoreCase = true)
    ) {
        return strings.t("prayer_jummah").takeUnless {
            it.isBlank() || it == "prayer_jummah"
        } ?: prayer.name
    }
    val key = when (prayer.id.lowercase()) {
        "fajr" -> "prayer_fajr"
        "dhuhr" -> "prayer_dhuhr"
        "asr" -> "prayer_asr"
        "maghrib" -> "prayer_maghrib"
        "isha" -> "prayer_isha"
        "jummah" -> "prayer_jummah"
        else -> return prayer.name
    }
    val loc = strings.t(key)
    return loc.ifBlank { prayer.name }
}

private suspend fun refreshGpsLocationSilently(
    context: android.content.Context
): Boolean = withContext(Dispatchers.IO) {
    if (SettingsHelper.getLocationMode() != LocationMode.GPS) return@withContext false
    runCatching {
        val fresh = LocationProvider.fetchLocationData(
            context = context.applicationContext,
            mode = LocationRequestMode.SILENT
        )
        val cached = LocationCache.load()
        val changed = cached == null ||
                kotlin.math.abs(fresh.latitude - cached.latitude) >= 0.0001 ||
                kotlin.math.abs(fresh.longitude - cached.longitude) >= 0.0001 ||
                fresh.cityName != cached.cityName
        if (changed) {
            LocationCache.save(fresh.latitude, fresh.longitude, fresh.cityName)
            AppLogger.info("PrayersScreen", "Silent GPS refresh updated cached location")
        }
        changed
    }.onFailure {
        AppLogger.debug("PrayersScreen", "Silent GPS refresh skipped: ${it.message}")
    }.getOrDefault(false)
}

private suspend fun buildPrayerPdfModel(
    day: PrayerDay,
    settings: LoadedSettings,
    hijriOffset: Int,
    strings: Strings
): PrayerPdfModel? {
    val days = HijriCalendarHelper.buildMonthDays(
        year = day.hijri.year,
        month = day.hijri.month,
        offsetDays = hijriOffset,
        anchor = day.date.toLocalDateForPdf()
    )
    if (days.isEmpty()) return null

    val offsets = SettingsHelper.getPrayerOffsets()
    val highLat = SettingsHelper.getHighLatRule()
    val advanced = SettingsHelper.getAdvancedCalcSettings()
    val monthNames = strings.array("hijri_months").takeIf { it.size == 12 } ?: HIJRI_MONTH_NAMES
    val hijriMonth = monthNames.getOrElse(day.hijri.month - 1) { day.hijri.month.toString() }
    val gregorianFormat = DateTimeFormatter.ofPattern("d/M", Locale.getDefault())
    val rows = days.map { calendarDay ->
        val date = Date.from(calendarDay.gregorianDate.atStartOfDay(ZoneId.systemDefault()).toInstant())
        val times = PrayerTimeCalculator.calculate(
            date = date,
            latitude = day.location.latitude,
            longitude = day.location.longitude,
            timezoneOffset = TimezoneResolver.effectiveOffsetForLocation(
                day.location.latitude, day.location.longitude, date
            ),
            method = settings.method,
            asrRule = settings.asr,
            highLatRule = highLat,
            advanced = advanced
        )
        PrayerPdfRow(
            hijriDate = "${calendarDay.hijri.day} $hijriMonth",
            gregorianDate = calendarDay.gregorianDate.format(gregorianFormat),
            fajr = ClockFormatHelper.reformat(PrayerManager.offsetTime(times.fajr, offsets.fajr)),
            dhuhr = ClockFormatHelper.reformat(PrayerManager.offsetTime(times.dhuhr, offsets.dhuhr)),
            asr = ClockFormatHelper.reformat(PrayerManager.offsetTime(times.asr, offsets.asr)),
            maghrib = ClockFormatHelper.reformat(PrayerManager.offsetTime(times.maghrib, offsets.maghrib)),
            isha = ClockFormatHelper.reformat(PrayerManager.offsetTime(times.isha, offsets.isha))
        )
    }
    val start = days.first().gregorianDate
    val end = days.last().gregorianDate
    val spanFormat = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.getDefault())
    return PrayerPdfModel(
        title = "$hijriMonth ${day.hijri.year} ${strings.t("hijri_year_suffix")}",
        subtitle = "${start.format(spanFormat)} – ${end.format(spanFormat)} · ${day.location.cityName}",
        generatedBy = strings.t("generated_by"),
        dateHeader = strings.t("export_date"),
        prayerHeaders = listOf("prayer_fajr", "prayer_dhuhr", "prayer_asr", "prayer_maghrib", "prayer_isha")
            .map(strings::t),
        rows = rows,
        isRtl = strings.isRtl
    )
}

private fun Date.toLocalDateForPdf(): LocalDate =
    toInstant().atZone(ZoneId.systemDefault()).toLocalDate()

private fun canMarkPrayer(day: PrayerDay, prayer: PrayerModel): Boolean {
    val viewedDate = day.date.toInstant()
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
    val today = LocalDate.now()

    if (viewedDate.isAfter(today)) return false
    if (viewedDate.isBefore(today)) return true

    // Today must use the same device-local clock that drives the page's
    // current/next prayer header. Do not use persisted checked state or status.
    val prayerMinutes = minutesFromTime(prayer.time) ?: return false
    val now = LocalTime.now()
    val currentMinutes = now.hour * 60 + now.minute
    return prayerMinutes <= currentMinutes
}

private fun markPrayer(
    context: android.content.Context,
    day: PrayerDay,
    prayerId: String,
    prayed: Boolean
) {
    runCatching {
        val target = day.prayers.firstOrNull { it.id == prayerId } ?: return
        if (
            prayed &&
            !canMarkPrayer(day, target)
        ) {
            return
        }

        val dateKey = PrayerManager.getDateKeyForDate(day.date)
        val updated = day.prayers.map { prayer ->
            if (prayer.id == prayerId) prayer.copy(checked = prayed) else prayer
        }
        PrayerManager.saveStateForDate(dateKey, updated)
        if (prayed) {
            PrayerReminderService.cancelForPrayer(context, prayerId, dateKey)
        } else {
            PrayerReminderService.rescheduleAllAsync(context)
        }
    }.onFailure {
        AppLogger.warn("PrayersScreen", "markPrayer($prayerId) failed: ${it.message}")
    }
}

private fun markAllPrayed(
    context: android.content.Context,
    day: PrayerDay
) {
    runCatching {
        var changed = false
        val updated = day.prayers.map { prayer ->
            // Preserve checked rows and all prayers whose time has not arrived.
            if (
                prayer.checked ||
                !canMarkPrayer(day, prayer)
            ) {
                prayer
            } else {
                changed = true
                prayer.copy(checked = true)
            }
        }
        if (!changed) return

        val dateKey = PrayerManager.getDateKeyForDate(day.date)
        PrayerManager.saveStateForDate(dateKey, updated)
        PrayerReminderService.rescheduleAllAsync(context)
    }.onFailure {
        AppLogger.warn("PrayersScreen", "markAllPrayed failed: ${it.message}")
    }
}

@Composable
private fun PrayersTimelineSection(
    day: PrayerDay,
    dateOffset: Int,
    strings: Strings,
    colors: ThemeColors,
    showImsak: Boolean,
    showFirstThird: Boolean,
    showMidnight: Boolean,
    showLastThird: Boolean,
    highlightedPrayerId: String,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onToday: () -> Unit,
    onExportPdf: () -> Unit,
    isExporting: Boolean,
    onMarkAll: () -> Unit,
    onTogglePrayer: (String, Boolean) -> Unit,
    prayerBindings: Map<String, Pair<Int, Int>>,
    onOpenTasbih: (String) -> Unit,
    onOpenDuas: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("prayer_timeline"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = strings.t("todays_prayers"),
                    color = colors.textWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${day.prayers.count { it.checked }} / ${day.prayers.size}",
                    color = colors.textWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            // Mark All is enabled when at least one elapsed prayer remains.
            // Future prayers are excluded by canMarkPrayer and remain untouched.
            val canMarkAll = day.prayers.any { prayer ->
                !prayer.checked && canMarkPrayer(day, prayer)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier.size(42.dp).clip(CircleShape)
                        .background(colors.cardDark)
                        .border(BorderStroke(1.dp, colors.borderSoft), CircleShape)
                        .clickable(enabled = !isExporting, onClick = onExportPdf)
                        .testTag("prayer_export_pdf"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (isExporting) "…" else "PDF", color = colors.accentGold,
                        fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, softWrap = false)
                }
                Row(
                    modifier = Modifier.height(42.dp).widthIn(min = 104.dp, max = 132.dp)
                        .clip(CircleShape).background(colors.cardDark)
                        .border(BorderStroke(1.dp, colors.borderSoft), CircleShape)
                        .clickable(enabled = canMarkAll, onClick = onMarkAll)
                        .testTag("prayer_mark_all").padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(painter = painterResource(R.drawable.ic_check), contentDescription = null,
                        tint = colors.accentGold.copy(alpha = if (canMarkAll) 1f else 0.4f),
                        modifier = Modifier.size(13.dp))
                    Spacer(Modifier.size(5.dp))
                    Text(text = strings.t("mark_all"),
                        color = colors.accentGold.copy(alpha = if (canMarkAll) 1f else 0.4f),
                        fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center)
                }
            }
        }

        PrayerDateNavigationRow(
            day = day,
            dateOffset = dateOffset,
            strings = strings,
            colors = colors,
            onPreviousDay = onPreviousDay,
            onNextDay = onNextDay,
            onToday = onToday
        )

        val timelineRows = remember(
            day,
            showImsak,
            showFirstThird,
            showMidnight,
            showLastThird
        ) {
            buildCombinedTimeline(
                day = day,
                showImsak = showImsak,
                showFirstThird = showFirstThird,
                showMidnight = showMidnight,
                showLastThird = showLastThird
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.cardDark)
                .border(
                    BorderStroke(1.dp, colors.borderSoft),
                    RoundedCornerShape(14.dp)
                )
                .padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            timelineRows.forEach { row ->
                when (row.kind) {
                    TimelineRowKind.PRAYER -> {
                        val prayer = row.prayer ?: return@forEach
                        PrayerRowCard(
                            prayer = prayer,
                            strings = strings,
                            colors = colors,
                            isHighlighted = prayer.id == highlightedPrayerId,
                            markedAtText = markedAtSuffix(
                                date = day.date,
                                prayerId = prayer.id
                            ),
                            isCheckable = prayer.checked || canMarkPrayer(day, prayer),
                            tasbihCount = prayerBindings[prayer.id]?.first ?: 0,
                            duaCount = prayerBindings[prayer.id]?.second ?: 0,
                            onOpenTasbih = { onOpenTasbih(prayer.id) },
                            onOpenDuas = { onOpenDuas(prayer.id) },
                            onToggle = {
                                onTogglePrayer(prayer.id, !prayer.checked)
                            }
                        )
                    }

                    TimelineRowKind.EXTRA -> {
                        val extra = row.extra ?: return@forEach
                        ExtraTimingRowCard(
                            extra = extra,
                            strings = strings,
                            colors = colors
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

private fun buildCombinedTimeline(
    day: PrayerDay,
    showImsak: Boolean,
    showFirstThird: Boolean,
    showMidnight: Boolean,
    showLastThird: Boolean
): List<TimelineRow> {
    val rows = mutableListOf<TimelineRow>()

    day.prayers.forEach { prayer ->
        rows += TimelineRow(
            kind = TimelineRowKind.PRAYER,
            id = prayer.id,
            time = prayer.time,
            sortMinutes = timelineSortMinutes(
                id = prayer.id,
                time = prayer.time,
                isExtra = false
            ),
            prayer = prayer
        )
    }

    day.extras.forEach { extra ->
        val visible = when (extra.id) {
            "imsak" -> showImsak
            "firstThird" -> showFirstThird
            "midnight" -> showMidnight
            "lastThird" -> showLastThird
            // Sunrise and sunset are core astronomical markers and remain visible.
            else -> true
        }
        if (!visible) return@forEach

        rows += TimelineRow(
            kind = TimelineRowKind.EXTRA,
            id = extra.id,
            time = extra.time,
            sortMinutes = timelineSortMinutes(
                id = extra.id,
                time = extra.time,
                isExtra = true
            ),
            extra = extra
        )
    }

    return rows.sortedWith(
        compareBy<TimelineRow> { it.sortMinutes }
            .thenBy { if (it.kind == TimelineRowKind.EXTRA) 0 else 1 }
    )
}

private fun timelineSortMinutes(
    id: String,
    time: String,
    isExtra: Boolean
): Int {
    val minutes = minutesFromTime(time) ?: return Int.MAX_VALUE
    return if (isExtra && id in NIGHT_EXTRA_IDS && minutes < 12 * 60) {
        minutes + MINUTES_PER_DAY
    } else {
        minutes
    }
}

@Composable
private fun PrayerDateNavigationRow(
    day: PrayerDay,
    dateOffset: Int,
    strings: Strings,
    colors: ThemeColors,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onToday: () -> Unit
) {
    val monthNames = strings.array("hijri_months")
        .takeIf { it.size == 12 }
        ?: HIJRI_MONTH_NAMES
    val viewedDateLabel = buildString {
        append(monthNames.getOrElse(day.hijri.month - 1) { "" })
        append(" ")
        append(day.hijri.day)
        append(", ")
        append(day.hijri.year)
        append(" ")
        append(strings.t("hijri_year_suffix"))
    }

    Row(
        modifier = Modifier.fillMaxWidth().testTag("prayer_date_navigation"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DateNavigationButton(
            contentDescription = strings.t("previous_day"),
            testTag = "prayer_previous_day",
            rotation = if (strings.isRtl) 0f else 180f,
            colors = colors,
            onClick = onPreviousDay
        )

        Text(
            text = viewedDateLabel,
            color = colors.accentGold,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        DateNavigationButton(
            contentDescription = strings.t("next_day"),
            testTag = "prayer_next_day",
            rotation = if (strings.isRtl) 180f else 0f,
            colors = colors,
            onClick = onNextDay
        )

        if (dateOffset != 0) {
            Text(
                text = strings.t("today"),
                color = colors.accentGold,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.cardDark)
                    .border(BorderStroke(1.dp, colors.borderSoft), CircleShape)
                    .clickable(onClick = onToday)
                    .testTag("prayer_today")
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            )
        }
    }
}

@Composable
private fun DateNavigationButton(
    contentDescription: String,
    testTag: String,
    rotation: Float,
    colors: ThemeColors,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(colors.cardDark)
            .border(BorderStroke(1.dp, colors.borderSoft), CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = contentDescription,
            tint = colors.accentGold,
            modifier = Modifier.size(16.dp).rotate(rotation)
        )
    }
}

@Composable
private fun PrayerRowCard(
    prayer: PrayerModel,
    strings: Strings,
    colors: ThemeColors,
    isHighlighted: Boolean,
    markedAtText: String,
    isCheckable: Boolean,
    tasbihCount: Int,
    duaCount: Int,
    onOpenTasbih: () -> Unit,
    onOpenDuas: () -> Unit,
    onToggle: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val isNext = prayer.status == PrayerStatus.NEXT

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (isHighlighted) colors.tintMedium else colors.cardDark
            )
            .border(
                border = BorderStroke(
                    width = if (isHighlighted) 2.dp else if (isNext) 1.5.dp else 1.dp,
                    color = if (isHighlighted || isNext) colors.accentGold else colors.borderSoft
                ),
                shape = shape
            )
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = isCheckable) { if (isCheckable) onToggle() }
                    .background(
                        when {
                            prayer.checked -> colors.accentGold
                            isCheckable -> colors.tintMedium
                            else -> colors.tintMedium.copy(alpha = 0.35f)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (prayer.checked) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = colors.primaryGreen,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Column {
                Text(
                    text = prayerLabel(prayer, strings),
                    color = if (isCheckable || prayer.checked) {
                        colors.textWhite
                    } else {
                        colors.textMuted
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (prayer.arabicName.isNotBlank()) {
                    Text(
                        text = prayer.arabicName,
                        color = colors.accentGold.copy(alpha = 0.8f),
                        fontSize = 12.sp,
                        fontFamily = TypographyHelper.getPreferredArabicFont()
                    )
                }
                if (prayer.checked && markedAtText.isNotBlank()) {
                    Text(
                        text = markedAtText,
                        color = colors.textMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (tasbihCount > 0) {
                PrayerBindingPill(
                    iconRes = R.drawable.tab_tasbih,
                    count = tasbihCount,
                    colors = colors,
                    onClick = onOpenTasbih
                )
            }

            if (duaCount > 0) {
                PrayerBindingPill(
                    iconRes = R.drawable.ic_dua,
                    count = duaCount,
                    colors = colors,
                    onClick = onOpenDuas
                )
            }
            Text(
                text = ClockFormatHelper.reformat(prayer.time),
                color = if (isNext) colors.accentGold else colors.textWhite,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun PrayerBindingPill(
    iconRes: Int,
    count: Int,
    colors: ThemeColors,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(colors.tintSubtle)
            .border(1.dp, colors.borderSoft, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = colors.accentGold,
            modifier = Modifier.size(14.dp)
        )

        Text(
            text = count.toString(),
            color = colors.accentGold,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun markedAtSuffix(date: Date, prayerId: String): String {
    val dateKey = PrayerManager.getDateKeyForDate(date)
    val markedAt = PrayerManager.getMarkedAt(dateKey, prayerId) ?: return ""
    if (markedAt <= 0L) return ""
    val formatted = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(markedAt))
    return "· $formatted"
}

@Composable
private fun ExtraTimingRowCard(
    extra: ExtraTiming,
    strings: Strings,
    colors: ThemeColors
) {
    val iconRes = when (extra.id) {
        "imsak" -> R.drawable.ic_imsak
        "sunrise" -> R.drawable.ic_sunrise
        "sunset" -> R.drawable.ic_sunset
        "firstThird" -> R.drawable.ic_night_first_third
        "midnight" -> R.drawable.ic_midnight
        "lastThird" -> R.drawable.ic_night_last_third
        else -> R.drawable.ic_clock
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.tintSubtle)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = translateEventName(extra.name) { strings.t(it) },
                color = colors.textMuted,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (strings.languageTag != "ar" && extra.arabicName.isNotBlank()) {
                Text(
                    text = extra.arabicName,
                    color = colors.textMuted.copy(alpha = 0.65f),
                    fontSize = 12.sp,
                    fontFamily = TypographyHelper.getPreferredArabicFont(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = ClockFormatHelper.reformat(extra.time),
            color = colors.textMuted,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Shared page header used by Home and Prayer.
 */
@Composable
private fun PrayersHeader(
    currentLanguage: String = "en",
    hijriDateString: String = "",
    currentLocation: String = "",
    isLoadingLocation: Boolean = true,

    todayCurrentPrayerName: String = "—",
    todayCurrentPrayerTime: String = "--:--",

    todayNextPrayerName: String = "—",
    todayNextPrayerTime: String = "--:--",
    nextPrayerCountdown: String = "--:--:--",

    calcMethod: CalculationMethod = CalculationMethod.KARACHI,
    asrRule: AsrShadowRule = AsrShadowRule.STANDARD,
    calcSource: CalculationSource = CalculationSource.LOCAL,

    showCalcPills: Boolean = true,
    isRamadan: Boolean = false,
    fastingEndTime: String = "",

    formatTime: (String) -> String = { it },

    onOpenLocationSettings: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenRamadanDetails: () -> Unit = {},

    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val isRtl = L.isRtlLang(currentLanguage)

    val translate: (String) -> String =
        remember(currentLanguage) {
            { key: String ->
                L.get(key, currentLanguage)
            }
        }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.primaryGreen)
            .padding(horizontal = 16.dp)
    ) {
        HeaderIdentitySection(
            colors = colors,
            hijriDateString = hijriDateString,
            currentLocation = currentLocation,
            isLoadingLocation = isLoadingLocation,
            isRtl = isRtl,
            onOpenLocationSettings = onOpenLocationSettings
        )

        CurrentNextPrayerCard(
            colors = colors,
            currentPrayerLabel = translate("current_prayer"),
            currentPrayerName = translateEventName(
                raw = todayCurrentPrayerName,
                translate = translate
            ),
            currentPrayerTime = formatTimeSafely(
                value = todayCurrentPrayerTime,
                formatter = formatTime
            ),
            nextPrayerLabel = translate("next_prayer"),
            nextPrayerName = translateEventName(
                raw = todayNextPrayerName,
                translate = translate
            ),
            nextPrayerTime = formatTimeSafely(
                value = todayNextPrayerTime,
                formatter = formatTime
            ),
            nextPrayerCountdown = nextPrayerCountdown,
            remainingLabel = translate("remaining")
        )

        when {
            isRamadan -> {
                FastingWindowRow(
                    colors = colors,
                    fastingEndsAtLabel = translate("fasting_ends_at"),
                    fastingEndTime = formatTimeSafely(
                        value = fastingEndTime,
                        formatter = formatTime
                    ),
                    detailsLabel = translate("details_view"),
                    isRtl = isRtl,
                    onClick = onOpenRamadanDetails
                )
            }

            showCalcPills -> {
                CalculationPillsRow(
                    colors = colors,
                    currentLanguage = currentLanguage,
                    calcMethod = calcMethod,
                    asrRule = asrRule,
                    calcSource = calcSource,
                    onOpenSettings = onOpenSettings
                )
            }
        }
    }
}

// ============================================================
// ROW 1: HIJRI DATE + LOCATION
// ============================================================

@Composable
private fun HeaderIdentitySection(
    colors: ThemeColors,
    hijriDateString: String,
    currentLocation: String,
    isLoadingLocation: Boolean,
    isRtl: Boolean,
    onOpenLocationSettings: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start
    ) {
        HijriDatePill(
            colors = colors,
            hijriDateString = hijriDateString
        )

        LocationPill(
            colors = colors,
            currentLocation = currentLocation,
            isLoadingLocation = isLoadingLocation,
            isRtl = isRtl,
            onClick = onOpenLocationSettings
        )
    }
}

@Composable
private fun HijriDatePill(
    colors: ThemeColors,
    hijriDateString: String
) {
    Row(
        modifier = Modifier
            .height(30.dp)
            .clip(CircleShape)
            .background(colors.cardDark)
            .border(
                border = BorderStroke(
                    width = 1.dp,
                    color = colors.borderSoft
                ),
                shape = CircleShape
            )
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(
                R.drawable.ic_nav_calendar
            ),
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = colors.accentGold
        )

        Text(
            text = hijriDateString,
            color = colors.accentGold,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LocationPill(
    colors: ThemeColors,
    currentLocation: String,
    isLoadingLocation: Boolean,
    isRtl: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .padding(top = 6.dp)
            .height(38.dp)
            .clip(CircleShape)
            .background(colors.cardDark)
            .border(
                border = BorderStroke(
                    width = 1.dp,
                    color = colors.borderSoft
                ),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(
                start = 14.dp,
                end = 12.dp
            ),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_pin),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = colors.accentGold
        )

        Text(
            text = currentLocation,
            color = colors.textWhite,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(
                weight = 1f,
                fill = false
            )
        )

        if (isLoadingLocation) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = colors.accentGold,
                strokeWidth = 2.dp
            )
        } else {
            Icon(
                painter = painterResource(
                    R.drawable.ic_chevron_right
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(16.dp)
                    .rotate(
                        if (isRtl) 180f else 0f
                    ),
                tint = colors.accentGold.copy(
                    alpha = 0.7f
                )
            )
        }
    }
}

// ============================================================
// ROW 2: CURRENT + NEXT PRAYER
// ============================================================

@Composable
private fun CurrentNextPrayerCard(
    colors: ThemeColors,

    currentPrayerLabel: String,
    currentPrayerName: String,
    currentPrayerTime: String,

    nextPrayerLabel: String,
    nextPrayerName: String,
    nextPrayerTime: String,
    nextPrayerCountdown: String,
    remainingLabel: String
) {
    val shape = RoundedCornerShape(19.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = 4.dp,
                bottom = 12.dp
            )
            .clip(shape)
            .background(colors.cardDark)
            .border(
                border = BorderStroke(
                    width = 1.dp,
                    color = colors.borderSoft
                ),
                shape = shape
            )
            .padding(
                horizontal = 16.dp,
                vertical = 12.dp
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.Start
    ) {
        CurrentPrayerSection(
            colors = colors,
            label = currentPrayerLabel,
            prayerName = currentPrayerName,
            prayerTime = currentPrayerTime
        )

        HorizontalDivider(
            modifier = Modifier.fillMaxWidth(),
            color = colors.borderSoft
        )

        NextPrayerSection(
            colors = colors,
            label = nextPrayerLabel,
            prayerName = nextPrayerName,
            prayerTime = nextPrayerTime,
            countdown = nextPrayerCountdown,
            remainingLabel = remainingLabel
        )
    }
}

@Composable
private fun CurrentPrayerSection(
    colors: ThemeColors,
    label: String,
    prayerName: String,
    prayerTime: String
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        horizontalAlignment = Alignment.Start
    ) {
        SectionCaption(
            label = label,
            colors = colors
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = prayerName,
                color = colors.textWhite,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = prayerTime,
                color = colors.textWhite,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun NextPrayerSection(
    colors: ThemeColors,
    label: String,
    prayerName: String,
    prayerTime: String,
    countdown: String,
    remainingLabel: String
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        horizontalAlignment = Alignment.Start
    ) {
        SectionCaption(
            label = label,
            colors = colors
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = prayerName,
                    color = colors.accentGold,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )

                LtrText(
                    text = prayerTime,
                    color = colors.accentGold,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Column(
                horizontalAlignment = Alignment.End
            ) {
                LtrText(
                    text = countdown,
                    color = colors.accentGold,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = remainingLabel,
                    color = colors.textMuted,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun SectionCaption(
    label: String,
    colors: ThemeColors
) {
    Text(
        text = label,
        color = colors.textMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Normal
    )
}

@Composable
private fun LtrText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier
) {
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr
    ) {
        Text(
            text = text,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            modifier = modifier
        )
    }
}

// ============================================================
// ROW 3 (ALTERNATIVE A): RAMADAN FASTING WINDOW
// ============================================================

@Composable
private fun FastingWindowRow(
    colors: ThemeColors,
    fastingEndsAtLabel: String,
    fastingEndTime: String,
    detailsLabel: String,
    isRtl: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(19.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.cardDark)
            .border(
                border = BorderStroke(
                    width = 1.dp,
                    color = colors.borderSoft
                ),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(
                horizontal = 16.dp,
                vertical = 12.dp
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(
                    R.drawable.ic_nav_calendar
                ),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = colors.accentGold
            )

            Text(
                text = "$fastingEndsAtLabel: $fastingEndTime",
                color = colors.accentGold,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = detailsLabel,
                color = colors.textMuted,
                fontSize = 13.sp
            )

            Icon(
                painter = painterResource(
                    R.drawable.ic_chevron_right
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(14.dp)
                    .rotate(
                        if (isRtl) 180f else 0f
                    ),
                tint = colors.textMuted
            )
        }
    }
}

// ============================================================
// ROW 3 (ALTERNATIVE B): CALCULATION CONVENTION PILLS
// ============================================================

@Composable
private fun CalculationPillsRow(
    colors: ThemeColors,
    currentLanguage: String,
    calcMethod: CalculationMethod,
    asrRule: AsrShadowRule,
    calcSource: CalculationSource,
    onOpenSettings: () -> Unit
) {
    val translate: (String) -> String =
        remember(currentLanguage) {
            { key: String ->
                L.get(key, currentLanguage)
            }
        }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CalculationPill(
            colors = colors,
            label = methodShortLabel(
                method = calcMethod,
                translate = translate
            ),
            onClick = onOpenSettings,
            modifier = Modifier.weight(1f)
        )

        CalculationPill(
            colors = colors,
            label = asrShortLabel(
                rule = asrRule,
                translate = translate
            ),
            onClick = onOpenSettings,
            modifier = Modifier.weight(1f)
        )

        CalculationPill(
            colors = colors,
            label = sourceShortLabel(
                source = calcSource,
                translate = translate
            ),
            onClick = onOpenSettings,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun CalculationPill(
    colors: ThemeColors,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(colors.cardDark)
            .border(
                border = BorderStroke(
                    width = 1.dp,
                    color = colors.borderSoft
                ),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = colors.textWhite,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

private fun methodShortLabel(
    method: CalculationMethod,
    translate: (String) -> String
): String =
    SettingsHelper.getCalcMethodLabel(
        method,
        translate
    )

private fun asrShortLabel(
    rule: AsrShadowRule,
    translate: (String) -> String
): String =
    SettingsHelper.getAsrRuleLabel(
        rule,
        translate
    )

private fun sourceShortLabel(
    source: CalculationSource,
    translate: (String) -> String
): String =
    SettingsHelper.getCalcSourceLabel(
        source,
        translate
    )

// ============================================================
// HELPERS
// ============================================================

private fun formatTimeSafely(
    value: String,
    formatter: (String) -> String
): String {
    if (value.isBlank()) {
        return value
    }

    return runCatching {
        formatter(value)
    }.getOrDefault(value)
}

/**
 * Converts canonical internal event names into localized catalogue values.
 *
 * Already-localized names pass through the else branch unchanged.
 */
private fun translateEventName(
    raw: String,
    translate: (String) -> String
): String {
    val key = when (raw.trim().lowercase()) {
        "fajr" -> "prayer_fajr"
        "dhuhr" -> "prayer_dhuhr"
        "asr" -> "prayer_asr"
        "maghrib" -> "prayer_maghrib"
        "isha" -> "prayer_isha"
        "jummah" -> "prayer_jummah"

        "imsak" -> "timing_imsak"
        "sunrise" -> "timing_sunrise"
        "sunset" -> "timing_sunset"

        "first third",
        "first_third",
        "first-third" -> "timing_first_third"

        "midnight" -> "timing_midnight"

        "last third",
        "last_third",
        "last-third" -> "timing_last_third"

        else -> return raw
    }

    val localized = translate(key)

    return localized.takeUnless {
        it.isBlank() || it == key
    } ?: raw
}
