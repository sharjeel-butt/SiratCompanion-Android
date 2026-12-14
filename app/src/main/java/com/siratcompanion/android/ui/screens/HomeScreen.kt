package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.Canvas
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.siratcompanion.android.ui.components.PageHeader
import com.siratcompanion.android.prayer.AsrShadowRule
import com.siratcompanion.android.prayer.CalculationMethod
import com.siratcompanion.android.settings.CalculationSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.bootstrap.BundleBootstrap
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.Breakpoints
import com.siratcompanion.android.core.currentBreakpoint
import com.siratcompanion.android.core.ClockFormatHelper
import com.siratcompanion.android.core.PdfExportHelper
import com.siratcompanion.android.core.RamadanPdfModel
import com.siratcompanion.android.core.RamadanPdfRow
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.duas.CompleteDua
import com.siratcompanion.android.duas.DuaSource
import com.siratcompanion.android.duas.DuaService
import com.siratcompanion.android.hadith.HadithSearchService
import com.siratcompanion.android.hijricalendar.CustomEvent
import com.siratcompanion.android.hijricalendar.CustomEventStorage
import com.siratcompanion.android.hijricalendar.DateHelper
import com.siratcompanion.android.hijricalendar.HIJRI_MONTH_NAMES
import com.siratcompanion.android.hijricalendar.HijriCalendarHelper
import com.siratcompanion.android.hijricalendar.IslamicEventService
import com.siratcompanion.android.hijricalendar.RecurrenceType
import com.siratcompanion.android.hijricalendar.UpcomingImportantDate
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.i18n.Strings
import com.siratcompanion.android.prayer.PrayerManager
import com.siratcompanion.android.prayer.PrayerModel
import com.siratcompanion.android.prayer.PrayerTimeCalculator
import com.siratcompanion.android.prayer.PrayerValidityPolicy
import com.siratcompanion.android.progress.ProgressHelper
import com.siratcompanion.android.progress.TasbihTodayProgress
import com.siratcompanion.android.quran.QuranService
import com.siratcompanion.android.quran.RecitationTask
import com.siratcompanion.android.ramadan.EidInfo
import com.siratcompanion.android.ramadan.FastingStatus
import com.siratcompanion.android.ramadan.MissedReason
import com.siratcompanion.android.ramadan.QadaSummary
import com.siratcompanion.android.ramadan.RamadanHelper
import com.siratcompanion.android.ramadan.RamadanInfo
import com.siratcompanion.android.ramadan.RamadanStorage
import com.siratcompanion.android.settings.SettingsHelper
import com.siratcompanion.android.tasbih.Dhikr
import com.siratcompanion.android.tasbih.Tasbih
import com.siratcompanion.android.tasbih.TasbihManager
import com.siratcompanion.android.tasbih.TasbihStorage
import com.siratcompanion.android.ui.components.ReferenceChipItem
import com.siratcompanion.android.ui.components.ReferenceChips
import com.siratcompanion.android.ui.screens.prayer.PrayerDay
import com.siratcompanion.android.ui.screens.prayer.buildPrayerDay
import com.siratcompanion.android.ui.screens.prayer.rememberPrayerDay
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.TypographyHelper
import com.siratcompanion.android.ui.theme.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Home dashboard ported from HarmonyOS HomePage.ets.
 *
 * The cumulative port follows the source section hierarchy on every breakpoint:
 * Focus Today, Today Overview, Worship, and Insights. Card visibility remains
 * data-driven, while progress anchors route to the shared Progress page.
 */
@Composable
fun HomeScreen(
  onNavigate: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  val colors = LocalThemeColors.current
  val hijriOffset = AppState.hijriOffset

  remember {
      runCatching {
          PrayerManager.primeStateMap()
      }
  }

  val prayerStateVersion =
      AppState.version(StorageKeys.PRAYER_STATE_VERSION)

  val day = rememberPrayerDay(
      calcSettingsVersion =
          AppState.version(StorageKeys.CALC_SETTINGS_VERSION),
      locationVersion =
          AppState.version(StorageKeys.LOCATION_VERSION) +
                  prayerStateVersion,
      hijriOffset = hijriOffset
  )

  val isFriday =
      day?.isFriday
          ?: (LocalDate.now().dayOfWeek == DayOfWeek.FRIDAY)
  val breakpoint = currentBreakpoint()
  val isTablet = Breakpoints.isTablet(breakpoint)
  val contentMaxWidth = Breakpoints.maxContentWidth(breakpoint).dp

  Column(
      modifier
          .fillMaxSize()
          .background(colors.primaryGreen)
          .testTag("home_adaptive_root")
  ) {

      if (day != null) {
          Box(Modifier.testTag("home_header")) {
              HomePageHeader(
                  day = day,
                  onNavigate = onNavigate
              )
          }
      } else {
          Box(
              modifier = Modifier.padding(horizontal = 16.dp)
          ) {
              EmptyCard(
                  titleKey = "location",
                  messageKey = "loading_location",
                  iconRes = R.drawable.ic_pin,
                  onNavigate = onNavigate,
                  navigateTo = "settings",
                  linkKey = "title_settings"
              )
          }
      }

      Column(
          modifier = Modifier
              .weight(1f)
              .fillMaxWidth()
              .verticalScroll(rememberScrollState())
              .testTag("home_scrollable_content")
      ) {
          Column(
          modifier = Modifier
              .fillMaxWidth()
              .wrapContentWidth(Alignment.CenterHorizontally)
              .widthIn(max = contentMaxWidth)
              .padding(horizontal = if (isTablet) 24.dp else 16.dp)
              .testTag("home_card_grid")
      ) {
          JummahGreeting(isFriday)
          HomeFocusTodaySection(day, onNavigate)
          HomeTodayOverviewSection(onNavigate)
          HomeWorshipSection(onNavigate)
          HomeInsightsSection(onNavigate, isFriday)
      }
          Spacer(Modifier.height(24.dp))
      }
  }
}


/** Mirrors HomePage.ets section ordering and visible section labels. */
@Composable
private fun HomeFocusTodaySection(day: PrayerDay?, onNavigate: (String) -> Unit) {
  Column(Modifier.fillMaxWidth().testTag("home_focus_today_section")) {
      RamadanSlotCard(onNavigate)
      NextEventCard()
      PrayerPromptCard(day)
      LiveCountdownBanner(day)
      TodayFastCard()
  }
}

@Composable
private fun HomeTodayOverviewSection(onNavigate: (String) -> Unit) {
  Column(Modifier.fillMaxWidth().testTag("home_today_overview_section")) {
      HomeSectionHeading("today", R.drawable.ic_today)
      TodayProgressCard(onNavigate)
      TasbihCard(onNavigate)
      BoundTasbihsCard(onNavigate)
  }
}

@Composable
private fun HomeWorshipSection(onNavigate: (String) -> Unit) {
  Column(Modifier.fillMaxWidth().testTag("home_worship_section")) {
      HomeSectionHeading("home_worship", R.drawable.ic_quran)
      WorshipDashboardCard(onNavigate)
  }
}

@Composable
private fun HomeInsightsSection(onNavigate: (String) -> Unit, isFriday: Boolean) {
  Column(Modifier.fillMaxWidth().testTag("home_insights_section")) {
      HomeSectionHeading("home_insights", R.drawable.ic_insights)
      QadaHomeBanner(onNavigate)
      RecommendedRecitationsCard(onNavigate = onNavigate, isFriday = isFriday)
      DuasCard(onNavigate, isFriday = isFriday)
      CustomEventsCard(onNavigate)
      Next3DaysPreview(onNavigate)
  }
}

@Composable
private fun HomeSectionHeading(key: String, iconRes: Int) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  Row(
      modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 14.dp),
      verticalAlignment = Alignment.CenterVertically
  ) {
      Icon(
          painter = painterResource(iconRes),
          contentDescription = null,
          tint = colors.accentGold,
          modifier = Modifier.size(16.dp)
      )
      Spacer(Modifier.width(8.dp))
      Text(
          text = strings.t(key),
          color = colors.textMuted,
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold,
          letterSpacing = 1.2.sp
      )
  }
}

/** HarmonyOS WorshipSection: Quran hero followed by three equal 80 dp mini tiles. */
@Composable
private fun WorshipDashboardCard(onNavigate: (String) -> Unit) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  DashboardCard {
      Row(
          modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(Theme.radiusLarge.dp))
              .background(colors.tintSubtle)
              .border(1.dp, colors.borderSoft, RoundedCornerShape(Theme.radiusLarge.dp))
              .clickable { onNavigate("quran") }
              .padding(16.dp),
          verticalAlignment = Alignment.CenterVertically
      ) {
          Box(
              Modifier
                  .size(44.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .background(colors.tintSoft),
              contentAlignment = Alignment.Center
          ) {
              Icon(
                  painter = painterResource(R.drawable.ic_quran),
                  contentDescription = null,
                  tint = colors.accentGold,
                  modifier = Modifier.size(24.dp)
              )
          }
          Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
              Text(
                  text = strings.t("quran_full_title"),
                  color = colors.textWhite,
                  fontSize = 18.sp,
                  fontWeight = FontWeight.Bold
              )
              Text(
                  text = strings.t("quran_full_desc"),
                  color = colors.textMuted,
                  fontSize = 12.sp,
                  modifier = Modifier.padding(top = 4.dp)
              )
          }
          Icon(
              painter = painterResource(R.drawable.ic_chevron_right),
              contentDescription = strings.t("quran_full_title"),
              tint = colors.accentGold.copy(alpha = 0.72f),
              modifier = Modifier
                  .size(16.dp)
                  .rotate(if (strings.isRtl) 180f else 0f)
                  .testTag("home_quran_anchor")
          )
      }
      HorizontalDivider(
          color = colors.borderSoft,
          modifier = Modifier.padding(top = 14.dp, bottom = 16.dp)
      )
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          WorshipMiniTile(
              modifier = Modifier.weight(1f),
              iconRes = R.drawable.ic_hadith_book,
              label = strings.t("hadith_title"),
              onClick = { onNavigate("hadith") }
          )
          WorshipMiniTile(
              modifier = Modifier.weight(1f),
              iconRes = R.drawable.ic_dua,
              label = strings.t("rabbana_title"),
              onClick = { onNavigate("quran_collection/collection/rabbana") }
          )
          WorshipMiniTile(
              modifier = Modifier.weight(1f),
              iconRes = R.drawable.ic_nav_mosque,
              label = strings.t("mosque_finder_title"),
              onClick = { onNavigate("mosques") }
          )
      }
  }
}

@Composable
private fun WorshipMiniTile(
  modifier: Modifier,
  iconRes: Int,
  label: String,
  onClick: () -> Unit
) {
  val colors = LocalThemeColors.current
  Column(
      modifier = modifier
          .height(80.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(colors.tintSubtle)
          .clickable(onClick = onClick)
          .padding(horizontal = 6.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center
  ) {
      Icon(
          painter = painterResource(iconRes),
          contentDescription = null,
          tint = colors.accentGold,
          modifier = Modifier.size(20.dp)
      )
      Text(
          text = label,
          color = colors.textWhite,
          fontSize = 10.sp,
          textAlign = TextAlign.Center,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(top = 6.dp)
      )
  }
}

private const val MINUTES_PER_DAY = 24 * 60

private data class HeaderSettings(
  val method: CalculationMethod = CalculationMethod.KARACHI,
  val asrRule: AsrShadowRule = AsrShadowRule.STANDARD,
  val source: CalculationSource = CalculationSource.LOCAL
)

private data class HomeHeaderPrayerState(
  val current: PrayerModel,
  val next: PrayerModel,

  /**
   * Minutes from today's midnight. Values of 1440 or more represent
   * tomorrow.
   */
  val nextMinutes: Int
)

private fun resolveHomeHeaderPrayerState(
  day: PrayerDay,
  nowMinutes: Int
): HomeHeaderPrayerState? {
  val rows: List<Pair<PrayerModel, Int>> =
      day.prayers.mapNotNull { prayer ->
          val minutes: Int =
              minutesFromTime(prayer.time)
                  ?: return@mapNotNull null

          prayer to minutes
      }

  if (rows.isEmpty()) {
      return null
  }

  val nextIndex: Int =
      rows.indexOfFirst { row ->
          row.second > nowMinutes
      }

  return when {
      nextIndex < 0 -> {
          // After Isha: tomorrow's Fajr is next.
          HomeHeaderPrayerState(
              current = rows.last().first,
              next = rows.first().first,
              nextMinutes =
                  rows.first().second + MINUTES_PER_DAY
          )
      }

      nextIndex == 0 -> {
          // Before Fajr: previous Isha is current and today's Fajr is next.
          HomeHeaderPrayerState(
              current = rows.last().first,
              next = rows.first().first,
              nextMinutes = rows.first().second
          )
      }

      else -> {
          HomeHeaderPrayerState(
              current = rows[nextIndex - 1].first,
              next = rows[nextIndex].first,
              nextMinutes = rows[nextIndex].second
          )
      }
  }
}

private fun homeHeaderNextPrayerEpochMillis(
  nextMinutes: Int
): Long {
  val dayOffset: Long =
      (nextMinutes / MINUTES_PER_DAY).toLong()

  val normalizedMinutes: Int =
      nextMinutes % MINUTES_PER_DAY

  return LocalDate.now()
      .plusDays(dayOffset)
      .atStartOfDay(ZoneId.systemDefault())
      .toInstant()
      .toEpochMilli() +
          normalizedMinutes * 60_000L
}

private fun formatHomeHeaderCountdown(
  remainingMillis: Long
): String {
  val totalSeconds: Long =
      (remainingMillis / 1_000L)
          .coerceAtLeast(0L)

  val hours: Long =
      totalSeconds / 3_600L

  val minutes: Long =
      (totalSeconds % 3_600L) / 60L

  val seconds: Long =
      totalSeconds % 60L

  return String.format(
      Locale.US,
      "%02d:%02d:%02d",
      hours,
      minutes,
      seconds
  )
}

// ============================================================
// HEADER + FRIDAY GREETING
// ============================================================

@Composable
private fun HomePageHeader(
  day: PrayerDay,
  onNavigate: (String) -> Unit
) {
  val strings = LocalStrings.current
  val monthNames = hijriMonthNames(strings)
  val hijriOffset = AppState.hijriOffset

  val settingsRevision = PreferencesHelper.revision
  val calcSettingsVersion =
      AppState.version(StorageKeys.CALC_SETTINGS_VERSION)
  val calendarVersion =
      AppState.version(StorageKeys.HIJRI_CALENDAR_VERSION)

  val settings by produceState(
      initialValue = HeaderSettings(),
      settingsRevision,
      calcSettingsVersion,
      strings.languageTag
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              val loaded = SettingsHelper.loadAll()

              HeaderSettings(
                  method = loaded.method,
                  asrRule = loaded.asr,
                  source = loaded.source
              )
          }
      }.getOrElse {
          HeaderSettings()
      }
  }

  val ramadanInfo by produceState<RamadanInfo?>(
      initialValue = null,
      hijriOffset,
      calendarVersion
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              RamadanHelper.getRamadanInfo(hijriOffset)
          }
      }.getOrNull()
  }

  var nowMinutes by remember(day) {
      mutableIntStateOf(nowInMinutes())
  }

  LaunchedEffect(day) {
      while (true) {
          nowMinutes = nowInMinutes()
          delay(30_000)
      }
  }

  val prayerState = remember(day, nowMinutes) {
      resolveHomeHeaderPrayerState(
          day = day,
          nowMinutes = nowMinutes
      )
  }

  var countdown by remember {
      mutableStateOf("--:--:--")
  }

  LaunchedEffect(prayerState) {
      while (true) {
          countdown = prayerState?.let {
              formatHomeHeaderCountdown(
                  homeHeaderNextPrayerEpochMillis(
                      it.nextMinutes
                  ) - System.currentTimeMillis()
              )
          } ?: "--:--:--"

          delay(1_000)
      }
  }

  val hijriDate = buildString {
      append(
          monthNames.getOrElse(day.hijri.month - 1) {
              ""
          }
      )
      append(" ")
      append(day.hijri.day)
      append(", ")
      append(day.hijri.year)
      append(" ")
      append(strings.t("hijri_year_suffix"))
  }

  val isRamadan = ramadanInfo?.isRamadanNow == true

  val currentPrayerCanonical =
      prayerState?.current?.let { prayer ->
          canonicalPrayerName(prayer)
      }.orEmpty()

  val currentPrayerPreferredUntil =
      if (currentPrayerCanonical.isNotBlank()) {
          PrayerTimeCalculator.getPreferredPrayerWindowEnd(
              prayerName = currentPrayerCanonical,
              times = day.times
          )
      } else {
          ""
      }

  val currentPrayerValidUntil =
      if (currentPrayerCanonical.isNotBlank()) {
          PrayerTimeCalculator.getPrayerWindowEnd(
              prayerName = currentPrayerCanonical,
              times = day.times,
              validityPolicy =
                  PrayerValidityPolicy.STANDARD
          )
      } else {
          ""
      }

  val currentPrayerValidUntilTomorrow = false

  PageHeader(
      currentLanguage = strings.languageTag,
      hijriDateString = hijriDate,
      currentLocation = day.location.cityName,
      isLoadingLocation = false,

      todayCurrentPrayerName =
          prayerState?.current?.let {
              prayerLabel(it, strings)
          } ?: "â€”",

      todayCurrentPrayerTime =
          prayerState?.current?.time ?: "--:--",

      todayNextPrayerName =
          prayerState?.next?.let {
              prayerLabel(it, strings)
          } ?: "â€”",

      todayNextPrayerTime =
          prayerState?.next?.time ?: "--:--",

      nextPrayerCountdown = countdown,

      currentPrayerPreferredUntil =
          currentPrayerPreferredUntil,

      currentPrayerValidUntil =
          currentPrayerValidUntil,

      currentPrayerValidUntilTomorrow =
          currentPrayerValidUntilTomorrow,

      calcMethod = settings.method,
      asrRule = settings.asrRule,
      calcSource = settings.source,
      showCalcPills = true,

      isRamadan = isRamadan,

      fastingEndTime = if (isRamadan) {
          day.timeFor("maghrib")
      } else {
          ""
      },

      formatTime = { raw ->
          if (raw.isBlank() || raw == "--:--") {
              raw
          } else {
              ClockFormatHelper.reformat(raw)
          }
      },

      onOpenLocationSettings = {
          onNavigate("settings")
      },

      onOpenSettings = {
            onNavigate("settings/prayer-times")
        },

      onOpenRamadanDetails = {
          onNavigate("ramadan")
      }
  )
}

