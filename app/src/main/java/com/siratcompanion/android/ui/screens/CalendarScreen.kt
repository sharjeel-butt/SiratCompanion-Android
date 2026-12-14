package com.siratcompanion.android.ui.screens
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.siratcompanion.android.hijricalendar.CustomEventCalendarSync
import com.siratcompanion.android.i18n.Strings
import com.siratcompanion.android.ui.theme.ThemeColors
import com.siratcompanion.android.hijricalendar.HijriDate
import androidx.compose.material3.LocalTextStyle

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.HijriCalendarPdfEvent
import com.siratcompanion.android.core.HijriCalendarPdfModel
import com.siratcompanion.android.core.HijriCalendarPdfDay
import com.siratcompanion.android.core.PdfExportHelper
import com.siratcompanion.android.hijricalendar.CalendarDay
import com.siratcompanion.android.hijricalendar.CustomEvent
import com.siratcompanion.android.hijricalendar.CustomEventNotifier
import com.siratcompanion.android.hijricalendar.CustomEventStorage
import com.siratcompanion.android.hijricalendar.RecurrenceType
import com.siratcompanion.android.hijricalendar.HIJRI_MONTH_NAMES
import com.siratcompanion.android.hijricalendar.HijriCalendarHelper
import com.siratcompanion.android.hijricalendar.HijriEngineResolver
import com.siratcompanion.android.hijricalendar.ObservedMonthStart
import com.siratcompanion.android.hijricalendar.ObservedMonthStartStorage
import com.siratcompanion.android.hijricalendar.HijriObservationRefresh
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.ui.theme.LocalThemeColors
import java.time.LocalDate
import kotlinx.coroutines.launch

/**
 * Hijri calendar, ported from `pages/HijriCalendarPage.ets`.
 *
 * Both engines are reachable through [HijriEngineResolver]; the month grid, the
 * leading/trailing padding and the Friday marking all come from
 * [HijriCalendarHelper], so this file is presentation only — the same split the
 * HarmonyOS page keeps.
 */
