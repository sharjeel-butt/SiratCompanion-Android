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
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.hijricalendar.CalendarDay
import com.siratcompanion.android.hijricalendar.CustomEvent
import com.siratcompanion.android.hijricalendar.CustomEventNotifier
import com.siratcompanion.android.hijricalendar.CustomEventStorage
import com.siratcompanion.android.hijricalendar.RecurrenceType
import com.siratcompanion.android.hijricalendar.HIJRI_MONTH_NAMES
import com.siratcompanion.android.hijricalendar.HijriCalendarHelper
import com.siratcompanion.android.hijricalendar.HijriEngineResolver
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
    var customEvents by remember { mutableStateOf<List<CustomEvent>>(emptyList()) }
    var showEventSheet by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<CustomEvent?>(null) }
    LaunchedEffect(Unit) { customEvents = CustomEventStorage.load() }

    val monthNames = remember(language) {
        strings.array("hijri_months").takeIf { it.size == 12 } ?: HIJRI_MONTH_NAMES
    }
    val dayShort = remember(language) {
        strings.array("days_of_week_short").takeIf { it.size == 7 }
            ?: listOf("S", "M", "T", "W", "T", "F", "S")
    }

    val offset = AppState.hijriOffset
    val today = remember { LocalDate.now() }
    val anchorHijri = remember(offset, today) {
        HijriCalendarHelper.getHijriDate(today, offset)
    }

    // The visible month is independent of "today": navigating must not move the
    // highlighted day, exactly as the ArkTS page behaves.
    var year by remember(anchorHijri.year) { mutableIntStateOf(anchorHijri.year) }
    var month by remember(anchorHijri.month) { mutableIntStateOf(anchorHijri.month) }
    var selected by remember(anchorHijri) { mutableStateOf<CalendarDay?>(null) }

    val days = remember(year, month, offset, today) {
        HijriCalendarHelper.buildMonthDays(year, month, offset, today)
    }
    val weeks = remember(days) { HijriCalendarHelper.buildPaddedWeeks(days) }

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
            IconButton(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(colors.tintSoft).border(1.dp, colors.borderSoft, CircleShape),
                onClick = {
                val next = HijriCalendarHelper.shiftMonth(year, month, 1)
                year = next.year; month = next.month; selected = null
            }) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = strings.t("next_prayer"),
                    tint = colors.accentGold,
                    modifier = Modifier.size(16.dp).rotate(if (strings.isRtl) 180f else 0f)
                )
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
    val initial = HijriCalendarHelper.getHijriDate(LocalDate.now(), offset)
    var title by remember(existing) { mutableStateOf(existing?.title.orEmpty()) }
    var day by remember(existing) { mutableStateOf((existing?.hijriDay ?: initial.day).toString()) }
    var month by remember(existing) { mutableStateOf((existing?.hijriMonth ?: initial.month).toString()) }
    var year by remember(existing) { mutableStateOf(((existing?.hijriYear?.takeIf { it > 0 }) ?: initial.year).toString()) }
    var notify by remember(existing) { mutableStateOf(existing?.notificationEnabled ?: true) }
    var yearly by remember(existing) { mutableStateOf(existing?.recurrence == RecurrenceType.YEARLY) }
    var invalid by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.cardDark) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(if (existing == null) strings.t("add_custom_event") else strings.t("edit_custom_event"), color = colors.textWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(title, { title = it }, label = { Text(strings.t("event_title")) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(day, { day = it.filter(Char::isDigit) }, label = { Text(strings.t("day")) }, modifier = Modifier.weight(1f))
                OutlinedTextField(month, { month = it.filter(Char::isDigit) }, label = { Text(strings.t("month")) }, modifier = Modifier.weight(1f))
                OutlinedTextField(year, { year = it.filter(Char::isDigit) }, label = { Text(strings.t("year")) }, modifier = Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(strings.t("notify_me"), color = colors.textWhite, modifier = Modifier.weight(1f)); Switch(notify, { notify = it }) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(strings.t("remind_yearly"), color = colors.textWhite, modifier = Modifier.weight(1f)); Switch(yearly, { yearly = it }) }
            if (invalid) Text(strings.t("invalid_date"), color = colors.statusExpress, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(strings.t("cancel")) }
                Button(onClick = {
                    val d = day.toIntOrNull(); val m = month.toIntOrNull(); val y = year.toIntOrNull()
                    if (title.isBlank() || d == null || m == null || y == null || m !in 1..12 || d !in 1..30) invalid = true
                    else onSave(CustomEvent(existing?.id ?: CustomEventStorage.generateId(), title.trim(), if (yearly) -1 else y, m, d, notify, "hijri", if (yearly) RecurrenceType.YEARLY else RecurrenceType.NONE, null))
                }, modifier = Modifier.weight(1f)) { Text(strings.t("save")) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}