private fun canonicalPrayerName(prayer: PrayerModel): String =
  when (prayer.id.lowercase(Locale.US)) {
      "fajr" -> "Fajr"
      "dhuhr" -> "Dhuhr"
      "asr" -> "Asr"
      "maghrib" -> "Maghrib"
      "isha" -> "Isha"
      "jummah" -> "Jummah"
      "imsak" -> "Imsak"
      "sunrise" -> "Sunrise"
      "sunset" -> "Sunset"
      else -> prayer.name
  }

@Composable
private fun JummahGreeting(isFriday: Boolean) {
  if (!isFriday) return
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current

  Text(
      text = strings.t("jummah_mubarak"),
      modifier = Modifier
          .fillMaxWidth()
          .padding(top = 4.dp, bottom = 12.dp),
      color = colors.accentGold,
      fontSize = 15.sp,
      fontWeight = FontWeight.Bold,
      textAlign = TextAlign.Center
  )
}

// ============================================================
// 2 â€” NEXT EVENT / COUNTDOWN CARD
// ============================================================

@Composable
private fun NextEventCard() {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  val hijriOffset = AppState.hijriOffset

  // `show_islamic_events` is written by SettingsHelper without bumping a
  // version counter, so the preference revision is the invalidation signal.
  val revision = PreferencesHelper.revision
  val eventVersion = AppState.version(StorageKeys.EVENT_SETTINGS_VERSION)
  val calendarVersion = AppState.version(StorageKeys.HIJRI_CALENDAR_VERSION)

  val state by produceState<CardResult<NextEventUi>>(
      initialValue = CardResult.Pending,
      "$hijriOffset|$eventVersion|$calendarVersion|$revision|${strings.languageTag}"
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              NextEventUi(
                  // The source hides the card entirely when the user turns
                  // Islamic events off; that switch is honoured here, while a
                  // failed or empty load below keeps the card visible.
                  show = SettingsHelper.loadAll().showIslamicEvents,
                  events = DateHelper.getUpcomingImportantDates(
                      offsetDays = hijriOffset,
                      perspective = SettingsHelper.getEventPerspective(),
                      monthNames = hijriMonthNames(strings)
                  )
              )
          }
      }.fold({ CardResult.Ready(it) }, { CardResult.Unavailable })
  }

  val loaded = when (val result = state) {
      CardResult.Pending -> {
          EmptyCard(
              titleKey = "home_next_event",
              messageKey = "loading_location",
              iconRes = R.drawable.ic_nav_home
          )
          return
      }

      CardResult.Unavailable -> {
          EmptyCard(
              titleKey = "home_next_event",
              messageKey = "no_events_this_month",
              iconRes = R.drawable.ic_nav_home
          )
          return
      }

      is CardResult.Ready -> result.value
  }

  if (!loaded.show) return

  if (loaded.events.isEmpty()) {
      EmptyCard(
          titleKey = "home_next_event",
          messageKey = "no_events_this_month",
          iconRes = R.drawable.ic_nav_home
      )
      return
  }

  val upcoming = loaded.events
  val main = upcoming.first()

  DashboardCard {
      Row(
          Modifier.fillMaxWidth().padding(bottom = 12.dp),
          verticalAlignment = Alignment.CenterVertically
      ) {
          Icon(
              painter = painterResource(R.drawable.ic_nav_home),
              contentDescription = null,
              tint = colors.accentGold,
              modifier = Modifier.size(16.dp)
          )
          Spacer(Modifier.width(8.dp))
          Text(
              text = strings.t("home_next_event"),
              color = colors.textMuted,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 1.2.sp,
              modifier = Modifier.weight(1f)
          )
      }

      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
          CountdownBadge(main.daysUntil)
          Spacer(Modifier.width(16.dp))
          Column(Modifier.weight(1f)) {
              Text(
                  text = IslamicEventService.getEventName(main.key, strings.languageTag),
                  color = colors.textWhite,
                  fontSize = 18.sp,
                  fontWeight = FontWeight.Bold,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis
              )
              if (main.hijriDate.isNotBlank()) {
                  Text(
                      text = main.hijriDate,
                      color = colors.accentGold,
                      fontSize = 12.sp,
                      modifier = Modifier.padding(top = 4.dp),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                  )
              }
              val desc = IslamicEventService.getEventDesc(main.key, strings.languageTag)
              if (desc.isNotBlank()) {
                  Text(
                      text = desc,
                      color = colors.textMuted,
                      fontSize = 11.sp,
                      lineHeight = 16.sp,
                      maxLines = 3,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.padding(top = 8.dp)
                  )
              }
          }
      }

      if (upcoming.size > 1) {
          HorizontalDivider(
              color = colors.borderSoft,
              modifier = Modifier.padding(top = 14.dp, bottom = 10.dp)
          )
          upcoming.drop(1).take(2).forEach { event ->
              Row(
                  Modifier.fillMaxWidth().padding(vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically
              ) {
                  Icon(
                      painter = painterResource(R.drawable.ic_star),
                      contentDescription = null,
                      tint = colors.accentGold,
                      modifier = Modifier.size(14.dp)
                  )
                  Spacer(Modifier.width(8.dp))
                  Text(
                      text = IslamicEventService.getEventName(event.key, strings.languageTag),
                      color = colors.textWhite,
                      fontSize = 13.sp,
                      fontWeight = FontWeight.Medium,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f)
                  )
                  Text(
                      text = daysLabel(event.daysUntil, strings),
                      color = colors.accentGold,
                      fontSize = 11.sp
                  )
              }
          }
      }
  }
}

private data class NextEventUi(
  /** False when the user switched Islamic events off in Settings. */
  val show: Boolean,
  val events: List<UpcomingImportantDate>
)

/** The 84 dp accent square of `CountdownMainEvent`. */
@Composable
private fun CountdownBadge(daysUntil: Int) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current

  Column(
      Modifier
          .size(84.dp)
          .clip(RoundedCornerShape(18.dp))
          .background(colors.accentGold),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center
  ) {
      when {
          daysUntil == 0 -> {
              Icon(
                  painter = painterResource(R.drawable.ic_celebration),
                  contentDescription = null,
                  tint = colors.textOnAccent,
                  modifier = Modifier.size(30.dp)
              )
              Text(
                  text = strings.t("home_event_today"),
                  color = colors.textOnAccent,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  textAlign = TextAlign.Center,
                  modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp)
              )
          }

          daysUntil == 1 -> {
              Text(
                  text = "1",
                  color = colors.textOnAccent,
                  fontSize = 38.sp,
                  fontWeight = FontWeight.Bold
              )
              Text(
                  text = strings.t("home_event_tomorrow"),
                  color = colors.textOnAccent.copy(alpha = 0.9f),
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Medium
              )
          }

          else -> {
              Text(
                  text = "$daysUntil",
                  color = colors.textOnAccent,
                  fontSize = 38.sp,
                  fontWeight = FontWeight.Bold
              )
              Text(
                  text = strings.t("home_days"),
                  color = colors.textOnAccent.copy(alpha = 0.9f),
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Medium
              )
          }
      }
  }
}

// ============================================================
// 3 â€” LIVE COUNTDOWN BANNER
// ============================================================

/** The source's countdown window before Imsak/Maghrib. */
private const val COUNTDOWN_WINDOW_MS = 15L * 60L * 1000L

/** The source's hold window at 00:00 right after Imsak/Maghrib. */
private const val COUNTDOWN_HOLD_MS = 5L * 60L * 1000L

private enum class LiveTarget { IMSAK, MAGHRIB, NEXT_PRAYER }

/**
 * Countdown to the end/start of the fast, or to the next prayer.
 *
 * This is the only per-second clock on the dashboard. The ticking state lives
 * here rather than in [HomeScreen], so a tick recomposes just this card and the
 * other sixteen sections are untouched.
 */
@Composable
private fun LiveCountdownBanner(day: PrayerDay?) {
  if (day == null) return

  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  val hijriOffset = AppState.hijriOffset
  val calendarVersion = AppState.version(StorageKeys.HIJRI_CALENDAR_VERSION)

  val ramadanInfo by produceState<RamadanInfo?>(
      initialValue = null,
      hijriOffset,
      calendarVersion
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              RamadanHelper.getRamadanInfo(hijriOffset)
          }
      }.getOrNull()
  }

  val context = LocalContext.current
  val iftarDua by produceState<CompleteDua?>(
      initialValue = null,
      strings.languageTag,
      PreferencesHelper.revision
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              BundleBootstrap.awaitReady()
              val stored = SettingsHelper.getDuaTranslationLang()
              val translationLanguage = if (stored.isBlank() || stored == "default") {
                  strings.languageTag
              } else {
                  stored
              }
              DuaService.loadDuas(
                  context = context,
                  transLang = translationLanguage,
                  uiLang = strings.languageTag
              ).firstOrNull { it.id == "dua_breaking_the_fast" }
          }
      }.getOrNull()
  }

  var nowMs by remember(day) { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(day) {
      while (true) {
          nowMs = System.currentTimeMillis()
          delay(1_000)
      }
  }

  val isFastingNow = ramadanInfo?.isRamadanNow == true
  val imsakEpoch = minutesFromTime(day.extras.firstOrNull { it.id == "imsak" }?.time)
      ?.let { todayEpochMsAt(it) }
  val maghribEpoch = minutesFromTime(day.timeFor("maghrib"))?.let { todayEpochMsAt(it) }

  var target: LiveTarget? = null
  var held = false

  if (isFastingNow) {
      // Held: the fast just started / just ended.
      if (maghribEpoch != null && nowMs >= maghribEpoch && nowMs < maghribEpoch + COUNTDOWN_HOLD_MS) {
          target = LiveTarget.MAGHRIB
          held = true
      } else if (imsakEpoch != null && nowMs >= imsakEpoch && nowMs < imsakEpoch + COUNTDOWN_HOLD_MS) {
          target = LiveTarget.IMSAK
          held = true
      }

      // Approaching: the last 15 minutes before either boundary.
      if (target == null && maghribEpoch != null) {
          if (maghribEpoch - nowMs in 1L..COUNTDOWN_WINDOW_MS) {
              target = LiveTarget.MAGHRIB
          }
      }
      if (target == null && imsakEpoch != null) {
          if (imsakEpoch - nowMs in 1L..COUNTDOWN_WINDOW_MS) {
              target = LiveTarget.IMSAK
          }
      }
  }

  val resolved = target ?: return

  val targetEpoch: Long = when (resolved) {
      LiveTarget.IMSAK -> imsakEpoch ?: return
      LiveTarget.MAGHRIB -> maghribEpoch ?: return
      LiveTarget.NEXT_PRAYER -> return
  }

  val remaining = targetEpoch - nowMs
  val isHeld = held && remaining <= 0
  val highlight = isFastingNow && resolved != LiveTarget.NEXT_PRAYER

  val caption = when (resolved) {
      LiveTarget.MAGHRIB -> if (isHeld) {
          strings.t("countdown_fast_ends_now")
      } else {
          strings.t("countdown_fast_ends")
      }

      LiveTarget.IMSAK -> if (isHeld) {
          strings.t("countdown_fast_starts_now")
      } else {
          strings.t("countdown_fast_starts")
      }

      LiveTarget.NEXT_PRAYER -> return
  }

  val description = when (resolved) {
      LiveTarget.MAGHRIB -> if (isHeld) {
          null
      } else {
          strings.t("countdown_fast_ends_desc")
      }

      LiveTarget.IMSAK -> if (isHeld) {
          null
      } else {
          strings.t("countdown_fast_starts_desc")
      }

      LiveTarget.NEXT_PRAYER -> null
  }

  DashboardCard(accentBorder = highlight) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Icon(
              painter = painterResource(
                  when (resolved) {
                      LiveTarget.MAGHRIB -> R.drawable.ic_sunset
                      LiveTarget.IMSAK -> R.drawable.ic_sunrise
                      LiveTarget.NEXT_PRAYER -> R.drawable.ic_clock
                  }
              ),
              contentDescription = null,
              tint = colors.accentGold,
              modifier = Modifier.size(28.dp)
          )
          Spacer(Modifier.width(14.dp))
          Column(Modifier.weight(1f)) {
              Text(
                  text = caption,
                  color = if (isHeld) colors.accentGold else colors.textMuted,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Medium,
                  letterSpacing = 0.5.sp
              )
              if (description != null) {
                  Text(
                      text = description,
                      color = colors.textMuted,
                      fontSize = 11.sp,
                      fontStyle = FontStyle.Italic,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.padding(top = 2.dp)
                  )
              }
          }
          Spacer(Modifier.width(10.dp))
          Text(
              text = if (isHeld) "00:00" else formatCountdown(remaining),
              color = colors.accentGold,
              fontSize = 38.sp,
              fontWeight = FontWeight.Bold
          )
      }
      if (isHeld && resolved == LiveTarget.MAGHRIB && iftarDua != null) {
          HorizontalDivider(
              color = colors.borderSoft,
              modifier = Modifier.padding(top = 14.dp, bottom = 14.dp)
          )
          HomeCountdownDuaCard(iftarDua!!)
      }
  }
}