@Composable
fun CalendarScreen(
    modifier: Modifier = Modifier,
    targetGregorianDate: LocalDate? = null,
    onTargetConsumed: () -> Unit = {}
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val language = strings.languageTag
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingPdf by remember { mutableStateOf<HijriCalendarPdfModel?>(null) }
    var isExportingPdf by remember { mutableStateOf(false) }
    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val model = pendingPdf
        if (uri != null && model != null) {
            runCatching {
                PdfExportHelper.writeHijriCalendar(context.contentResolver, uri, model)
            }.onFailure {
                AppLogger.warn("CalendarScreen", "Hijri calendar PDF write failed: ${it.message}")
            }
        }
        pendingPdf = null
        isExportingPdf = false
    }
    val offset = AppState.hijriOffset
    var pendingCalendarEvent by remember { mutableStateOf<CustomEvent?>(null) }
    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val pending = pendingCalendarEvent
        pendingCalendarEvent = null
        if (pending != null && grants[Manifest.permission.WRITE_CALENDAR] == true) {
            scope.launch { CustomEventCalendarSync.sync(context, pending, offset) }
        }
    }
    var customEvents by remember { mutableStateOf<List<CustomEvent>>(emptyList()) }
    var showEventSheet by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<CustomEvent?>(null) }
    var observations by remember { mutableStateOf(ObservedMonthStartStorage.load()) }
    var showObservationSheet by remember { mutableStateOf(false) }
    var editingObservation by remember { mutableStateOf<ObservedMonthStart?>(null) }
    var observationVersion by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { customEvents = CustomEventStorage.load() }

    val monthNames = remember(language) {
        strings.array("hijri_months").takeIf { it.size == 12 } ?: HIJRI_MONTH_NAMES
    }
    val dayShort = remember(language) {
        strings.array("days_of_week_short").takeIf { it.size == 7 }
            ?: listOf("S", "M", "T", "W", "T", "F", "S")
    }

    val today = remember { LocalDate.now() }
    val anchorHijri = remember(offset, today) {
        HijriCalendarHelper.getHijriDate(today, offset)
    }

    // The visible month is independent of "today": navigating must not move the
    // highlighted day, exactly as the ArkTS page behaves.
    var year by remember(anchorHijri.year) { mutableIntStateOf(anchorHijri.year) }
    var month by remember(anchorHijri.month) { mutableIntStateOf(anchorHijri.month) }
    var selected by remember(anchorHijri) { mutableStateOf<CalendarDay?>(null) }
    // Resolve the Home card's Gregorian occurrence using the calendar's active
    // Hijri engine and offset, then switch to that Hijri month.
    LaunchedEffect(targetGregorianDate, offset) {
        val target = targetGregorianDate ?: return@LaunchedEffect
        val hijri = HijriCalendarHelper.getHijriDate(target, offset)
        year = hijri.year
        month = hijri.month
        selected = null
    }
    val days = remember(year, month, offset, today, observationVersion) {
        HijriCalendarHelper.buildMonthDays(year, month, offset, today)
    }
    val weeks = remember(days) { HijriCalendarHelper.buildPaddedWeeks(days) }
    // Selection must happen after the target month has rebuilt. Consume the
    // request only after the exact day exists, preventing premature clearing.
    LaunchedEffect(targetGregorianDate, days) {
        val target = targetGregorianDate ?: return@LaunchedEffect
        val targetDay = days.firstOrNull { it.gregorianDate == target }
        if (targetDay != null) {
            selected = targetDay
            onTargetConsumed()
        }
    }
    Box(modifier.fillMaxSize().background(colors.primaryGreen)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
        // Hijri offset remains synchronized with Settings, as on HarmonyOS.
        // ---- Month navigation ----
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(colors.tintSoft).border(1.dp, colors.borderSoft, CircleShape),
                onClick = {
                val prev = HijriCalendarHelper.shiftMonth(year, month, -1)
                year = prev.year; month = prev.month; selected = null
            }) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = strings.t("back"),
                    tint = colors.accentGold,
                    modifier = Modifier.size(16.dp).rotate(if (strings.isRtl) 0f else 180f)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = monthNames.getOrElse(month - 1) { "" },
                    color = colors.textWhite,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$year ${strings.t("hijri_year_suffix")}", color = colors.accentGold, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("  ·  ", color = colors.textMuted, fontSize = 11.sp)
                    Text(HijriEngineResolver.current().type.value, color = colors.accentGold, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
                val span = remember(days) { HijriCalendarHelper.formatGregorianSpan(days, language) }
                Text(span, color = colors.textMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconButton(
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(colors.tintSoft).border(1.dp, colors.borderSoft, CircleShape),
                    onClick = {
                        val next = HijriCalendarHelper.shiftMonth(year, month, 1)
                        year = next.year; month = next.month; selected = null
                    }
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = strings.t("next_prayer"),
                        tint = colors.accentGold,
                        modifier = Modifier.size(16.dp).rotate(if (strings.isRtl) 180f else 0f)
                    )
                }
                IconButton(
                    enabled = !isExportingPdf && days.isNotEmpty(),
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(colors.cardDark)
                        .border(1.dp, colors.borderSoft, CircleShape)
                        .testTag("hijri_calendar_export_pdf"),
                    onClick = {
                        val monthTitle = monthNames.getOrElse(month - 1) { month.toString() }
                        val span = HijriCalendarHelper.formatGregorianSpan(days, language)
                        val importantEvents = days.flatMap { day ->
                            day.events.map { key ->
                                HijriCalendarPdfEvent(
                                    day = day.hijri.day,
                                    title = strings.t("event_$key")
                                )
                            }
                        }.distinctBy { it.day to it.title }
                        pendingPdf = HijriCalendarPdfModel(
                            title = "$monthTitle $year ${strings.t("hijri_year_suffix")}",
                            subtitle = "$span · ${HijriEngineResolver.current().type.value}",
                            generatedBy = strings.t("generated_by"),
                            weekdayHeaders = dayShort,
                            days = days.map { day ->
                                HijriCalendarPdfDay(
                                    hijriDay = day.hijri.day,
                                    gregorianDay = day.gregorianDate.dayOfMonth,
                                    weekdayIndex = day.gregorianDate.dayOfWeek.value % 7,
                                    eventKeys = day.events
                                )
                            },
                            events = importantEvents,
                            importantEventsTitle = strings.t("important_dates"),
                            noEventsText = strings.t("no_events_this_month"),
                            isRtl = strings.isRtl
                        )
                        isExportingPdf = true
                        pdfLauncher.launch("Hijri_Calendar_${year}_${month}.pdf")
                    }
                ) {
                    Text(
                        if (isExportingPdf) "…" else "PDF",
                        color = colors.accentGold,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        CalendarCard(
            weeks = weeks,
            dayShort = dayShort,
            selected = selected,
            customEvents = customEvents,
            onSelect = { selected = it }
        )

        Spacer(Modifier.height(12.dp))

        ObservedMonthStartsCard(
            items = observations.filter { it.hijriYear == year },
            onAdd = {
                editingObservation = null
                showObservationSheet = true
            },
            onEdit = { observation ->
                editingObservation = observation
                showObservationSheet = true
            },
            onDelete = { observation ->
                ObservedMonthStartStorage.delete(
                    observation.hijriYear,
                    observation.hijriMonth
                )
                observations = ObservedMonthStartStorage.load()
                observationVersion++
                HijriObservationRefresh.refresh(context)
            }
        )


        MonthEventsCard(
            events = remember(month, language) {
                HijriCalendarHelper.eventsInMonth(month)
                    .map { it.day to strings.t("event_${it.key}") }
            }
        )

        CustomEventsCard(
            events = customEvents.filter { eventMatchesMonth(it, year, month) },
            onEdit = { editingEvent = it; showEventSheet = true },
            onDelete = { event ->
                scope.launch {
                    customEvents = customEvents.filterNot { it.id == event.id }
                    CustomEventStorage.save(customEvents)
                    CustomEventNotifier.cancel(context, event.id)
                    CustomEventCalendarSync.remove(context, event.id)
                    CustomEventNotifier.rescheduleAllAsync(context)
                }
            }
        )
        Spacer(Modifier.height(104.dp))
        }
        FloatingActionButton(
            onClick = { editingEvent = null; showEventSheet = true },
            modifier = Modifier
                .align(if (strings.isRtl) Alignment.BottomStart else Alignment.BottomEnd)
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .size(56.dp),
            shape = CircleShape,
            containerColor = colors.accentGold,
            contentColor = colors.textOnAccent
        ) { Text("+", fontSize = 30.sp, fontWeight = FontWeight.Medium) }
        if (showObservationSheet) { ObservationSheet(editingObservation, onDismiss={showObservationSheet=false;editingObservation=null}, onSaved={observations=ObservedMonthStartStorage.load();observationVersion++;showObservationSheet=false;editingObservation=null}) }
          if (showEventSheet) {
            CustomEventSheet(
                existing = editingEvent,
                offset = offset,
                onDismiss = { showEventSheet = false; editingEvent = null },
                onSave = { event ->
                    scope.launch {
                        customEvents = if (editingEvent == null) customEvents + event else customEvents.map { if (it.id == event.id) event else it }
                        CustomEventStorage.save(customEvents)
                        CustomEventNotifier.rescheduleAllAsync(context)
                        if (!event.notificationEnabled) {
                            CustomEventCalendarSync.remove(context, event.id)
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
                            CustomEventCalendarSync.sync(context, event, offset)
                        } else {
                            pendingCalendarEvent = event
                            calendarPermissionLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                        }
                        showEventSheet = false
                        editingEvent = null
                    }
                }
            )
        }

    }
}