@Composable
private fun HomeCountdownDuaCard(dua: CompleteDua) {
  val colors = LocalThemeColors.current
  Column(
      modifier = Modifier.fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally
  ) {
      Text(
          text = dua.translatedName,
          color = colors.accentGold,
          fontSize = 15.sp,
          fontWeight = FontWeight.Bold,
          textAlign = TextAlign.Center
      )
      if (dua.arabic.isNotBlank()) {
          Text(
              text = dua.arabic,
              color = colors.textWhite,
              fontSize = 24.sp,
              lineHeight = 38.sp,
              fontFamily = TypographyHelper.getPreferredArabicFont(),
              textAlign = TextAlign.Center,
              modifier = Modifier.fillMaxWidth().padding(top = 14.dp)
          )
      }
      dua.transliteration?.takeIf { it.isNotBlank() }?.let { transliteration ->
          Text(
              text = transliteration,
              color = colors.accentGold,
              fontSize = 13.sp,
              lineHeight = 19.sp,
              fontStyle = FontStyle.Italic,
              textAlign = TextAlign.Center,
              modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
          )
      }
      if (dua.translatedText.isNotBlank()) {
          Text(
              text = dua.translatedText,
              color = colors.textMuted,
              fontSize = 12.sp,
              lineHeight = 18.sp,
              textAlign = TextAlign.Center,
              modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
          )
      }
      val countdownSources = if (dua.sources.isNotEmpty()) {
          dua.sources.mapIndexed { index, source ->
              ReferenceChipItem(
                  "${source.type}:$index:${source.id.orEmpty()}",
                  duaSourceLabel(source, "en")
              )
          }
      } else {
          listOfNotNull(
              (dua.reference_display?.takeIf(String::isNotBlank)
                  ?: dua.translatedReference.takeIf(String::isNotBlank)
                  ?: dua.reference.takeIf(String::isNotBlank))?.let {
                  ReferenceChipItem("fallback:$it", it)
              }
          )
      }
      ReferenceChips(countdownSources, Modifier.padding(top = 12.dp))
  }
}

// ============================================================
// 4 â€” PRAYER PROMPT CARD
// ============================================================

@Composable
private fun PrayerPromptCard(day: PrayerDay?) {
  if (day == null) return

  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  val dateKey = remember(day) { PrayerManager.getDateKeyForDate(day.date) }

  // Per-minute clock, scoped to this card.
  var nowMinutes by remember(day) { mutableIntStateOf(nowInMinutes()) }
  LaunchedEffect(day) {
      while (true) {
          nowMinutes = nowInMinutes()
          delay(30_000)
      }
  }

  var dismissed by remember { mutableStateOf(readDismissedPrayers()) }
  var sheetPrayer by remember { mutableStateOf<PrayerModel?>(null) }

  val pending = day.prayers.filter { prayer ->
      val minutes = minutesFromTime(prayer.time)
      val dismissKey = "$dateKey-${prayer.id}"
      minutes != null && nowMinutes >= minutes && !prayer.checked && !dismissed.contains(dismissKey)
  }

  if (pending.isEmpty()) return
  DashboardCard(accentBorder = true) {

          Row(
              Modifier.fillMaxWidth().padding(bottom = 10.dp),
              verticalAlignment = Alignment.CenterVertically
          ) {
              Icon(
                  painter = painterResource(R.drawable.ic_bell),
                  contentDescription = null,
                  tint = colors.accentGold,
                  modifier = Modifier.size(16.dp)
              )
              Spacer(Modifier.width(8.dp))
              Text(
                  text = strings.t("prayer_prompt_title"),
                  color = colors.textMuted,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  letterSpacing = 1.2.sp,
                  modifier = Modifier.weight(1f)
              )
          }

          pending.forEach { prayer ->
              Row(
                  Modifier
                      .fillMaxWidth()
                      .clip(RoundedCornerShape(12.dp))
                      .background(colors.tintSubtle)
                      .clickable { sheetPrayer = prayer }
                      .padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically
              ) {
                  Column(Modifier.weight(1f)) {
                      Text(
                          text = prayerLabel(prayer, strings),
                          color = colors.textWhite,
                          fontSize = 15.sp,
                          fontWeight = FontWeight.Medium
                      )
                      Text(
                          text = ClockFormatHelper.reformat(prayer.time),
                          color = colors.accentGold,
                          fontSize = 11.sp,
                          modifier = Modifier.padding(top = 2.dp)
                      )
                  }
                  // Mark prayed in one tap (the source's check circle).
                  Box(
                      Modifier
                          .size(32.dp)
                          .clip(CircleShape)
                          .background(colors.accentGold)
                          .clickable { markPrayer(day, prayer.id, prayed = true) },
                      contentAlignment = Alignment.Center
                  ) {
                      Icon(
                          painter = painterResource(R.drawable.ic_check),
                          contentDescription = strings.t("status_prayed"),
                          tint = colors.textOnAccent,
                          modifier = Modifier.size(16.dp)
                      )
                  }
                  Spacer(Modifier.width(8.dp))
                  // Dismiss for the rest of the day (the source's close circle).
                  Box(
                      Modifier
                          .size(32.dp)
                          .clip(CircleShape)
                          .background(colors.tintSoft)
                          .clickable {
                              dismissed = dismissed + "$dateKey-${prayer.id}"
                              writeDismissedPrayers(dismissed)
                          },
                      contentAlignment = Alignment.Center
                  ) {
                      Icon(
                          painter = painterResource(R.drawable.ic_close),
                          contentDescription = strings.t("fasting_clear"),
                          tint = colors.textMuted,
                          modifier = Modifier.size(16.dp)
                      )
                  }
              }
              Spacer(Modifier.height(8.dp))
          }
          Spacer(Modifier.height(4.dp))
      }

  sheetPrayer?.let { prayer ->
      PrayerMarkSheet(
          prayer = prayer,
          onMarkPrayed = {
              markPrayer(day, prayer.id, prayed = true)
              sheetPrayer = null
          },
          onMarkMissed = {
              markPrayer(day, prayer.id, prayed = false)
              dismissed = dismissed + "$dateKey-${prayer.id}"
              writeDismissedPrayers(dismissed)
              sheetPrayer = null
          },
          onDismiss = { sheetPrayer = null }
      )
  }
}

/**
 * Current + next prayer pills, ported from the source's header pair.
 *
 * Before Fajr the active prayer is the previous day's Isha â€” the same rule
 * `HomeController` uses â€” and after Isha the next one is tomorrow's Fajr.
 */
@Composable
private fun CurrentNextPills(
  day: PrayerDay,
  nowMinutes: Int,
  onTap: (PrayerModel) -> Unit
) {
  val strings = LocalStrings.current

  val rows = day.prayers.mapNotNull { prayer ->
      minutesFromTime(prayer.time)?.let { prayer to it }
  }
  if (rows.isEmpty()) return

  val nextIndex = rows.indexOfFirst { it.second > nowMinutes }
  val nextPrayer: PrayerModel
  val nextAt: Int
  val currentPrayer: PrayerModel?
  val currentAt: Int?

  when {
      nextIndex < 0 -> {
          // After Isha â€” the timeline continues into tomorrow's Fajr.
          nextPrayer = rows.first().first
          nextAt = rows.first().second + 24 * 60
          currentPrayer = rows.last().first
          currentAt = rows.last().second
      }

      nextIndex == 0 -> {
          // Before Fajr â€” the active prayer is the previous day's Isha.
          nextPrayer = rows.first().first
          nextAt = rows.first().second
          currentPrayer = rows.last().first
          currentAt = rows.last().second - 24 * 60
      }

      else -> {
          nextPrayer = rows[nextIndex].first
          nextAt = rows[nextIndex].second
          currentPrayer = rows[nextIndex - 1].first
          currentAt = rows[nextIndex - 1].second
      }
  }

  Row(
      Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp)
  ) {
      PrayerPill(
          modifier = Modifier.weight(1f),
          caption = strings.t("current_prayer"),
          value = currentPrayer?.let { prayerLabel(it, strings) } ?: "â€”",
          trailing = currentAt?.let { ClockFormatHelper.formatMinutes(normalizeMinutes(it)) },
          accent = false,
          onClick = currentPrayer?.let { prayer -> { onTap(prayer) } }
      )
      PrayerPill(
          modifier = Modifier.weight(1f),
          caption = strings.t("next_prayer"),
          value = prayerLabel(nextPrayer, strings),
          trailing = ClockFormatHelper.formatMinutes(normalizeMinutes(nextAt)),
          accent = true,
          onClick = { onTap(nextPrayer) }
      )
  }
}

@Composable
private fun PrayerPill(
  modifier: Modifier = Modifier,
  caption: String,
  value: String,
  trailing: String?,
  accent: Boolean,
  onClick: (() -> Unit)?
) {
  val colors = LocalThemeColors.current

  Column(
      modifier
          .clip(RoundedCornerShape(16.dp))
          .background(if (accent) colors.tintMedium else colors.tintSubtle)
          .border(
              width = 1.dp,
              color = if (accent) colors.borderStrong else colors.borderSoft,
              shape = RoundedCornerShape(16.dp)
          )
          .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
          .padding(horizontal = 12.dp, vertical = 10.dp)
  ) {
      Text(
          text = caption.uppercase(Locale.getDefault()),
          color = colors.textMuted,
          fontSize = 9.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1
      )
      Text(
          text = value,
          color = if (accent) colors.accentGold else colors.textWhite,
          fontSize = 15.sp,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
      )
      if (trailing != null) {
          Text(trailing, color = colors.textLight, fontSize = 11.sp)
      }
  }
}

/** Mark or clear one prayer for today, persisting through [PrayerManager]. */
private fun markPrayer(day: PrayerDay, prayerId: String, prayed: Boolean) {
  runCatching {
      val dateKey = PrayerManager.getDateKeyForDate(day.date)
      val updated = day.prayers.map { prayer ->
          if (prayer.id == prayerId) prayer.copy(checked = prayed) else prayer
      }
      PrayerManager.saveStateForDate(dateKey, updated)
  }.onFailure {
      AppLogger.warn("HomeScreen", "markPrayer($prayerId) failed: ${it.message}")
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrayerMarkSheet(
  prayer: PrayerModel,
  onMarkPrayed: () -> Unit,
  onMarkMissed: () -> Unit,
  onDismiss: () -> Unit
) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current

  ModalBottomSheet(
      onDismissRequest = onDismiss,
      containerColor = colors.cardDark,
      contentColor = colors.textWhite
  ) {
      Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
          Text(
              text = strings.t("prayer_prompt_title"),
              color = colors.textWhite,
              fontSize = 18.sp,
              fontWeight = FontWeight.Bold
          )
          Text(
              text = "${prayerLabel(prayer, strings)} · ${ClockFormatHelper.reformat(prayer.time)}",
              color = colors.accentGold,
              fontSize = 12.sp,
              modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
          )

          SheetAction(
              icon = R.drawable.ic_check,
              label = strings.t("status_prayed"),
              tint = colors.accentGold,
              onClick = onMarkPrayed
          )
          SheetAction(
              icon = R.drawable.ic_close,
              label = strings.t("fasting_status_missed"),
              tint = colors.statusExpress,
              onClick = onMarkMissed
          )
          SheetAction(
              icon = R.drawable.ic_close,
              label = strings.t("cancel"),
              tint = colors.textMuted,
              onClick = onDismiss
          )
          Spacer(Modifier.height(24.dp))
      }
  }
}

@Composable
private fun SheetAction(icon: Int, label: String, tint: Color, onClick: () -> Unit) {
  val colors = LocalThemeColors.current

  Row(
      Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .clickable(onClick = onClick)
          .padding(horizontal = 8.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically
  ) {
      Box(
          Modifier
              .size(40.dp)
              .clip(CircleShape)
              .background(colors.tintSoft)
              .border(1.dp, colors.borderSoft, CircleShape),
          contentAlignment = Alignment.Center
      ) {
          Icon(
              painter = painterResource(icon),
              contentDescription = null,
              tint = tint,
              modifier = Modifier.size(18.dp)
          )
      }
      Spacer(Modifier.width(14.dp))
      Text(
          text = label,
          color = colors.textWhite,
          fontSize = 16.sp,
          fontWeight = FontWeight.Medium
      )
  }
}

private fun readDismissedPrayers(): Set<String> {
  val raw = PreferencesHelper.getString(StorageKeys.DISMISSED_PRAYERS, "[]")
  return runCatching {
      val array = JSONArray(raw)
      buildSet {
          for (i in 0 until array.length()) {
              val value = array.optString(i, "")
              if (value.isNotEmpty()) add(value)
          }
      }
  }.getOrDefault(emptySet())
}

private fun writeDismissedPrayers(ids: Set<String>) {
  runCatching {
      val array = JSONArray()
      ids.forEach { array.put(it) }
      PreferencesHelper.setString(StorageKeys.DISMISSED_PRAYERS, array.toString())
  }
}

// ============================================================
// 5, 6, 7 â€” QURAN / HADITH / MOSQUE ENTRY CARDS
// ============================================================

@Composable
private fun QuranAnchorCard(onNavigate: (String) -> Unit) {
  val strings = LocalStrings.current
  AnchorCard(
      icon = R.drawable.ic_quran,
      title = strings.t("quran_full_title"),
      description = strings.t("quran_full_desc"),
      onClick = { onNavigate("quran") }
  )
}

@Composable
private fun HadithAnchorCard(onNavigate: (String) -> Unit) {
  val strings = LocalStrings.current
  val context = LocalContext.current

  // The featured list is what the Hadith home page leads with; the card shows
  // its first topic as a chip so the entry point says something about today's
  // content. A missing asset, or a language whose i18n has not loaded, simply
  // drops the chip â€” the anchor card still works.
  val featuredTopic by produceState<String?>(
      initialValue = null,
      strings.languageTag
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              val ref = HadithSearchService.getFeatured(context).firstOrNull()
                  ?: return@withContext null
              val key = ref.section?.takeIf { it.isNotBlank() }
                  ?: ref.life_contexts.firstOrNull()?.takeIf { it.isNotBlank() }
              key?.let { HadithSearchService.translate(it, strings.languageTag) }
          }
      }.getOrNull()
  }

  AnchorCard(
      icon = R.drawable.ic_hadith_book,
      title = strings.t("hadith_title"),
      description = strings.t("hadith_title_desc"),
      chip = featuredTopic,
      onClick = { onNavigate("hadith") }
  )
}

@Composable
private fun MosqueFinderAnchorCard(onNavigate: (String) -> Unit) {
  val strings = LocalStrings.current
  AnchorCard(
      icon = R.drawable.ic_nav_mosque,
      title = strings.t("mosque_finder_title"),
      description = strings.t("mosque_finder_desc"),
      onClick = { onNavigate("mosques") }
  )
}

@Composable
private fun AnchorCard(
  icon: Int,
  title: String,
  description: String,
  chip: String? = null,
  onClick: () -> Unit
) {
  val colors = LocalThemeColors.current

  Row(
      Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(Theme.radiusLarge.dp))
          .background(colors.cardDark)
          .border(1.dp, colors.borderSoft, RoundedCornerShape(Theme.radiusLarge.dp))
          .clickable(onClick = onClick)
          .padding(16.dp),
      verticalAlignment = Alignment.CenterVertically
  ) {
      Box(
          Modifier
              .size(44.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(colors.tintSoft),
          contentAlignment = Alignment.Center
      ) {
          Icon(
              painter = painterResource(icon),
              contentDescription = null,
              tint = colors.accentGold,
              modifier = Modifier.size(24.dp)
          )
      }
      Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
          Text(
              text = title,
              color = colors.textWhite,
              fontSize = 16.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
          )
          Text(
              text = description,
              color = colors.textMuted,
              fontSize = 11.sp,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(top = 4.dp)
          )
          if (!chip.isNullOrBlank()) {
              Text(
                  text = chip,
                  color = colors.accentGold,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Medium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier
                      .padding(top = 6.dp)
                      .clip(RoundedCornerShape(6.dp))
                      .background(colors.tintSubtle)
                      .padding(horizontal = 6.dp, vertical = 2.dp)
              )
          }
      }
      ChevronIcon(16)
  }
  Spacer(Modifier.height(14.dp))
}

// ============================================================
// 8 â€” RECOMMENDED RECITATIONS
// ============================================================

@Composable
private fun RecommendedRecitationsCard(onNavigate: (String) -> Unit, isFriday: Boolean) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  val context = LocalContext.current
  val hijriOffset = AppState.hijriOffset
  val customEventsVersion = AppState.version(StorageKeys.CUSTOM_EVENTS_VERSION)

  val state by produceState<CardResult<List<RecitationTask>>>(
      initialValue = CardResult.Pending,
      "$hijriOffset|$customEventsVersion|$isFriday|${strings.languageTag}"
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              // The recitation catalogue is read from assets but resolves
              // surah names against quran.db, so wait for extraction.
              BundleBootstrap.awaitReady()
              val customEvents = loadUpcomingCustomEvents(hijriOffset)
                  .map { com.siratcompanion.android.quran.UpcomingCustomEvent(it.event.title) }
              QuranService.getRecommendedRecitations(
                  context = context,
                  lang = strings.languageTag,
                  isFriday = isFriday,
                  customEvents = customEvents
              )
          }
      }.fold({ CardResult.Ready(it) }, { CardResult.Unavailable })
  }

  val recitations = when (val result = state) {
      CardResult.Pending -> {
          EmptyCard(
              titleKey = "surah_recommendations",
              messageKey = "loading_location",
              iconRes = R.drawable.ic_book,
              onNavigate = onNavigate,
              navigateTo = "recitations"
          )
          return
      }

      CardResult.Unavailable -> {
          EmptyCard(
              titleKey = "surah_recommendations",
              messageKey = "quran_full_desc",
              iconRes = R.drawable.ic_book,
              onNavigate = onNavigate,
              navigateTo = "recitations"
          )
          return
      }

      is CardResult.Ready -> result.value
  }

  if (recitations.isEmpty()) {
      EmptyCard(
          titleKey = "surah_recommendations",
          messageKey = "quran_full_desc",
          iconRes = R.drawable.ic_book,
          onNavigate = onNavigate,
          navigateTo = "recitations"
      )
      return
  }

  DashboardCard {
      Row(
          Modifier.fillMaxWidth().padding(bottom = 12.dp),
          verticalAlignment = Alignment.CenterVertically
      ) {
          Icon(
              painter = painterResource(R.drawable.ic_book),
              contentDescription = null,
              tint = colors.accentGold,
              modifier = Modifier.size(16.dp)
          )
          Spacer(Modifier.width(8.dp))
          Text(
              text = strings.t("surah_recommendations"),
              color = colors.textMuted,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 1.2.sp,
              modifier = Modifier.weight(1f)
          )
          HeaderLink(strings.t("view_all")) { onNavigate("recitations") }
      }

      recitations.take(3).forEach { task ->
          Column(
              Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .background(colors.tintSubtle)
                  .clickable {
                      val startAyah = task.startVerse ?: task.verseSelections.firstOrNull()?.startVerse ?: 1
                      onNavigate("surah/${task.surahNumber}?ayah=$startAyah")
                  }
                  .padding(12.dp)
          ) {
              Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                  Column(Modifier.weight(1f)) {
                      Text(
                          text = task.name,
                          color = colors.textWhite,
                          fontSize = 15.sp,
                          fontWeight = FontWeight.Bold,
                          maxLines = 2,
                          overflow = TextOverflow.Ellipsis
                      )
                      if (task.notes.isNotBlank()) {
                          Text(
                              text = task.notes,
                              color = colors.textMuted,
                              fontSize = 11.sp,
                              maxLines = 2,
                              overflow = TextOverflow.Ellipsis,
                              modifier = Modifier.padding(top = 4.dp)
                          )
                      }
                  }
                  Column(
                      modifier = Modifier.padding(start = 12.dp),
                      horizontalAlignment = Alignment.End
                  ) {
                      if (task.surahNameArabic.isNotBlank()) {
                          Text(text = task.surahNameArabic, color = colors.accentGold, fontSize = 20.sp, fontFamily = TypographyHelper.getPreferredArabicFont())
                      }
                      Icon(
                          painter = painterResource(R.drawable.ic_chevron_right),
                          contentDescription = task.name,
                          tint = colors.accentGold.copy(alpha = 0.60f),
                          modifier = Modifier.padding(top = 4.dp).size(14.dp)
                              .rotate(if (strings.isRtl) 180f else 0f)
                              .testTag("home_recitation_anchor_${task.id}")
                      )
                  }
              }
              Row(
                  Modifier.fillMaxWidth().padding(top = 6.dp),
                  verticalAlignment = Alignment.CenterVertically
              ) {
                  val repeat = if (task.repeatCount > 1) "${task.repeatCount}x " else ""
                  val occasion = strings.lookup("occasion_${task.occasion}") ?: task.occasion
                  Text(
                      text = "$repeat$occasion",
                      color = colors.accentGold,
                      fontSize = 11.sp,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f, fill = false)
                  )
                  val grade = authenticityLabel(task.authenticity, strings)
                  if (grade != null) {
                      Spacer(Modifier.width(8.dp))
                      Text(
                          text = grade,
                          color = colors.textOnAccent,
                          fontSize = 9.sp,
                          fontWeight = FontWeight.Bold,
                          modifier = Modifier
                              .clip(RoundedCornerShape(4.dp))
                              .background(colors.statusExpress)
                              .padding(horizontal = 4.dp, vertical = 1.dp)
                      )
                  }
              }
          }
          Spacer(Modifier.height(10.dp))
      }
  }
}

// ============================================================
// 9 â€” EID CARD / RAMADAN CARD
// ============================================================

@Composable
private fun RamadanSlotCard(onNavigate: (String) -> Unit) {
  val strings = LocalStrings.current
  val hijriOffset = AppState.hijriOffset
  val revision = PreferencesHelper.revision
  val calendarVersion = AppState.version(StorageKeys.HIJRI_CALENDAR_VERSION)

  val state by produceState<RamadanSlot?>(
      initialValue = null,
      "$hijriOffset|$calendarVersion|$revision|${strings.languageTag}"
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              val eid = RamadanHelper.getEidInfo(hijriOffset)
              if (eid != null) return@withContext RamadanSlot.Eid(eid)

              val info = RamadanHelper.getRamadanInfo(hijriOffset)
                  ?: return@withContext null
              // The source hides the countdown outside Ramadan unless
              // `auto_show_ramadan_view` is on, in which case it appears from
              // 60 days before Ramadan 1.
              val autoShow = SettingsHelper.loadAll().autoShowRamadanView
              val visible = if (autoShow) {
                  info.isRamadanNow || (info.daysUntilStart in 0..60)
              } else {
                  true
              }
              if (visible) RamadanSlot.Ramadan(info) else null
          }
      }.getOrNull()
  }

  when (val slot = state) {
      is RamadanSlot.Eid -> EidCard(slot.info, onNavigate)
      is RamadanSlot.Ramadan -> RamadanCard(slot.info, onNavigate)
      null -> Unit
  }
}

private sealed class RamadanSlot {
  data class Eid(val info: EidInfo) : RamadanSlot()
  data class Ramadan(val info: RamadanInfo) : RamadanSlot()
}

@Composable
private fun EidCard(info: EidInfo, onNavigate: (String) -> Unit) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current

  DashboardCard(accentBorder = true) {
      Row(
          Modifier.fillMaxWidth().padding(bottom = 14.dp),
          verticalAlignment = Alignment.CenterVertically
      ) {
          Icon(
              painter = painterResource(R.drawable.ic_ramadan_moon),
              contentDescription = null,
              tint = colors.accentGold,
              modifier = Modifier.size(16.dp)
          )
          Spacer(Modifier.width(8.dp))
          Text(
              text = strings.t("eid_card_title"),
              color = colors.textMuted,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 1.5.sp
          )
          Text(
              text = "  ${info.hijriYear} ${strings.t("hijri_year_suffix")}",
              color = colors.accentGold,
              fontSize = 11.sp,
              fontWeight = FontWeight.Medium,
              modifier = Modifier.weight(1f)
          )
          HeaderLink(strings.t("eid_card_link")) { onNavigate("ramadan") }
      }

      Text(
          text = strings.t("eid_greeting"),
          color = colors.textWhite,
          fontSize = 28.sp,
          fontWeight = FontWeight.Bold
      )
      Text(
          text = strings.t("eid_greeting_subtitle"),
          color = colors.accentGold,
          fontSize = 13.sp,
          lineHeight = 18.sp,
          modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
      )

      HorizontalDivider(color = colors.borderSoft, modifier = Modifier.padding(bottom = 14.dp))

      Text(
          text = strings.t("eid_zakat_fitr"),
          color = colors.textMuted,
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold,
          letterSpacing = 1.2.sp,
          modifier = Modifier.padding(bottom = 8.dp)
      )
      Text(
          text = strings.t("eid_zakat_fitr_desc"),
          color = colors.textWhite,
          fontSize = 12.sp,
          lineHeight = 18.sp,
          modifier = Modifier.padding(bottom = 16.dp)
      )

      HorizontalDivider(color = colors.borderSoft, modifier = Modifier.padding(bottom = 16.dp))

      Text(
          text = strings.t("eid_takbeer_arabic"),
          color = colors.accentGold,
          fontSize = 20.sp,
          lineHeight = 34.sp,
          fontFamily = TypographyHelper.getPreferredArabicFont(),
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
      )
      if (strings.languageTag != "ar") {
          Text(
              text = strings.t("eid_takbeer_translation"),
              color = colors.textMuted,
              fontSize = 11.sp,
              lineHeight = 16.sp,
              textAlign = TextAlign.Center,
              modifier = Modifier.fillMaxWidth()
          )
      }
  }
}

@Composable
private fun RamadanCard(info: RamadanInfo, onNavigate: (String) -> Unit) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
      val context = LocalContext.current
      val scope = rememberCoroutineScope()
      var pendingPdf by remember { mutableStateOf<RamadanPdfModel?>(null) }
      var isExporting by remember { mutableStateOf(false) }
      val pdfLauncher = rememberLauncherForActivityResult(
          contract = ActivityResultContracts.CreateDocument("application/pdf")
      ) { uri ->
          val model = pendingPdf
          if (uri != null && model != null) {
              runCatching {
                  PdfExportHelper.writeRamadanTimetable(context.contentResolver, uri, model)
              }.onFailure {
                  AppLogger.warn("HomeScreen", "Ramadan PDF write failed: ${it.message}")
              }
          }
          pendingPdf = null
          isExporting = false
      }
      DashboardCard {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_ramadan_moon),
                contentDescription = null,
                tint = colors.accentGold,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = strings.t("ramadan_card_title"),
                color = colors.textMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            Text(
                text = "  ${info.hijriYear} ${strings.t("hijri_year_suffix")}",
                color = colors.accentGold,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            HeaderLink(strings.t("duas_link")) { onNavigate("ramadan/duas") }
            Spacer(Modifier.width(8.dp))
            HeaderLink(strings.t("track_ramadan")) { onNavigate("ramadan") }
        }
        if (info.isRamadanNow && info.currentDayNumber >= 21 && info.currentDayNumber % 2 != 0) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.tintSoft)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_star),
                    contentDescription = null,
                    tint = colors.accentGold,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = strings.t("ramadan_laylat_today"),
                    color = colors.accentGold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2
                )
            }
            Spacer(Modifier.height(12.dp))
        }
        if (info.isRamadanNow) RamadanInProgress(info) else RamadanCountdown(info)
        Spacer(Modifier.height(22.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.tintSubtle)
                .border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp))
                .clickable(enabled = !isExporting) {
                      isExporting = true
                      scope.launch {
                          val model = withContext(Dispatchers.IO) {
                              buildHomeRamadanPdfModel(info, AppState.hijriOffset, strings)
                          }
                          if (model == null) {
                              isExporting = false
                          } else {
                              pendingPdf = model
                              pdfLauncher.launch("Ramadan_Timetable_${info.hijriYear}.pdf")
                          }
                      }
                  },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_nav_calendar),
                contentDescription = null,
                tint = colors.accentGold,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = if (isExporting) {
                      "…"
                  } else {
                      strings.lookup("ramadan_timetable") ?: "Ramadan Timetable"
                  },
                color = colors.accentGold,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

  private suspend fun buildHomeRamadanPdfModel(
      ramadan: RamadanInfo,
      hijriOffset: Int,
      strings: Strings
  ): RamadanPdfModel? {
      val totalDays = ChronoUnit.DAYS.between(
          ramadan.fastingStart,
          ramadan.fastingEnd
      ).toInt() + 1
      if (totalDays <= 0) return null
      val dateFormat = DateTimeFormatter.ofPattern(
          "d MMM uuuu",
          Locale.forLanguageTag(strings.languageTag)
      )
      val rows = (0 until totalDays).mapNotNull { index ->
          runCatching {
              val date = ramadan.fastingStart.plusDays(index.toLong())
              val dayOffset = ChronoUnit.DAYS.between(
                  LocalDate.now(),
                  date
              ).toInt()
              val prayerDay = buildPrayerDay(
                  dayOffset = dayOffset,
                  hijriOffset = hijriOffset
              )
              RamadanPdfRow(
                  day = index + 1,
                  gregorianDate = date.format(dateFormat),
                  imsak = ClockFormatHelper.reformat(
                      prayerDay.extras.firstOrNull { it.id == "imsak" }?.time ?: "--:--"
                  ),
                  fajr = ClockFormatHelper.reformat(
                      prayerDay.prayers.firstOrNull { it.id == "fajr" }?.time ?: "--:--"
                  ),
                  maghrib = ClockFormatHelper.reformat(
                      prayerDay.prayers.firstOrNull { it.id == "maghrib" }?.time ?: "--:--"
                  )
              )
          }.getOrNull()
      }
      if (rows.isEmpty()) return null
      fun translated(key: String, fallback: String): String =
          strings.lookup(key) ?: fallback
      return RamadanPdfModel(
          title = "${translated("ramadan_card_title", "Ramadan")} ${ramadan.hijriYear}",
          subtitle = "${ramadan.fastingStart.format(dateFormat)} – ${ramadan.fastingEnd.format(dateFormat)}",
          generatedBy = translated("generated_by", "Generated by Sirat Companion"),
          dayHeader = translated("fasting_day_label", "Day"),
          dateHeader = translated("export_date", "Date"),
          imsakHeader = translated("timing_imsak", "Imsak"),
          fajrHeader = translated("prayer_fajr", "Fajr"),
          maghribHeader = translated("prayer_maghrib", "Maghrib / Iftar"),
          rows = rows,
          isRtl = strings.isRtl
      )
  }