@Composable
private fun CalendarCard(
    weeks: List<List<CalendarDay?>>,
    dayShort: List<String>,
    selected: CalendarDay?,
    customEvents: List<CustomEvent>,
    onSelect: (CalendarDay) -> Unit
) {
    val colors = LocalThemeColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, RoundedCornerShape(16.dp))
            .padding(8.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            dayShort.forEachIndexed { index, label ->
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    color = if (index == 5) colors.accentGold else colors.textMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        weeks.forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    Box(Modifier.weight(1f).height(56.dp).padding(horizontal = 2.dp, vertical = 2.dp)) {
                        if (day != null) {
                            DayCell(
                                day = day,
                                isSelected = selected?.gregorianDate == day.gregorianDate,
                                hasCustomEvent = customEvents.any { eventMatchesDay(it, day) }
                            ) {
                                onSelect(day)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(day: CalendarDay, isSelected: Boolean, hasCustomEvent: Boolean, onClick: () -> Unit) {
    val colors = LocalThemeColors.current
    val isToday = day.isToday
    val background = when {
        isSelected -> colors.accentGold
        isToday -> colors.accentGold
        else -> Color.Transparent
    }
    val textColor = when {
        isSelected -> colors.textOnAccent
        isToday -> colors.textOnAccent
        day.isFriday -> colors.statusExpress
        else -> colors.textWhite
    }
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${day.hijri.day}",
                color = textColor,
                fontSize = 17.sp,
                fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal
            )
            Text(
                text = "${day.gregorianDate.dayOfMonth}",
                color = if (isSelected) colors.textOnAccent else colors.textMuted,
                fontSize = 10.sp
            )
        }
        if (day.events.isNotEmpty() || hasCustomEvent) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) colors.textOnAccent else colors.accentGoldLight)
            )
        }
    }
}