@Composable
private fun RamadanInProgress(info: RamadanInfo) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  val fraction = if (info.totalDays > 0) {
      (info.currentDayNumber.toFloat() / info.totalDays.toFloat()).coerceIn(0f, 1f)
  } else {
      0f
  }

  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
      Text(
          text = strings.t("ramadan_day_of"),
          color = colors.textMuted,
          fontSize = 12.sp,
          modifier = Modifier.padding(end = 4.dp, bottom = 4.dp)
      )
      Text(
          text = "${info.currentDayNumber}",
          color = colors.accentGold,
          fontSize = 32.sp,
          fontWeight = FontWeight.Bold
      )
      Text(
          text = " ${strings.t("ramadan_day_of_suffix")}",
          color = colors.textMuted,
          fontSize = 12.sp,
          modifier = Modifier.padding(start = 6.dp, bottom = 4.dp)
      )
  }

  Spacer(Modifier.height(10.dp))
  Box(
      Modifier
          .fillMaxWidth()
          .height(6.dp)
          .clip(RoundedCornerShape(3.dp))
          .background(colors.tintMedium)
  ) {
      Box(
          Modifier
              .fillMaxWidth(fraction)
              .height(6.dp)
              .clip(RoundedCornerShape(3.dp))
              .background(colors.accentGold)
      )
  }

  Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
      Text(
          text = "${info.currentDayNumber} / ${info.totalDays}",
          color = colors.textMuted,
          fontSize = 10.sp,
          modifier = Modifier.weight(1f)
      )
      val ashra = info.ashras.firstOrNull {
          info.currentDayNumber in it.startHijriDay..it.endHijriDay
      }
      if (ashra != null) {
          val label = strings.lookup(ashra.nameKey)
          if (label != null) {
              Text(
                  text = label,
                  color = colors.accentGold,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Medium
              )
          }
      }
  }
}

@Composable
private fun RamadanCountdown(info: RamadanInfo) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier
                .size(94.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.accentGold),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "${info.daysUntilStart}",
                color = colors.textOnAccent,
                fontSize = 44.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = strings.t("home_days"),
                color = colors.textOnAccent.copy(alpha = 0.94f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = strings.t("ramadan_days_until"),
                color = colors.textWhite,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = RamadanHelper.formatLong(info.fastingStart, strings.languageTag),
                color = colors.accentGold,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

// ============================================================
// 10 â€” TODAY FAST CARD
// ============================================================

@Composable
private fun TodayFastCard() {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  val hijriOffset = AppState.hijriOffset
  val ramadanVersion = AppState.version(StorageKeys.RAMADAN_STATE_VERSION)
  val calendarVersion = AppState.version(StorageKeys.HIJRI_CALENDAR_VERSION)
  val scope = rememberCoroutineScope()

  var showMarkSheet by remember { mutableStateOf(false) }

  val state by produceState<TodayFastState?>(
      initialValue = null,
      "$hijriOffset|$ramadanVersion|$calendarVersion|${strings.languageTag}"
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              val info = RamadanHelper.getRamadanInfo(hijriOffset)
              if (info == null || !info.isRamadanNow) return@withContext null

              val store = RamadanStorage.load()
              val year = store.years.firstOrNull { it.hijriYear == info.hijriYear }
              val entry = year?.days?.getOrNull(info.currentDayNumber - 1)
              TodayFastState(
                  info = info,
                  status = entry?.status ?: FastingStatus.UNMARKED,
                  reason = entry?.reason,
                  customReason = entry?.customReason
              )
          }
      }.getOrNull()
  }

  val fast = state ?: return

  val persist: (FastingStatus, MissedReason?, String?) -> Unit = { status, reason, custom ->
      scope.launch(Dispatchers.IO) {
          runCatching {
              // `markDay` silently no-ops when the year has not been created
              // yet, so make sure it exists first (the source assumed it did).
              RamadanStorage.getOrCreateYear(fast.info.hijriYear, fast.info.totalDays)
              RamadanStorage.markDay(
                  hijriYear = fast.info.hijriYear,
                  day = fast.info.currentDayNumber,
                  status = status,
                  reason = if (status == FastingStatus.MISSED) reason else null,
                  customReason = if (status == FastingStatus.MISSED) custom else null
              )
          }.onFailure {
              AppLogger.error("HomeScreen", "today fast persist failed: ${it.message}")
          }
      }
  }

  DashboardCard(accentBorder = fast.status == FastingStatus.UNMARKED) {
      Row(
          Modifier.fillMaxWidth().padding(bottom = 12.dp),
          verticalAlignment = Alignment.CenterVertically
      ) {
          Icon(
              painter = painterResource(R.drawable.ic_fast),
              contentDescription = null,
              tint = colors.accentGold,
              modifier = Modifier.size(16.dp)
          )
          Spacer(Modifier.width(8.dp))
          Text(
              text = strings.t("section_fasting"),
              color = colors.textMuted,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 1.2.sp,
              modifier = Modifier.weight(1f)
          )
          Text(
              text = "${strings.t("fasting_day_label")} " +
                  "${fast.info.currentDayNumber} / ${fast.info.totalDays}",
              color = colors.accentGold,
              fontSize = 11.sp,
              fontWeight = FontWeight.Medium
          )
      }

      when (fast.status) {
          FastingStatus.UNMARKED -> {
              Text(
                  text = strings.t("fasting_mark_title"),
                  color = colors.textMuted,
                  fontSize = 14.sp,
                  textAlign = TextAlign.Center,
                  modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
              )
              Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  FastActionButton(
                      modifier = Modifier.weight(1f),
                      icon = R.drawable.ic_check,
                      label = strings.t("fasting_status_fasted"),
                      background = colors.accentGold,
                      content = colors.textOnAccent,
                      onClick = { persist(FastingStatus.FASTED, null, null) }
                  )
                  FastActionButton(
                      modifier = Modifier.weight(1f),
                      icon = R.drawable.ic_close,
                      label = strings.t("fasting_status_missed"),
                      background = colors.tintSoft,
                      content = colors.textWhite,
                      bordered = true,
                      onClick = { showMarkSheet = true }
                  )
              }
          }

          FastingStatus.FASTED -> {
              Row(
                  Modifier
                      .fillMaxWidth()
                      .clip(RoundedCornerShape(12.dp))
                      .clickable { showMarkSheet = true }
                      .padding(vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically
              ) {
                  Icon(
                      painter = painterResource(R.drawable.ic_check),
                      contentDescription = null,
                      tint = colors.accentGold,
                      modifier = Modifier.size(22.dp)
                  )
                  Spacer(Modifier.width(12.dp))
                  Text(
                      text = strings.t("fasting_status_fasted"),
                      color = colors.accentGold,
                      fontSize = 16.sp,
                      fontWeight = FontWeight.Bold,
                      modifier = Modifier.weight(1f)
                  )
                  Icon(
                      painter = painterResource(R.drawable.ic_edit),
                      contentDescription = null,
                      tint = colors.accentGold.copy(alpha = 0.7f),
                      modifier = Modifier.size(16.dp)
                  )
              }
          }

          FastingStatus.MISSED -> {
              Row(
                  Modifier
                      .fillMaxWidth()
                      .clip(RoundedCornerShape(12.dp))
                      .clickable { showMarkSheet = true }
                      .padding(vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically
              ) {
                  Icon(
                      painter = painterResource(R.drawable.ic_close),
                      contentDescription = null,
                      tint = colors.statusExpress,
                      modifier = Modifier.size(22.dp)
                  )
                  Spacer(Modifier.width(12.dp))
                  Column(Modifier.weight(1f)) {
                      Text(
                          text = strings.t("fasting_status_missed"),
                          color = colors.statusExpress,
                          fontSize = 16.sp,
                          fontWeight = FontWeight.Bold
                      )
                      val reason = missedLabel(fast, strings)
                      if (reason.isNotEmpty()) {
                          Text(
                              text = reason,
                              color = colors.accentGold,
                              fontSize = 11.sp,
                              maxLines = 1,
                              overflow = TextOverflow.Ellipsis,
                              modifier = Modifier.padding(top = 2.dp)
                          )
                      }
                  }
                  Icon(
                      painter = painterResource(R.drawable.ic_edit),
                      contentDescription = null,
                      tint = colors.accentGold.copy(alpha = 0.7f),
                      modifier = Modifier.size(16.dp)
                  )
              }
          }
      }
  }

  if (showMarkSheet) {
      FastMarkSheet(
          current = fast.status,
          onFasted = {
              showMarkSheet = false
              persist(FastingStatus.FASTED, null, null)
          },
          onMissed = { reason, custom ->
              showMarkSheet = false
              persist(FastingStatus.MISSED, reason, custom)
          },
          onClear = {
              showMarkSheet = false
              persist(FastingStatus.UNMARKED, null, null)
          },
          onDismiss = { showMarkSheet = false }
      )
  }
}

private data class TodayFastState(
  val info: RamadanInfo,
  val status: FastingStatus,
  val reason: MissedReason?,
  val customReason: String?
)

@Composable
private fun FastActionButton(
  modifier: Modifier = Modifier,
  icon: Int,
  label: String,
  background: Color,
  content: Color,
  bordered: Boolean = false,
  onClick: () -> Unit
) {
  val colors = LocalThemeColors.current

  Row(
      modifier
          .height(46.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(background)
          .then(
              if (bordered) {
                  Modifier.border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp))
              } else {
                  Modifier
              }
          )
          .clickable(onClick = onClick),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically
  ) {
      Icon(
          painter = painterResource(icon),
          contentDescription = null,
          tint = content,
          modifier = Modifier.size(16.dp)
      )
      Spacer(Modifier.width(6.dp))
      Text(
          text = label,
          color = content,
          fontSize = 14.sp,
          fontWeight = FontWeight.Medium,
          maxLines = 1
      )
  }
}

/**
 * Mark sheet for today's fast (`TodayMarkSheet` + `TodayReasonSheet` in the
 * source, merged into one sheet because both only ever edit today).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FastMarkSheet(
  current: FastingStatus,
  onFasted: () -> Unit,
  onMissed: (MissedReason, String?) -> Unit,
  onClear: () -> Unit,
  onDismiss: () -> Unit
) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  var selected by remember { mutableStateOf<MissedReason?>(null) }
  var custom by remember { mutableStateOf("") }

  ModalBottomSheet(
      onDismissRequest = onDismiss,
      containerColor = colors.cardDark,
      contentColor = colors.textWhite
  ) {
      Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
          Text(
              text = strings.t("fasting_reason_title"),
              color = colors.textWhite,
              fontSize = 18.sp,
              fontWeight = FontWeight.Bold
          )
          Spacer(Modifier.height(12.dp))

          MissedReason.entries.forEach { reason ->
              val label = strings.lookup("fasting_reason_${reason.value}") ?: reason.value
              val isSelected = selected == reason
              Row(
                  Modifier
                      .fillMaxWidth()
                      .clip(RoundedCornerShape(12.dp))
                      .background(if (isSelected) colors.tintSoft else Color.Transparent)
                      .clickable {
                          selected = reason
                          // A specific reason needs no further confirmation;
                          // the freeform "Other" waits for the text field.
                          if (reason != MissedReason.OTHER) {
                              onMissed(reason, null)
                          }
                      }
                      .padding(horizontal = 12.dp, vertical = 12.dp),
                  verticalAlignment = Alignment.CenterVertically
              ) {
                  Box(
                      Modifier
                          .size(22.dp)
                          .clip(CircleShape)
                          .border(
                              width = if (isSelected) 2.dp else 1.dp,
                              color = if (isSelected) colors.accentGold else colors.borderStrong,
                              shape = CircleShape
                          ),
                      contentAlignment = Alignment.Center
                  ) {
                      if (isSelected) {
                          Box(
                              Modifier
                                  .size(10.dp)
                                  .clip(CircleShape)
                                  .background(colors.accentGold)
                          )
                      }
                  }
                  Spacer(Modifier.width(14.dp))
                  Text(
                      text = label,
                      color = if (isSelected) colors.accentGold else colors.textWhite,
                      fontSize = 15.sp,
                      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                  )
              }
          }

          if (selected == MissedReason.OTHER) {
              Spacer(Modifier.height(8.dp))
              Text(
                  text = strings.t("fasting_reason_custom_label"),
                  color = colors.textMuted,
                  fontSize = 11.sp,
                  modifier = Modifier.padding(bottom = 6.dp)
              )
              OutlinedTextField(
                  value = custom,
                  onValueChange = { custom = it },
                  placeholder = {
                      Text(
                          text = strings.t("fasting_reason_custom_placeholder"),
                          color = colors.placeholder,
                          fontSize = 14.sp
                      )
                  },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth()
              )
              Spacer(Modifier.height(12.dp))
              Row(
                  Modifier
                      .fillMaxWidth()
                      .height(46.dp)
                      .clip(RoundedCornerShape(12.dp))
                      .background(colors.accentGold)
                      .clickable {
                          onMissed(MissedReason.OTHER, custom.trim().ifBlank { null })
                      },
                  horizontalArrangement = Arrangement.Center,
                  verticalAlignment = Alignment.CenterVertically
              ) {
                  Text(
                      text = strings.t("save"),
                      color = colors.textOnAccent,
                      fontSize = 15.sp,
                      fontWeight = FontWeight.Medium
                  )
              }
          }

          if (current != FastingStatus.UNMARKED) {
              Spacer(Modifier.height(8.dp))
              Row(
                  Modifier
                      .fillMaxWidth()
                      .height(46.dp)
                      .clip(RoundedCornerShape(12.dp))
                      .background(colors.tintSoft)
                      .border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp))
                      .clickable(onClick = onClear),
                  horizontalArrangement = Arrangement.Center,
                  verticalAlignment = Alignment.CenterVertically
              ) {
                  Text(
                      text = strings.t("fasting_clear"),
                      color = colors.textWhite,
                      fontSize = 15.sp
                  )
              }
          }

          Spacer(Modifier.height(8.dp))
          Row(
              Modifier
                  .fillMaxWidth()
                  .height(46.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .background(colors.tintSubtle)
                  .clickable(onClick = onFasted),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically
          ) {
              Text(
                  text = strings.t("fasting_status_fasted"),
                  color = colors.accentGold,
                  fontSize = 15.sp,
                  fontWeight = FontWeight.Medium
              )
          }
          Spacer(Modifier.height(6.dp))
          Row(
              Modifier
                  .fillMaxWidth()
                  .height(46.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .clickable(onClick = onDismiss),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically
          ) {
              Text(
                  text = strings.t("cancel"),
                  color = colors.textMuted,
                  fontSize = 15.sp
              )
          }
          Spacer(Modifier.height(24.dp))
      }
  }
}

private fun missedLabel(state: TodayFastState, strings: Strings): String {
  val reason = state.reason ?: return ""
  if (reason == MissedReason.OTHER && !state.customReason.isNullOrBlank()) {
      return state.customReason
  }
  return strings.lookup("fasting_reason_${reason.value}") ?: ""
}

// ============================================================
// 11 â€” DUAS OF THE DAY
// ============================================================

@Composable
private fun DuasCard(onNavigate: (String) -> Unit, isFriday: Boolean) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  val context = LocalContext.current
  val hijriOffset = AppState.hijriOffset
  val calendarVersion = AppState.version(StorageKeys.HIJRI_CALENDAR_VERSION)
  val customEventsVersion = AppState.version(StorageKeys.CUSTOM_EVENTS_VERSION)
  val revision = PreferencesHelper.revision

  val state by produceState<CardResult<List<CompleteDua>>>(
      initialValue = CardResult.Pending,
      "$hijriOffset|$calendarVersion|$customEventsVersion|$revision|$isFriday|${strings.languageTag}"
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              BundleBootstrap.awaitReady()
              val uiLang = strings.languageTag
              val stored = SettingsHelper.getDuaTranslationLang()
              val transLang = if (stored.isBlank() || stored == "default") uiLang else stored

              val all = DuaService.loadDuas(context, transLang, uiLang)
              if (all.isEmpty()) {
                  emptyList()
              } else {
                  val ramadanInfo = RamadanHelper.getRamadanInfo(hijriOffset)?.let {
                      com.siratcompanion.android.duas.RamadanInfo(
                          isRamadanNow = it.isRamadanNow,
                          currentDayNumber = it.currentDayNumber
                      )
                  }
                  val activeEvent = DateHelper.getUpcomingImportantDates(
                      offsetDays = hijriOffset,
                      perspective = SettingsHelper.getEventPerspective(),
                      monthNames = hijriMonthNames(strings)
                  ).firstOrNull()?.let {
                      com.siratcompanion.android.duas.UpcomingImportantDate(it.key)
                  }
                  val customEvents = loadUpcomingCustomEvents(hijriOffset)
                      .map { com.siratcompanion.android.duas.UpcomingCustomEvent(it.event.title) }

                  DuaService.getDailyDuas(
                      allDuas = all,
                      ramadanInfo = ramadanInfo,
                      isFriday = isFriday,
                      activeIslamicEvent = activeEvent,
                      upcomingCustomEvents = customEvents,
                      lang = uiLang
                  )
              }
          }
      }.fold({ CardResult.Ready(it) }, { CardResult.Unavailable })
  }

  val daily = when (val result = state) {
      CardResult.Pending -> {
          EmptyCard(
              titleKey = "home_duas_title",
              messageKey = "loading_location",
              iconRes = R.drawable.ic_dua,
              onNavigate = onNavigate,
              navigateTo = "duas"
          )
          return
      }

      CardResult.Unavailable -> {
          EmptyCard(
              titleKey = "home_duas_title",
              messageKey = "hadith_no_results",
              iconRes = R.drawable.ic_dua,
              onNavigate = onNavigate,
              navigateTo = "duas"
          )
          return
      }

      is CardResult.Ready -> result.value
  }

  if (daily.isEmpty()) {
      EmptyCard(
          titleKey = "home_duas_title",
          messageKey = "hadith_no_results",
          iconRes = R.drawable.ic_dua,
          onNavigate = onNavigate,
          navigateTo = "duas"
      )
      return
  }

  DashboardCard {
      Row(
          Modifier.fillMaxWidth().padding(bottom = 12.dp),
          verticalAlignment = Alignment.CenterVertically
      ) {
          Icon(
              painter = painterResource(R.drawable.ic_dua),
              contentDescription = null,
              tint = colors.accentGold,
              modifier = Modifier.size(16.dp)
          )
          Spacer(Modifier.width(8.dp))
          Text(
              text = strings.t("home_duas_title"),
              color = colors.textMuted,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 1.2.sp,
              modifier = Modifier.weight(1f)
          )
          HeaderLink(strings.t("view_all")) { onNavigate("duas") }
      }

      daily.take(3).forEach { dua ->
          Row(
              Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(10.dp))
                  .background(colors.tintSubtle)
                  .clickable { onNavigate("duas") }
                  .padding(12.dp),
              verticalAlignment = Alignment.CenterVertically
          ) {
              Column(Modifier.weight(1f)) {
                  Text(
                      text = dua.translatedName,
                      color = colors.textWhite,
                      fontSize = 14.sp,
                      fontWeight = FontWeight.Medium,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                  )
                  if (dua.translatedText.isNotBlank()) {
                      Text(
                          text = dua.translatedText,
                          color = colors.textMuted,
                          fontSize = 11.sp,
                          lineHeight = 16.sp,
                          maxLines = 2,
                          overflow = TextOverflow.Ellipsis,
                          modifier = Modifier.padding(top = 2.dp)
                      )
                  }
                  if (dua.sources.isNotEmpty()) {
                      DuaSourcePills(
                          sources = dua.sources,
                          languageTag = strings.languageTag,
                          onNavigate = onNavigate
                      )
                  }
              }
              Spacer(Modifier.width(10.dp))
              ChevronIcon(12)
          }
          Spacer(Modifier.height(10.dp))
      }
  }
}


@Composable
private fun DuaSourcePills(
    sources: List<DuaSource>,
    languageTag: String,
    onNavigate: (String) -> Unit
) {
    ReferenceChips(
        sources.mapIndexed { index, source ->
            ReferenceChipItem(
                key = "${source.type}:$index:${source.id.orEmpty()}",
                label = duaSourceLabel(source, languageTag),
                onClick = { navigateFromDuaSource(source, onNavigate) }
            )
        },
        Modifier.padding(top = 6.dp)
    )
}

private fun duaSourceLabel(source: DuaSource, languageTag: String): String {
  source.display?.takeIf { it.isNotBlank() }?.let { return it }
  if (source.type == "quran" && source.surah != null && source.ayah != null) {
      return if (languageTag.startsWith("ar")) {
          "القرآن الكريم ${source.surah}:${source.ayah}"
      } else {
          "The Holy Quran ${source.surah}:${source.ayah}"
      }
  }
  val raw = source.id.orEmpty()
  if (source.type == "hadith" && raw.contains(':')) {
      val (collection, number) = raw.split(':', limit = 2)
      val name = when (collection.lowercase(Locale.US).replace("_", "")) {
          "bukh", "bukhari", "sahihbukhari" -> "Sahih al-Bukhari"
          "musl", "muslim", "sahihmuslim" -> "Sahih Muslim"
          "abud", "abudawud" -> "Sunan Abu Dawud"
          "tirm", "tirmidhi" -> "Jami at-Tirmidhi"
          "nasa", "nasai" -> "Sunan an-Nasa'i"
          "ibnm", "ibnmajah" -> "Sunan Ibn Majah"
          "mali", "malik" -> "Muwatta Malik"
          else -> collection.replaceFirstChar { it.uppercase() }
      }
      return "$name $number"
  }
  return raw.ifBlank { source.type.replaceFirstChar { it.uppercase() } }
}

private fun navigateFromDuaSource(source: DuaSource, onNavigate: (String) -> Unit) {
  when (source.type) {
      "quran" -> if (source.surah != null && source.ayah != null) {
          onNavigate("surah/${source.surah}?ayah=${source.ayah}")
      } else {
          onNavigate("duas")
      }
      "hadith" -> source.id?.trim()?.takeIf { it.isNotBlank() }?.let { hadithId ->
          // Deep-link to the exact collection and hadith number.
          onNavigate("hadith_details/$hadithId")
      } ?: onNavigate("duas")
      else -> onNavigate("duas")
  }
}

// ============================================================
// 12 â€” BOUND TASBIHS
// ============================================================

@Composable
private fun BoundTasbihsCard(onNavigate: (String) -> Unit) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  val scope = rememberCoroutineScope()
  val tasbihVersion = AppState.version(StorageKeys.TASBIH_STATE_VERSION)

  val state by produceState<CardResult<List<PrayerGroupUi>>>(
      initialValue = CardResult.Pending,
      "$tasbihVersion|${strings.languageTag}"
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              BundleBootstrap.awaitReady()
              val loaded = TasbihStorage.load(TasbihManager.createDefaults())
              buildPrayerGroups(loaded.tasbihs.filter { it.boundPrayerIds.isNotEmpty() }, strings)
          }
      }.fold({ CardResult.Ready(it) }, { CardResult.Unavailable })
  }

  val groups = when (val result = state) {
      CardResult.Pending -> {
          EmptyCard(
              titleKey = "home_tasbih_tracker",
              messageKey = "loading_location",
              iconRes = R.drawable.ic_nav_tasbih
          )
          return
      }

      CardResult.Unavailable -> {
          EmptyCard(
              titleKey = "home_tasbih_tracker",
              messageKey = "bind_to_prayers",
              iconRes = R.drawable.ic_nav_tasbih
          )
          return
      }

      is CardResult.Ready -> result.value
  }

  if (groups.isEmpty()) {
      // Shown once even for a user who has never bound a tasbih, so the
      // feature is discoverable from Home rather than invisible.
      EmptyCard(
          titleKey = "home_tasbih_tracker",
          messageKey = "bind_to_prayers",
          iconRes = R.drawable.ic_nav_tasbih
      )
      return
  }

  DashboardCard {
      Row(
          Modifier.fillMaxWidth().padding(bottom = 12.dp),
          verticalAlignment = Alignment.CenterVertically
      ) {
          Icon(
              painter = painterResource(R.drawable.ic_nav_tasbih),
              contentDescription = null,
              tint = colors.accentGold,
              modifier = Modifier.size(16.dp)
          )
          Spacer(Modifier.width(8.dp))
          Text(
              text = strings.t("home_tasbih_tracker"),
              color = colors.textMuted,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 1.2.sp,
              modifier = Modifier.weight(1f)
          )
      }

      groups.forEach { group ->
          Column(
              Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(10.dp))
                  .background(colors.tintSubtle)
                  .padding(8.dp)
          ) {
              Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                  Text(
                      text = strings.lookup("prayer_${group.prayerId}") ?: group.prayerId,
                      color = colors.accentGold,
                      fontSize = 11.sp,
                      fontWeight = FontWeight.Bold,
                      letterSpacing = 0.8.sp,
                      modifier = Modifier.weight(1f)
                  )
                  val complete = group.doneCount == group.totalCount
                  Text(
                      text = "${group.doneCount}/${group.totalCount}",
                      color = if (complete) colors.accentGold else colors.textMuted,
                      fontSize = 10.sp,
                      fontWeight = if (complete) FontWeight.Medium else FontWeight.Normal,
                      modifier = if (complete) {
                          Modifier
                              .clip(RoundedCornerShape(8.dp))
                              .background(colors.tintSoft)
                              .padding(horizontal = 8.dp, vertical = 2.dp)
                      } else {
                          Modifier
                      }
                  )
              }
              group.rows.forEach { row ->
                  Row(
                      Modifier
                          .fillMaxWidth()
                          .clip(RoundedCornerShape(8.dp))
                          .clickable {
                              scope.launch {
                                  withContext(Dispatchers.IO) {
                                      PreferencesHelper.setString("tasbih_active_prayer", group.prayerId)
                                      PreferencesHelper.flushNow()
                                      val loaded = TasbihStorage.load(TasbihManager.createDefaults())
                                      TasbihStorage.save(loaded.tasbihs, row.tasbihId, row.dhikrIndex)
                                  }
                                  onNavigate("tasbih")
                              }
                          }
                          .padding(vertical = 6.dp),
                      verticalAlignment = Alignment.CenterVertically
                  ) {
                      Icon(
                          painter = painterResource(
                              if (row.completed) R.drawable.ic_check else R.drawable.ic_nav_tasbih
                          ),
                          contentDescription = null,
                          tint = if (row.completed) colors.accentGold else colors.textMuted,
                          modifier = Modifier.size(14.dp)
                      )
                      Spacer(Modifier.width(10.dp))
                      Column(Modifier.weight(1f)) {
                          Text(
                              text = row.name,
                              color = if (row.completed) colors.textMuted else colors.textWhite,
                              fontSize = 13.sp,
                              fontWeight = if (row.completed) {
                                  FontWeight.Normal
                              } else {
                                  FontWeight.Medium
                              },
                              textDecoration = if (row.completed) {
                                  TextDecoration.LineThrough
                              } else {
                                  TextDecoration.None
                              },
                              maxLines = 1,
                              overflow = TextOverflow.Ellipsis
                          )
                          if (!row.completed && row.targetCount > 0) {
                              Text(
                                  text = "${row.currentCount}/${row.targetCount}",
                                  color = colors.textMuted,
                                  fontSize = 10.sp,
                                  modifier = Modifier.padding(top = 1.dp)
                              )
                          }
                      }
                      Spacer(Modifier.width(8.dp))
                      Icon(
                          painter = painterResource(R.drawable.ic_chevron_right),
                          contentDescription = strings.t("tab_tasbih"),
                          tint = colors.accentGold.copy(alpha = 0.72f),
                          modifier = Modifier
                              .size(14.dp)
                              .rotate(if (strings.isRtl) 180f else 0f)
                              .testTag("home_bound_tasbih_chevron_${row.tasbihId}")
                      )
                  }
              }
          }
          Spacer(Modifier.height(10.dp))
      }
  }
}

private data class BoundRowUi(
  val tasbihId: String,
  val dhikrIndex: Int,
  val name: String,
  val completed: Boolean,
  val currentCount: Int,
  val targetCount: Int
)

private data class PrayerGroupUi(
  val prayerId: String,
  val doneCount: Int,
  val totalCount: Int,
  val rows: List<BoundRowUi>
)

/**
 * Group prayer-bound tasbihs by prayer, in the canonical order.
 *
 * Completion and the pending dhikr come straight from [TasbihManager], so this
 * card cannot disagree with the Tasbih tab.
 */
private fun buildPrayerGroups(bound: List<Tasbih>, strings: Strings): List<PrayerGroupUi> {
  return listOf("fajr", "dhuhr", "asr", "maghrib", "isha").mapNotNull { prayerId ->
      val forPrayer = bound.filter { it.boundPrayerIds.contains(prayerId) }
      if (forPrayer.isEmpty()) return@mapNotNull null

      var done = 0
      val rows = forPrayer.map { tasbih ->
          val completed = tasbih.dhikrs.isNotEmpty() &&
              tasbih.dhikrs.all { dhikr ->
                  (dhikr.liveCounts?.get(prayerId) ?: 0) >= dhikr.target
              }
          if (completed) done++
          val index = TasbihManager.findFirstPendingDhikrIndex(tasbih, prayerId)
          val dhikr: Dhikr? = tasbih.dhikrs.getOrNull(index)
          BoundRowUi(
              tasbihId = tasbih.id,
              dhikrIndex = index,
              name = tasbih.nameKey?.let { strings.lookup(it) } ?: tasbih.name,
              completed = completed,
              currentCount = dhikr?.liveCounts?.get(prayerId) ?: 0,
              targetCount = dhikr?.target ?: 0
          )
      }
      PrayerGroupUi(
          prayerId = prayerId,
          doneCount = done,
          totalCount = rows.size,
          rows = rows
      )
  }
}

// ============================================================
// 13 â€” CUSTOM EVENTS
// ============================================================