@Composable
private fun MonthEventsCard(events: List<Pair<Int, String>>) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.tab_calendar), contentDescription = null, tint = colors.accentGold, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(strings.t("important_dates"), color = colors.accentGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        if (events.isEmpty()) {
            Text(strings.t("no_events_this_month"), Modifier.fillMaxWidth().padding(vertical = 12.dp), color = colors.textMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
        } else {
            events.forEachIndexed { index, event ->
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(colors.tintSoft), contentAlignment = Alignment.Center) {
                        Text(event.first.toString(), color = colors.accentGold, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(event.second, color = colors.textWhite, fontSize = 13.sp, modifier = Modifier.weight(1f))
                }
                if (index < events.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(colors.borderSoft))
            }
        }
    }
}


private fun eventMatchesMonth(event: CustomEvent, year: Int, month: Int): Boolean = when (event.recurrence ?: RecurrenceType.NONE) {
    RecurrenceType.NONE -> event.hijriYear == year && event.hijriMonth == month
    RecurrenceType.YEARLY -> event.hijriMonth == month
    RecurrenceType.MONTHLY, RecurrenceType.WEEKLY -> true
}

private fun eventMatchesDay(event: CustomEvent, day: CalendarDay): Boolean = when (event.recurrence ?: RecurrenceType.NONE) {
    RecurrenceType.NONE -> event.hijriYear == day.hijri.year && event.hijriMonth == day.hijri.month && event.hijriDay == day.hijri.day
    RecurrenceType.YEARLY -> event.hijriMonth == day.hijri.month && event.hijriDay == day.hijri.day
    RecurrenceType.MONTHLY -> event.hijriDay == day.hijri.day
    RecurrenceType.WEEKLY -> event.gregorianDayOfWeek == day.gregorianDate.dayOfWeek.value % 7
}