@Composable
private fun CustomEventsCard(onNavigate: (String) -> Unit) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  val hijriOffset = AppState.hijriOffset
  val customEventsVersion = AppState.version(StorageKeys.CUSTOM_EVENTS_VERSION)
  val calendarVersion = AppState.version(StorageKeys.HIJRI_CALENDAR_VERSION)

  val state by produceState<CardResult<List<CustomEventRow>>>(
      initialValue = CardResult.Pending,
      "$hijriOffset|$customEventsVersion|$calendarVersion|${strings.languageTag}"
  ) {
      value = runCatching { withContext(Dispatchers.IO) { loadUpcomingCustomEvents(hijriOffset) } }
          .fold({ CardResult.Ready(it) }, { CardResult.Unavailable })
  }

  val events = when (val result = state) {
      CardResult.Pending,
      CardResult.Unavailable -> return
      is CardResult.Ready -> result.value
  }

  if (events.isEmpty()) return

  DashboardCard {
      Row(
          Modifier.fillMaxWidth().padding(bottom = 12.dp),
          verticalAlignment = Alignment.CenterVertically
      ) {
          Icon(
              painter = painterResource(R.drawable.ic_custom_event),
              contentDescription = null,
              tint = colors.accentGold,
              modifier = Modifier.size(16.dp)
          )
          Spacer(Modifier.width(8.dp))
          Text(
              text = strings.t("upcoming_custom_events"),
              color = colors.textMuted,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 1.2.sp,
              modifier = Modifier.weight(1f)
          )
      }

      events.take(3).forEach { row ->
          Row(
              Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(10.dp))
                  .background(colors.tintSubtle)
                  .clickable { onNavigate("calendar-date/${row.date}") }
                  .padding(start = 4.dp, top = 4.dp, end = 8.dp, bottom = 4.dp),
              verticalAlignment = Alignment.CenterVertically
          ) {
              Column(
                  Modifier
                      .width(48.dp)
                      .height(52.dp)
                      .clip(RoundedCornerShape(10.dp))
                      .background(colors.accentGold)
                      .padding(horizontal = 4.dp, vertical = 6.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.SpaceBetween
              ) {
                  Text(
                      text = row.date.month.name.take(3),
                      color = Color.White,
                      fontSize = 9.sp,
                      lineHeight = 11.sp,
                      fontWeight = FontWeight.Bold,
                      textAlign = TextAlign.Center,
                      maxLines = 1,
                      modifier = Modifier.fillMaxWidth()
                  )
                  Text(
                      text = "${row.date.dayOfMonth}",
                      color = Color.White,
                      fontSize = 17.sp,
                      lineHeight = 19.sp,
                      fontWeight = FontWeight.Bold,
                      textAlign = TextAlign.Center,
                      maxLines = 1,
                      modifier = Modifier.fillMaxWidth()
                  )
              }
              Spacer(Modifier.width(12.dp))
              Column(Modifier.weight(1f)) {
                  Text(
                      text = row.event.title,
                      color = colors.textWhite,
                      fontSize = 14.sp,
                      fontWeight = FontWeight.Medium,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                  )
                  Text(
                      text = formatHijriDate(row.date, hijriOffset, strings),
                      color = colors.accentGold,
                      fontSize = 11.sp,
                      fontWeight = FontWeight.Medium,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.padding(top = 3.dp)
                  )
                  Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                      Text(
                          text = daysLabel(
                              ChronoUnit.DAYS.between(LocalDate.now(), row.date).toInt(),
                              strings
                          ),
                          color = colors.textMuted,
                          fontSize = 10.sp,
                          maxLines = 1
                      )
                      val recurrence = row.event.recurrence
                          ?.takeIf { it != RecurrenceType.NONE }
                          ?.let { strings.lookup("recur_${it.value}") }
                      if (recurrence != null) {
                          Text(
                              text = " · $recurrence",
                              color = colors.textMuted,
                              fontSize = 10.sp,
                              maxLines = 1,
                              overflow = TextOverflow.Ellipsis
                          )
                      }
                  }
              }
              Spacer(Modifier.width(8.dp))
              ChevronIcon(12)
          }
          Spacer(Modifier.height(10.dp))
      }
  }
}

private data class CustomEventRow(val event: CustomEvent, val date: LocalDate)

/**
 * The upcoming occurrences of the user's custom events, nearest first.
 *
 * `CustomEventNotifier.getNextOccurrence` is not part of this slice's ported
 * services (it is a notifier class in the ArkTS build, and this slice writes
 * only HomeScreen.kt), so the recurrence maths lives here, mirroring it:
 * a one-off event keeps its exact Hijri date, yearly events scan for the next
 * matching Hijri day, monthly events for the next matching Hijri day-of-month,
 * and weekly events for the next matching Gregorian weekday.
 */
private suspend fun loadUpcomingCustomEvents(hijriOffset: Int): List<CustomEventRow> {
  val all = CustomEventStorage.load()
  val today = LocalDate.now()

  return all.mapNotNull { event ->
      val date = nextOccurrenceOf(event, today, hijriOffset) ?: return@mapNotNull null
      if (date.isBefore(today)) return@mapNotNull null
      CustomEventRow(event, date)
  }.sortedBy { it.date.toEpochDay() }
}

private fun nextOccurrenceOf(event: CustomEvent, today: LocalDate, hijriOffset: Int): LocalDate? =
  when (event.recurrence ?: RecurrenceType.NONE) {
      RecurrenceType.NONE -> HijriCalendarHelper.findGregorianForHijri(
          year = event.hijriYear,
          month = event.hijriMonth,
          day = event.hijriDay,
          offsetDays = hijriOffset,
          anchor = today
      )

      RecurrenceType.YEARLY -> DateHelper.findGregorianDateForHijri(
          targetMonth = event.hijriMonth,
          targetDay = event.hijriDay,
          startDate = today,
          offsetDays = hijriOffset
      )

      RecurrenceType.MONTHLY -> (0..60).firstNotNullOfOrNull { delta ->
          val candidate = today.plusDays(delta.toLong())
          val hijri = HijriCalendarHelper.getHijriDate(candidate, hijriOffset)
          if (hijri.day == event.hijriDay) candidate else null
      }

      RecurrenceType.WEEKLY -> {
          val targetDow = event.gregorianDayOfWeek
          if (targetDow == null) {
              null
          } else {
              (0..7).firstNotNullOfOrNull { delta ->
                  val candidate = today.plusDays(delta.toLong())
                  if (candidate.dayOfWeek.value % 7 == targetDow) candidate else null
              }
          }
      }
  }

private fun formatHijriDate(date: LocalDate, hijriOffset: Int, strings: Strings): String {
  val hijri = runCatching { HijriCalendarHelper.getHijriDate(date, hijriOffset) }.getOrNull()
      ?: return ""
  val month = hijriMonthNames(strings).getOrElse(hijri.month - 1) { "" }
  return "${hijri.day} $month ${hijri.year}"
}

// ============================================================
// 14 â€” QADA BANNER
// ============================================================

@Composable
private fun QadaHomeBanner(onNavigate: (String) -> Unit) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  val hijriOffset = AppState.hijriOffset
  val ramadanVersion = AppState.version(StorageKeys.RAMADAN_STATE_VERSION)
  val calendarVersion = AppState.version(StorageKeys.HIJRI_CALENDAR_VERSION)

  val summary by produceState<QadaSummary?>(
      initialValue = null,
      "$hijriOffset|$ramadanVersion|$calendarVersion|${strings.languageTag}"
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              // The banner owns the same "is logging allowed right now" gate
              // as `shouldShowQadaCard`: no Eid, no active Ramadan, and not
              // inside the 60-day pre-Ramadan preview.
              if (RamadanHelper.getEidInfo(hijriOffset) != null) {
                  return@withContext null
              }
              val ramadan = RamadanHelper.getRamadanInfo(hijriOffset)
              if (ramadan != null) {
                  if (ramadan.isRamadanNow) return@withContext null
                  if (ramadan.daysUntilStart in 0..60) return@withContext null
              }
              val store = RamadanStorage.load()
              RamadanStorage.computeQadaSummary(store).takeIf { it.remaining > 0 }
          }
      }.getOrNull()
  }

  val qada = summary ?: return

  Row(
      Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(Theme.radiusMedium.dp))
          .background(colors.cardDark)
          .border(1.dp, colors.borderSoft, RoundedCornerShape(Theme.radiusMedium.dp))
          .clickable { onNavigate("ramadan") }
          .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically
  ) {
      Icon(
          painter = painterResource(R.drawable.ic_refresh),
          contentDescription = null,
          tint = colors.accentGold,
          modifier = Modifier.size(16.dp)
      )
      Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f)) {
          Text(
              text = strings.t("section_qada"),
              color = colors.textMuted,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 1.2.sp
          )
          Text(
              text = qadaBannerText(qada.remaining, strings),
              color = colors.textWhite,
              fontSize = 13.sp,
              fontWeight = FontWeight.Medium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(top = 2.dp)
          )
      }
      ChevronIcon(16)
  }
  Spacer(Modifier.height(14.dp))
}

/** `n === 1` singular, the Arabic dual for two, plural otherwise. */
private fun qadaBannerText(count: Int, strings: Strings): String {
  if (count <= 0) return ""
  if (count == 2 && strings.languageTag == "ar") {
      return strings.t("qada_banner_dual")
  }
  val word = if (count == 1) {
      strings.t("qada_banner_singular")
  } else {
      strings.t("qada_banner_plural")
  }
  return "$count $word"
}

// ============================================================
// 15 â€” NEXT THREE DAYS
// ============================================================

@Composable
private fun Next3DaysPreview(onNavigate: (String) -> Unit) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  val hijriOffset = AppState.hijriOffset
  val calcVersion = AppState.version(StorageKeys.CALC_SETTINGS_VERSION)
  val locationVersion = AppState.version(StorageKeys.LOCATION_VERSION)
  val revision = PreferencesHelper.revision

  val state by produceState<CardResult<List<DayPreviewUi>>>(
      initialValue = CardResult.Pending,
      "$hijriOffset|$calcVersion|$locationVersion|$revision|${strings.languageTag}"
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              val weekdays = strings.array("days_of_week_short").takeIf { it.size == 7 }
                  ?: listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
              val months = hijriMonthNames(strings)

              (0..2).mapNotNull { offset ->
                  runCatching {
                      val previewDay = buildPrayerDay(dayOffset = offset, hijriOffset = hijriOffset)
                      val hijri = previewDay.hijri
                      DayPreviewUi(
                          label = when (offset) {
                              0 -> strings.t("today")
                              1 -> strings.t("home_event_tomorrow")
                              else -> {
                                  val dow = previewDay.date.toInstant()
                                      .atZone(ZoneId.systemDefault())
                                      .dayOfWeek
                                      .value % 7
                                  weekdays.getOrElse(dow) { "" }
                              }
                          },
                          hijriLabel = "${hijri.day} ${months.getOrElse(hijri.month - 1) { "" }}",
                          times = previewDay.prayers.map { prayer ->
                              prayer.id to ClockFormatHelper.reformat(prayer.time)
                          }
                      )
                  }.getOrNull()
              }
          }
      }.fold({ CardResult.Ready(it) }, { CardResult.Unavailable })
  }

  val previews = when (val result = state) {
      CardResult.Pending -> {
          EmptyCard(
              titleKey = "next_3_days",
              messageKey = "loading_location",
              iconRes = R.drawable.ic_nav_calendar,
              onNavigate = onNavigate,
              navigateTo = "settings",
              linkKey = "title_settings"
          )
          return
      }

      CardResult.Unavailable -> {
          EmptyCard(
              titleKey = "next_3_days",
              messageKey = "location_unavailable",
              iconRes = R.drawable.ic_nav_calendar,
              onNavigate = onNavigate,
              navigateTo = "settings",
              linkKey = "title_settings"
          )
          return
      }

      is CardResult.Ready -> result.value
  }

  if (previews.isEmpty()) {
      EmptyCard(
          titleKey = "next_3_days",
          messageKey = "location_unavailable",
          iconRes = R.drawable.ic_nav_calendar,
          onNavigate = onNavigate,
          navigateTo = "settings",
          linkKey = "title_settings"
      )
      return
  }

  DashboardCard {
      Row(
          Modifier.fillMaxWidth().padding(bottom = 12.dp),
          verticalAlignment = Alignment.CenterVertically
      ) {
          Icon(
              painter = painterResource(R.drawable.ic_nav_calendar),
              contentDescription = null,
              tint = colors.accentGold,
              modifier = Modifier.size(16.dp)
          )
          Spacer(Modifier.width(8.dp))
          Text(
              text = strings.t("next_3_days"),
              color = colors.textMuted,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 1.5.sp,
              modifier = Modifier.weight(1f)
          )
      }

      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          previews.forEach { preview ->
              Column(
                  Modifier
                      .weight(1f)
                      .height(244.dp)
                      .clip(RoundedCornerShape(10.dp))
                      .background(colors.tintSubtle)
                      .border(1.dp, colors.borderSoft, RoundedCornerShape(10.dp))
                      .padding(10.dp),
                  horizontalAlignment = Alignment.CenterHorizontally
              ) {
                  Text(
                      text = preview.label,
                      color = colors.textWhite,
                      fontSize = 12.sp,
                      fontWeight = FontWeight.Bold,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                  )
                  Box(
                      modifier = Modifier
                          .fillMaxWidth()
                          .height(44.dp),
                      contentAlignment = Alignment.Center
                  ) {
                      Text(
                          text = preview.hijriLabel,
                          color = colors.accentGold,
                          fontSize = 9.sp,
                          lineHeight = 14.sp,
                          textAlign = TextAlign.Center,
                          maxLines = 2,
                          overflow = TextOverflow.Ellipsis
                      )
                  }
                  HorizontalDivider(
                      color = colors.borderSoft,
                      modifier = Modifier.padding(vertical = 6.dp)
                  )
                  preview.times.forEach { (id, time) ->
                      Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                          Text(
                              text = strings.lookup("prayer_$id") ?: id,
                              color = colors.textMuted,
                              fontSize = 9.sp,
                              maxLines = 1,
                              modifier = Modifier.weight(1f)
                          )
                          Text(
                              text = time,
                              color = colors.textWhite,
                              fontSize = 9.sp,
                              maxLines = 1
                          )
                      }
                  }
              }
          }
      }
  }
}

private data class DayPreviewUi(
  val label: String,
  val hijriLabel: String,
  /** `prayerId to formatted time`, in canonical order. */
  val times: List<Pair<String, String>>
)

// ============================================================
// 16 â€” TODAY'S PRAYER PROGRESS
// ============================================================

@Composable
private fun TodayProgressCard(onNavigate: (String) -> Unit) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  val prayerStateVersion = AppState.version(StorageKeys.PRAYER_STATE_VERSION)
  val revision = PreferencesHelper.revision

  val state by produceState<PrayerCardUi?>(
      initialValue = null,
      "$prayerStateVersion|$revision|${strings.languageTag}"
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              val labels = strings.array("days_of_week_short")
              val progress = ProgressHelper.getPrayerProgress(labels)
              val month = ProgressHelper.getMonthProgress()
              PrayerCardUi(
                  completed = progress.todayCompleted,
                  total = progress.todayTotal,
                  streak = progress.currentStreak,
                  perfectDays = month.perfectDays,
                  dots = listOf(
                      "fajr" to progress.todayFajr,
                      "dhuhr" to progress.todayDhuhr,
                      "asr" to progress.todayAsr,
                      "maghrib" to progress.todayMaghrib,
                      "isha" to progress.todayIsha
                  )
              )
          }
      }.getOrNull()
  }

  val progress = state ?: return
  val percent = if (progress.total > 0) {
      progress.completed * 100 / progress.total
  } else {
      0
  }

  DashboardCard {
      Row(
          Modifier.fillMaxWidth().padding(bottom = 12.dp),
          verticalAlignment = Alignment.CenterVertically
      ) {
          Icon(
              painter = painterResource(R.drawable.ic_daily_prayers),
              contentDescription = null,
              tint = colors.accentGold,
              modifier = Modifier.size(16.dp)
          )
          Spacer(Modifier.width(8.dp))
          Text(
              text = strings.t("home_today_progress"),
              color = colors.textMuted,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 1.5.sp,
              modifier = Modifier.weight(1f)
          )
          HeaderLink(strings.t("view_all")) { onNavigate("prayer-progress") }
      }

      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
              Row(verticalAlignment = Alignment.Bottom) {
                  Text(
                      text = "${progress.completed}",
                      color = if (progress.completed == progress.total) {
                          colors.accentGoldLight
                      } else {
                          colors.textWhite
                      },
                      fontSize = 48.sp,
                      fontWeight = FontWeight.Bold
                  )
                  Text(
                      text = " / ${progress.total}",
                      color = colors.textMuted,
                      fontSize = 20.sp,
                      modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                  )
              }
              Text(
                  text = strings.t("home_prayers_completed"),
                  color = colors.textMuted,
                  fontSize = 12.sp
              )
          }
          ProgressRing(percent = percent, caption = "$percent%")
      }

      Row(
          Modifier.fillMaxWidth().padding(top = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
          progress.dots.forEach { (id, done) ->
              Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                  Box(
                      Modifier
                          .size(20.dp)
                          .clip(CircleShape)
                          .background(if (done) colors.accentGold else Color.Transparent)
                          .border(
                              width = 2.dp,
                              color = if (done) colors.accentGold else colors.borderStrong,
                              shape = CircleShape
                          )
                  )
                  Text(
                      text = strings.lookup("prayer_$id") ?: id,
                      color = if (done) colors.accentGold else colors.textMuted,
                      fontSize = 9.sp,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.padding(top = 6.dp)
                  )
              }
          }
      }
  }
}

private data class PrayerCardUi(
  val completed: Int,
  val total: Int,
  val streak: Int,
  val perfectDays: Int,
  /** `prayerId to checked`, in canonical order. */
  val dots: List<Pair<String, Boolean>>
)

@Composable
private fun StatCell(
  modifier: Modifier = Modifier,
  value: String,
  label: String,
  highlight: Boolean
) {
  val colors = LocalThemeColors.current
  Column(modifier) {
      Text(
          text = value,
          color = if (highlight) colors.accentGold else colors.textWhite,
          fontSize = 18.sp,
          fontWeight = FontWeight.Bold
      )
      Text(
          text = label,
          color = colors.textMuted,
          fontSize = 10.sp,
          modifier = Modifier.padding(top = 2.dp),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
      )
  }
}

// ============================================================
// 17 â€” TODAY'S TASBIH
// ============================================================

@Composable
private fun TasbihCard(onNavigate: (String) -> Unit) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  val tasbihVersion = AppState.version(StorageKeys.TASBIH_STATE_VERSION)
  val revision = PreferencesHelper.revision

  val tasbih by produceState<TasbihTodayProgress?>(
      initialValue = null,
      "$tasbihVersion|$revision|${strings.languageTag}"
  ) {
      value = runCatching {
          withContext(Dispatchers.IO) {
              val loaded = TasbihStorage.load(TasbihManager.createDefaults())
              ProgressHelper.getTasbihTodayProgress(loaded.tasbihs)
          }
      }.getOrNull()
  }

  val progress = tasbih ?: return

  DashboardCard {
      Row(
          Modifier.fillMaxWidth().padding(bottom = 12.dp),
          verticalAlignment = Alignment.CenterVertically
      ) {
          Icon(
              painter = painterResource(R.drawable.ic_nav_tasbih),
              contentDescription = null,
              tint = colors.accentGold,
              modifier = Modifier.size(16.dp)
          )
          Spacer(Modifier.width(8.dp))
          Text(
              text = strings.t("home_tasbih"),
              color = colors.textMuted,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 1.5.sp,
              modifier = Modifier.weight(1f)
          )
          HeaderLink(strings.t("view_all")) { onNavigate("tasbih-progress") }
      }

      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
              Row(verticalAlignment = Alignment.Bottom) {
                  Text(
                      text = "${progress.dhikrsCompleted}",
                      color = if (progress.percent >= 100) {
                          colors.accentGoldLight
                      } else {
                          colors.textWhite
                      },
                      fontSize = 40.sp,
                      fontWeight = FontWeight.Bold
                  )
                  Text(
                      text = " / ${progress.dhikrsTotal}",
                      color = colors.textMuted,
                      fontSize = 18.sp,
                      modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                  )
              }
              Text(
                  text = strings.t("details_tasbih_summary_dhikrs"),
                  color = colors.textMuted,
                  fontSize = 12.sp
              )
          }
          ProgressRing(percent = progress.percent, caption = "${progress.percent}%")
      }

      Spacer(Modifier.height(16.dp))
      Box(
          Modifier
              .fillMaxWidth()
              .height(6.dp)
              .clip(RoundedCornerShape(3.dp))
              .background(colors.tintMedium)
      ) {
          Box(
              Modifier
                  .fillMaxWidth((progress.percent / 100f).coerceIn(0f, 1f))
                  .height(6.dp)
                  .clip(RoundedCornerShape(3.dp))
                  .background(colors.accentGold)
          )
      }

      Row(
          Modifier.fillMaxWidth().padding(top = 14.dp),
          verticalAlignment = Alignment.CenterVertically
      ) {
          StatCell(
              modifier = Modifier.weight(1f),
              value = "${progress.totalTasbihs}",
              label = strings.t("details_tasbih_summary_tasbihs"),
              highlight = false
          )
          Box(Modifier.width(1.dp).height(32.dp).background(colors.borderSoft))
          StatCell(
              modifier = Modifier.weight(1f).padding(start = 16.dp),
              value = "${progress.lifetimeCount}",
              label = strings.t("details_tasbih_summary_lifetime"),
              highlight = true
          )
      }
  }
}

// ============================================================
// SHARED PIECES
// ============================================================

/**
 * The outcome of one card's load, so a card can tell "still waiting" apart from
 * "loaded and empty" and always render something.
 *
 * A dashboard section that vanishes on a slow first launch reads as a missing
 * feature, so every loader resolves to one of these three states and each state
 * has visible chrome (see [EmptyCard]).
 */
private sealed interface CardResult<out T> {
  /** The loader has not finished yet, or is waiting on database extraction. */
  data object Pending : CardResult<Nothing>

  /** The loader threw; the card shows its empty state instead of vanishing. */
  data object Unavailable : CardResult<Nothing>

  /** The loader finished and produced a value (which may itself be empty). */
  data class Ready<T>(val value: T) : CardResult<T>
}

/**
 * A compact placeholder for a card with nothing to show yet.
 *
 * It uses the same [DashboardCard] chrome as a populated card, keeps the
 * section title, states why it is empty, and â€” when the card has a destination â€”
 * offers a link so the screen stays reachable even when its data does not load.
 */
@Composable
private fun EmptyCard(
  titleKey: String,
  messageKey: String,
  iconRes: Int? = null,
  onNavigate: ((String) -> Unit)? = null,
  navigateTo: String = "",
  linkKey: String = "view_all"
) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current

  DashboardCard {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          if (iconRes != null) {
              Icon(
                  painter = painterResource(iconRes),
                  contentDescription = null,
                  tint = colors.accentGold,
                  modifier = Modifier.size(16.dp)
              )
              Spacer(Modifier.width(8.dp))
          }
          Text(
              text = strings.t(titleKey),
              color = colors.textMuted,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = 1.2.sp,
              modifier = Modifier.weight(1f)
          )
          if (onNavigate != null) {
              HeaderLink(strings.t(linkKey)) { onNavigate(navigateTo) }
          }
      }
      Text(
          text = strings.t(messageKey),
          color = colors.textMuted,
          fontSize = 12.sp,
          lineHeight = 17.sp,
          modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
      )
  }
}

/** The rounded card shell every section uses (`cardDark` + 1 dp hairline). */
@Composable
private fun DashboardCard(
  accentBorder: Boolean = false,
  content: @Composable ColumnScope.() -> Unit
) {
  val colors = LocalThemeColors.current
  Column(
      Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(Theme.radiusLarge.dp))
          .background(colors.cardDark)
          .border(
              width = if (accentBorder) 2.dp else 1.dp,
              color = if (accentBorder) colors.accentGold else colors.borderSoft,
              shape = RoundedCornerShape(Theme.radiusLarge.dp)
          )
          .padding(16.dp),
      content = content
  )
  Spacer(Modifier.height(14.dp))
}

@Composable
private fun HeaderLink(label: String, onClick: () -> Unit) {
  val colors = LocalThemeColors.current
  Row(
      Modifier
          .clip(RoundedCornerShape(8.dp))
          .clickable(onClick = onClick)
          .padding(horizontal = 6.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically
  ) {
      Text(
          text = label,
          color = colors.accentGold,
          fontSize = 11.sp,
          fontWeight = FontWeight.Medium
      )
      Spacer(Modifier.width(2.dp))
      ChevronIcon(12)
  }
}

@Composable
private fun ChevronIcon(sizeDp: Int) {
  val colors = LocalThemeColors.current
  val strings = LocalStrings.current
  Icon(
      painter = painterResource(R.drawable.ic_chevron_right),
      contentDescription = null,
      tint = colors.accentGold,
      modifier = Modifier
          .size(sizeDp.dp)
          .then(if (strings.isRtl) Modifier.rotate(180f) else Modifier)
  )
}

/** Circular progress; the Compose equivalent of the source's dashed `Circle`. */
@Composable
private fun ProgressRing(percent: Int, caption: String, diameter: Dp = 64.dp) {
  val colors = LocalThemeColors.current
  val safe = percent.coerceIn(0, 100)

  Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
      Canvas(Modifier.fillMaxSize()) {
          val strokeWidth = 6.dp.toPx()
          val inset = strokeWidth / 2f
          val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)

          drawArc(
              color = colors.tintMedium,
              startAngle = -90f,
              sweepAngle = 360f,
              useCenter = false,
              topLeft = Offset(inset, inset),
              size = arcSize,
              style = Stroke(width = strokeWidth)
          )
          if (safe > 0) {
              drawArc(
                  color = colors.accentGold,
                  startAngle = -90f,
                  sweepAngle = 360f * safe / 100f,
                  useCenter = false,
                  topLeft = Offset(inset, inset),
                  size = arcSize,
                  style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
              )
          }
      }
      Text(
          text = caption,
          color = colors.textWhite,
          fontSize = 13.sp,
          fontWeight = FontWeight.Bold
      )
  }
}

// ============================================================
// HELPERS
// ============================================================

/** The localized `hijri_months` array, falling back to the English names. */
private fun hijriMonthNames(strings: Strings): List<String> =
  strings.array("hijri_months").takeIf { it.size == 12 } ?: HIJRI_MONTH_NAMES

/**
 * A translation that exists, or `null` when [Strings.t] echoed the key back.
 *
 * `L.get` returns the key itself for a missing entry, so rendering it directly
 * would print a resource identifier on screen; every dynamic key lookup in this
 * file goes through here, which is also how a `prayer_*` / `occasion_*` /
 * `grade_*` / `recur_*` key is guarded.
 */
private fun Strings.lookup(key: String): String? =
  t(key).takeIf { it.isNotEmpty() && it != key }

/** `prayer_fajr` â€¦ `prayer_isha`, falling back to the model's own name. */
private fun prayerLabel(prayer: PrayerModel, strings: Strings): String =
  strings.lookup("prayer_${prayer.id}") ?: prayer.name

/** `grade_sahih` â€¦ with the source's uppercase fallback for unknown grades. */
private fun authenticityLabel(authenticity: String, strings: Strings): String? {
  if (authenticity.isBlank()) return null
  val key = "grade_${authenticity.lowercase(Locale.US)}"
  return strings.lookup(key) ?: authenticity.uppercase(Locale.US)
}

/**
 * "Today!" / "Tomorrow" / "N days", with the Arabic dual form for two days â€”
 * the source's `formatEventDaysUntil` / `countdownShortLabel` rule.
 */
private fun daysLabel(days: Int, strings: Strings): String = when {
  days <= 0 -> strings.t("home_event_today")
  days == 1 -> strings.t("home_event_tomorrow")
  days == 2 && strings.languageTag == "ar" -> strings.t("home_days_dual")
  else -> "$days ${strings.t("home_days")}"
}

private fun nowInMinutes(): Int {
  val now = LocalTime.now()
  return now.hour * 60 + now.minute
}

private fun normalizeMinutes(minutes: Int): Int = ((minutes % (24 * 60)) + 24 * 60) % (24 * 60)

/**
 * Minutes since midnight from a prayer time string.
 *
 * Accepts both the stored 12-hour form (`5:23 AM`) and the 24-hour form the
 * clock-format preference can render (`17:23`), and rejects the `--:--`
 * placeholder. `prayer.PrayerManager.timeToMinutes` is deliberately not used
 * here: it only accepts the 12-hour form, so with the 24-hour preference set it
 * reports every prayer as minute 0.
 */
private fun minutesFromTime(time: String?): Int? {
  if (time.isNullOrBlank()) return null
  val trimmed = time.trim()
  if (trimmed == "--:--") return null

  val parts = trimmed.split(" ")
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

/** Epoch milliseconds of `minutes` past local midnight today. */
private fun todayEpochMsAt(minutes: Int): Long =
  LocalDate.now()
      .atStartOfDay(ZoneId.systemDefault())
      .toInstant()
      .toEpochMilli() + minutes * 60_000L

/** The next prayer as `prayer to epoch`, rolling into tomorrow's Fajr. */
private fun nextPrayerOf(day: PrayerDay, nowMs: Long): Pair<PrayerModel, Long>? {
  val rows = day.prayers.mapNotNull { prayer ->
      minutesFromTime(prayer.time)?.let { it to prayer }
  }
  if (rows.isEmpty()) return null

  for ((minutes, prayer) in rows) {
      val epoch = todayEpochMsAt(minutes)
      if (nowMs <= epoch) return prayer to epoch
  }

  // After Isha: tomorrow's Fajr is the next event on the timeline.
  val (minutes, prayer) = rows.first()
  return prayer to todayEpochMsAt(minutes) + 24L * 60L * 60L * 1000L
}

/** `mm:ss`, or `h:mm:ss` once the remaining time passes an hour. */
private fun formatCountdown(remainingMs: Long): String {
  val totalSeconds = (remainingMs / 1000L).coerceAtLeast(0L)
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  return if (hours > 0L) {
      String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
  } else {
      String.format(Locale.US, "%02d:%02d", minutes, seconds)
  }
}

private data class CurrentNextPrayer(
  val current: PrayerModel,
  val next: PrayerModel,
  val nextMinutes: Int
)

private fun findCurrentAndNextPrayer(
  day: PrayerDay,
  nowMinutes: Int
): CurrentNextPrayer? {
  val rows = day.prayers.mapNotNull { prayer ->
      minutesFromTime(prayer.time)?.let { minutes ->
          prayer to minutes
      }
  }

  if (rows.isEmpty()) {
      return null
  }

  val nextIndex = rows.indexOfFirst { (_, minutes) ->
      minutes > nowMinutes
  }

  return when {
      nextIndex < 0 -> {
          CurrentNextPrayer(
              current = rows.last().first,
              next = rows.first().first,
              nextMinutes = rows.first().second + 24 * 60
          )
      }

      nextIndex == 0 -> {
          CurrentNextPrayer(
              current = rows.last().first,
              next = rows.first().first,
              nextMinutes = rows.first().second
          )
      }

      else -> {
          CurrentNextPrayer(
              current = rows[nextIndex - 1].first,
              next = rows[nextIndex].first,
              nextMinutes = rows[nextIndex].second
          )
      }
  }
}

private fun formatHeaderCountdown(
  remainingMs: Long
): String {
  val totalSeconds =
      (remainingMs / 1_000L).coerceAtLeast(0L)

  val hours =
      totalSeconds / 3_600L

  val minutes =
      (totalSeconds % 3_600L) / 60L

  val seconds =
      totalSeconds % 60L

  return String.format(
      Locale.US,
      "%02d:%02d:%02d",
      hours,
      minutes,
      seconds
  )
}

private fun methodShortLabel(
  method: CalculationMethod,
  translate: (String) -> String
): String =
  SettingsHelper.getCalcMethodShortLabel(method, translate)

private fun asrShortLabel(
  rule: AsrShadowRule,
  translate: (String) -> String
): String =
  SettingsHelper.getAsrRuleShortLabel(rule, translate)

private fun sourceShortLabel(
  source: CalculationSource,
  translate: (String) -> String
): String =
  SettingsHelper.getCalcSourceShortLabel(source, translate)