@Composable
private fun CustomEventsCard(events: List<CustomEvent>, onEdit: (CustomEvent) -> Unit, onDelete: (CustomEvent) -> Unit) {
    if (events.isEmpty()) return
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(16.dp)).background(colors.cardDark).border(1.dp, colors.borderSoft, RoundedCornerShape(16.dp)).padding(14.dp)) {
        Text(strings.t("custom_events"), color = colors.accentGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        events.forEach { event ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(event.hijriDay.toString(), color = colors.accentGold, fontWeight = FontWeight.Bold, modifier = Modifier.width(34.dp), textAlign = TextAlign.Center)
                Text(event.title, color = colors.textWhite, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { onEdit(event) }) { Text(strings.t("edit"), color = colors.accentGold) }
                TextButton(onClick = { onDelete(event) }) { Text(strings.t("delete"), color = colors.statusExpress) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomEventSheet(existing: CustomEvent?, offset: Int, onDismiss: () -> Unit, onSave: (CustomEvent) -> Unit) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val today = LocalDate.now()
    val initialHijri = HijriCalendarHelper.getHijriDate(today, offset)
    val editGregorian = existing?.let {
        HijriCalendarHelper.findGregorianForHijri(
            it.hijriYear.takeIf { y -> y > 0 } ?: initialHijri.year,
            it.hijriMonth,
            it.hijriDay,
            offset,
            today
        )
    } ?: today

    var title by remember(existing) { mutableStateOf(existing?.title.orEmpty()) }
    var dateType by remember(existing) { mutableStateOf(existing?.inputType ?: "hijri") }
    var hijriDay by remember(existing) { mutableStateOf((existing?.hijriDay ?: initialHijri.day).toString()) }
    var hijriMonth by remember(existing) { mutableStateOf((existing?.hijriMonth ?: initialHijri.month).toString()) }
    var hijriYear by remember(existing) { mutableStateOf(((existing?.hijriYear?.takeIf { it > 0 }) ?: initialHijri.year).toString()) }
    var gregorianDay by remember(existing) { mutableStateOf(editGregorian.dayOfMonth.toString()) }
    var gregorianMonth by remember(existing) { mutableStateOf(editGregorian.monthValue.toString()) }
    var gregorianYear by remember(existing) { mutableStateOf(editGregorian.year.toString()) }
    var notify by remember(existing) { mutableStateOf(existing?.notificationEnabled ?: true) }
    var yearly by remember(existing) { mutableStateOf(existing?.recurrence == RecurrenceType.YEARLY) }
    var invalid by remember(existing) { mutableStateOf(false) }

    fun parsedGregorian(): LocalDate? = runCatching {
        LocalDate.of(gregorianYear.toInt(), gregorianMonth.toInt(), gregorianDay.toInt())
    }.getOrNull()
    val gregorianPreview = parsedGregorian()?.let { HijriCalendarHelper.getHijriDate(it, offset) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.cardDark,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                        .background(colors.tintSoft).border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) { Text("▣", color = colors.accentGold, fontSize = 22.sp) }
                Spacer(Modifier.width(12.dp))
                Text(
                    if (existing == null) strings.t("add_custom_event") else strings.t("edit_custom_event"),
                    color = colors.textWhite, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(colors.tintSoft).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) { Text("×", color = colors.textWhite, fontSize = 28.sp) }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.borderSoft))
            Spacer(Modifier.height(18.dp))

            Text(strings.t("event_title"), color = colors.textMuted, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = title, onValueChange = { title = it; invalid = false },
                placeholder = { Text(strings.t("event_name"), color = colors.textMuted) },
                singleLine = true, shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().background(colors.tintSubtle, RoundedCornerShape(12.dp))
            )
            Spacer(Modifier.height(18.dp))

            Text(strings.t("date_type"), color = colors.textMuted, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.tintSubtle)
                    .border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp)).padding(4.dp)
            ) {
                listOf("hijri" to strings.t("hijri_date"), "gregorian" to strings.t("gregorian_date")).forEach { (type, label) ->
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                            .background(if (dateType == type) colors.accentGold else Color.Transparent)
                            .clickable { dateType = type; invalid = false }.padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, color = if (dateType == type) colors.textOnAccent else colors.textWhite,
                            fontWeight = if (dateType == type) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))

            if (dateType == "hijri") {
                HarmonyDateFields(
                    day = hijriDay, month = hijriMonth, year = hijriYear,
                    onDay = { hijriDay = it.filter(Char::isDigit); invalid = false },
                    onMonth = { hijriMonth = it.filter(Char::isDigit); invalid = false },
                    onYear = { hijriYear = it.filter(Char::isDigit); invalid = false },
                    colors = colors, strings = strings
                )
            } else {
                HarmonyDateFields(
                    day = gregorianDay, month = gregorianMonth, year = gregorianYear,
                    onDay = { gregorianDay = it.filter(Char::isDigit); invalid = false },
                    onMonth = { gregorianMonth = it.filter(Char::isDigit); invalid = false },
                    onYear = { gregorianYear = it.filter(Char::isDigit); invalid = false },
                    colors = colors, strings = strings
                )
                gregorianPreview?.let { preview ->
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.tintSubtle)
                            .border(1.dp, colors.borderSoft, RoundedCornerShape(8.dp)).padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("▣", color = colors.accentGold)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.t("hijri_equivalent"), color = colors.textMuted, fontSize = 11.sp)
                        Spacer(Modifier.weight(1f))
                        Text("${preview.day}/${preview.month}/${preview.year}", color = colors.accentGold, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))

            HarmonyToggleCard("●", strings.t("notify_me"), strings.t("notify_me_desc"), notify, { notify = it }, colors)
            Spacer(Modifier.height(12.dp))
            HarmonyToggleCard("↻", strings.t("remind_yearly"), strings.t("remind_yearly_desc"), yearly, { yearly = it }, colors)

            if (invalid) {
                Spacer(Modifier.height(10.dp))
                Text(strings.t("invalid_event"), color = Color(0xFFE95B5B), fontSize = 12.sp)
            }
            Spacer(Modifier.height(24.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.borderSoft))
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(14.dp))
                        .background(colors.tintSubtle).clickable(onClick = onDismiss), contentAlignment = Alignment.Center
                ) { Text(strings.t("cancel"), color = colors.textWhite, fontSize = 16.sp) }
                Box(
                    Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(14.dp))
                        .background(colors.accentGold).clickable {
                            val h = if (dateType == "gregorian") parsedGregorian()?.let { HijriCalendarHelper.getHijriDate(it, offset) }
                                else runCatching { HijriDate(hijriYear.toInt(), hijriMonth.toInt(), hijriDay.toInt()) }.getOrNull()
                            if (title.isBlank() || h == null || h.day !in 1..30 || h.month !in 1..12 || h.year < 1) {
                                invalid = true
                            } else {
                                onSave(CustomEvent(
                                    id = existing?.id ?: "custom_${System.currentTimeMillis()}",
                                    title = title.trim(), hijriYear = if (yearly) -1 else h.year,
                                    hijriMonth = h.month, hijriDay = h.day, notificationEnabled = notify,
                                    inputType = dateType,
                                    recurrence = if (yearly) RecurrenceType.YEARLY else RecurrenceType.NONE,
                                    gregorianDayOfWeek = if (dateType == "gregorian") parsedGregorian()?.dayOfWeek?.value else null
                                ))
                            }
                        }, contentAlignment = Alignment.Center
                ) { Text(strings.t("save"), color = colors.textOnAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun HarmonyDateFields(
    day: String, month: String, year: String,
    onDay: (String) -> Unit, onMonth: (String) -> Unit, onYear: (String) -> Unit,
    colors: ThemeColors, strings: Strings
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            Triple(strings.t("day"), day, onDay),
            Triple(strings.t("month"), month, onMonth),
            Triple(strings.t("year"), year, onYear)
        ).forEach { (label, value, change) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, color = colors.textMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = value, onValueChange = change, singleLine = true,
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.fillMaxWidth().background(colors.tintSubtle, RoundedCornerShape(11.dp)),
                    textStyle = LocalTextStyle.current.copy(textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
private fun HarmonyToggleCard(
    icon: String, title: String, description: String, checked: Boolean,
    onCheckedChange: (Boolean) -> Unit, colors: ThemeColors
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.tintSubtle)
            .border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(colors.tintSoft), contentAlignment = Alignment.Center) {
            Text(icon, color = if (checked) colors.accentGold else colors.textMuted, fontSize = 18.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.textWhite, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(description, color = colors.textMuted, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
