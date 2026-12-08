package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.duas.CompleteDua
import com.siratcompanion.android.duas.DuaService
import com.siratcompanion.android.hijricalendar.HijriCalendarHelper
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.i18n.Strings
import com.siratcompanion.android.ramadan.*
import com.siratcompanion.android.settings.SettingsHelper
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private data class RamadanPageState(
    val info: RamadanInfo?,
    val year: RamadanYearData?,
    val summary: QadaSummary,
    val suhoor: CompleteDua?,
    val iftar: CompleteDua?
)

private data class QadaDayUi(
    val day: Int,
    val date: LocalDate,
    val reason: MissedReason?,
    val madeUp: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RamadanScreen(modifier: Modifier = Modifier, initialSection: String? = null) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val offset = AppState.hijriOffset
    val storageVersion = AppState.version(StorageKeys.RAMADAN_STATE_VERSION)
    var localRevision by remember { mutableIntStateOf(0) }
    var selectedDay by remember { mutableIntStateOf(0) }
    var showMarkSheet by remember { mutableStateOf(false) }
    var showReasonSheet by remember { mutableStateOf(false) }
    var selectedReason by remember { mutableStateOf<MissedReason?>(null) }
    var customReason by remember { mutableStateOf("") }
    var qadaYear by remember { mutableIntStateOf(0) }
    var qadaDays by remember { mutableStateOf<List<QadaDayUi>>(emptyList()) }
    var showQadaSheet by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    var sectionRequestConsumed by remember(initialSection) { mutableStateOf(false) }

    val state by produceState<RamadanPageState?>(
        initialValue = null,
        offset, storageVersion, localRevision, strings.languageTag, PreferencesHelper.revision
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val info = RamadanHelper.getRamadanInfo(offset)
                val store = RamadanStorage.load()
                val year = if (info?.isRamadanNow == true) {
                    RamadanStorage.getOrCreateYear(info.hijriYear, info.totalDays)
                } else null
                val translation = SettingsHelper.getDuaTranslationLang().let {
                    if (it.isBlank() || it == "default") strings.languageTag else it
                }
                val duas = DuaService.loadDuas(context, translation, strings.languageTag)
                RamadanPageState(
                    info = info,
                    year = year,
                    summary = RamadanStorage.computeQadaSummary(store),
                    suhoor = duas.firstOrNull { it.id == "dua_suhoor" },
                    iftar = duas.firstOrNull { it.id == "dua_breaking_the_fast" }
                )
            }.getOrNull()
        }
    }

    fun refresh() { localRevision++ }
    fun saveStatus(status: FastingStatus, reason: MissedReason? = null, custom: String? = null) {
        val info = state?.info ?: return
        val day = selectedDay
        scope.launch {
            withContext(Dispatchers.IO) {
                RamadanStorage.getOrCreateYear(info.hijriYear, info.totalDays)
                RamadanStorage.markDay(info.hijriYear, day, status, reason, custom)
            }
            showMarkSheet = false
            showReasonSheet = false
            selectedReason = null
            customReason = ""
            refresh()
        }
    }
    fun openQadaYear(year: Int) {
        scope.launch {
            val rows = withContext(Dispatchers.IO) {
                val data = RamadanStorage.getYear(year) ?: return@withContext emptyList()
                val dates = HijriCalendarHelper.buildMonthDays(year, 9, offset, LocalDate.now())
                dates.mapNotNull { calendarDay ->
                    val entry = data.days.getOrNull(calendarDay.hijri.day - 1) ?: return@mapNotNull null
                    if (entry.status != FastingStatus.MISSED) return@mapNotNull null
                    QadaDayUi(calendarDay.hijri.day, calendarDay.gregorianDate, entry.reason, entry.madeUp)
                }
            }
            qadaYear = year
            qadaDays = rows
            showQadaSheet = true
        }
    }

    LaunchedEffect(state, initialSection, sectionRequestConsumed) {
        val loaded = state
        if (!sectionRequestConsumed && initialSection == "duas" && loaded != null) {
            val duasIndex = if (loaded.info?.isRamadanNow == true && loaded.year != null) 4 else 2
            listState.animateScrollToItem(duasIndex)
            sectionRequestConsumed = true
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().background(colors.primaryGreen),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val loaded = state
        if (loaded == null) {
            item { RamadanCardShell { Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = colors.accentGold) } } }
            return@LazyColumn
        }
        item {
            FastingSection(
                info = loaded.info,
                year = loaded.year,
                strings = strings,
                onDay = { selectedDay = it; showMarkSheet = true }
            )
        }
        if (loaded.info?.isRamadanNow == true && loaded.year != null) {
            item {
                TaraweehSection(loaded.info, loaded.year) { night ->
                    scope.launch {
                        withContext(Dispatchers.IO) { RamadanStorage.toggleTaraweeh(loaded.info.hijriYear, night) }
                        refresh()
                    }
                }
            }
            item { AboutRamadanSection(loaded.info, strings) }
        }
        item { QadaSection(loaded.info, loaded.summary, strings, ::openQadaYear) }
        item { DuasSection(loaded.suhoor, loaded.iftar) }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showMarkSheet) {
        ModalBottomSheet(onDismissRequest = { showMarkSheet = false }, containerColor = colors.cardDark) {
            SheetTitle(R.drawable.ic_fast, strings.t("fasting_mark_title"), "${strings.t("fasting_day_label")} $selectedDay")
            SheetAction(R.drawable.ic_check, strings.t("fasting_status_fasted"), colors.accentGold) { saveStatus(FastingStatus.FASTED) }
            SheetAction(R.drawable.ic_close, strings.t("fasting_status_missed"), colors.statusExpress) {
                showMarkSheet = false; showReasonSheet = true
            }
            SheetAction(R.drawable.ic_refresh, strings.t("fasting_clear"), colors.textMuted) { saveStatus(FastingStatus.UNMARKED) }
            SheetCancel { showMarkSheet = false }
        }
    }
    if (showReasonSheet) {
        ModalBottomSheet(onDismissRequest = { showReasonSheet = false }, containerColor = colors.cardDark) {
            SheetTitle(R.drawable.ic_edit, strings.t("fasting_reason_title"), "${strings.t("fasting_day_label")} $selectedDay")
            MissedReason.entries.forEach { reason ->
                val selected = selectedReason == reason
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) colors.tintSoft else Color.Transparent)
                        .clickable {
                            selectedReason = reason
                            if (reason != MissedReason.OTHER) saveStatus(FastingStatus.MISSED, reason)
                        }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(22.dp).border(if (selected) 2.dp else 1.dp, if (selected) colors.accentGold else colors.borderStrong, CircleShape), contentAlignment = Alignment.Center) {
                        if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(colors.accentGold))
                    }
                    Text(strings.tr("fasting_reason_${reason.value}", reason.value), color = if (selected) colors.accentGold else colors.textWhite, modifier = Modifier.padding(start = 14.dp))
                }
            }
            if (selectedReason == MissedReason.OTHER) {
                OutlinedTextField(customReason, { customReason = it }, modifier = Modifier.fillMaxWidth().padding(16.dp), singleLine = true)
                Button(onClick = { saveStatus(FastingStatus.MISSED, MissedReason.OTHER, customReason.trim().ifBlank { null }) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), colors = ButtonDefaults.buttonColors(containerColor = colors.accentGold)) { Text(strings.t("save"), color = colors.textOnAccent) }
            }
            SheetCancel { showReasonSheet = false }
        }
    }
    if (showQadaSheet) {
        ModalBottomSheet(onDismissRequest = { showQadaSheet = false }, containerColor = colors.cardDark) {
            SheetTitle(R.drawable.ic_refresh, "${strings.tr("qada_year_sheet_title_prefix", "Ramadan")} $qadaYear ${strings.t("hijri_year_suffix")}", "${qadaDays.count { it.madeUp }} ${strings.tr("qada_of", "of")} ${qadaDays.size} ${strings.tr("qada_made_up_of_total", "made up")}")
            if (qadaDays.isEmpty()) EmptyState(R.drawable.ic_refresh, strings.tr("qada_year_sheet_empty", "No missed fasts recorded."))
            qadaDays.forEach { row ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(10.dp)).background(if (row.madeUp) colors.tintSubtle else Color.Transparent)
                        .clickable(enabled = state?.info?.isRamadanNow != true) {
                            scope.launch {
                                withContext(Dispatchers.IO) { RamadanStorage.toggleDayMadeUp(qadaYear, row.day) }
                                showQadaSheet = false; refresh(); openQadaYear(qadaYear)
                            }
                        }.padding(12.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("${strings.t("fasting_day_label")} ${row.day}", color = colors.textWhite, fontSize = 14.sp)
                        Text(RamadanHelper.formatShort(row.date, strings.languageTag), color = colors.textMuted, fontSize = 11.sp)
                    }
                    Text(if (row.madeUp) strings.t("qada_day_made_up") else strings.tr("qada_day_mark_made_up", "Mark made up"), color = if (row.madeUp) colors.textOnAccent else colors.accentGold, modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(if (row.madeUp) colors.accentGold else colors.tintSoft).padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 11.sp)
                }
            }
            SheetCancel(strings.tr("close", "Close")) { showQadaSheet = false }
        }
    }
}

@Composable
private fun RamadanCardShell(content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalThemeColors.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radiusLarge.dp)).background(colors.cardDark).border(1.dp, colors.borderSoft, RoundedCornerShape(Theme.radiusLarge.dp)).padding(18.dp), content = content)
}

@Composable
private fun SectionHeader(icon: Int, title: String, trailing: String? = null) {
    val colors = LocalThemeColors.current
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, tint = colors.accentGold, modifier = Modifier.size(16.dp))
        Text(title, color = colors.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
        if (trailing != null) Text(trailing, color = colors.accentGold, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun FastingSection(info: RamadanInfo?, year: RamadanYearData?, strings: Strings, onDay: (Int) -> Unit) {
    RamadanCardShell {
        SectionHeader(R.drawable.ic_fast, strings.t("section_fasting"), year?.let { "${RamadanStorage.countFasted(it)} / ${it.totalDays}" })
        if (info?.isRamadanNow != true || year == null) {
            EmptyState(R.drawable.ic_ramadan_moon, strings.tr("ramadan_not_active", "Open this page during Ramadan to track your fasts."))
        } else {
            TrackerGrid(info, year, taraweeh = false, onClick = onDay)
            Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp)) {
                SummaryStat(RamadanStorage.countFasted(year), strings.t("fasting_summary_fasted"), colors().accentGold, Modifier.weight(1f))
                SummaryStat(RamadanStorage.countMissed(year), strings.t("fasting_summary_missed"), colors().statusExpress, Modifier.weight(1f))
                SummaryStat(RamadanStorage.countUnmarked(year), strings.t("fasting_summary_unmarked"), colors().textMuted, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TaraweehSection(info: RamadanInfo, year: RamadanYearData, onNight: (Int) -> Unit) {
    val strings = LocalStrings.current
    RamadanCardShell {
        SectionHeader(R.drawable.ic_taraweeh, strings.t("section_taraweeh"), "${year.taraweehNights.count { it }} / ${year.totalDays}")
        TrackerGrid(info, year, taraweeh = true, onClick = onNight)
    }
}

@Composable
private fun TrackerGrid(info: RamadanInfo, year: RamadanYearData, taraweeh: Boolean, onClick: (Int) -> Unit) {
    val c = colors(); val strings = LocalStrings.current
    val labels = strings.array("days_of_week_short").takeIf { it.size == 7 } ?: listOf("Sun","Mon","Tue","Wed","Thu","Fri","Sat")
    val first = info.fastingStart.dayOfWeek.value % 7
    val padded = List(first) { -1 } + (1..year.totalDays)
    val complete = padded + List((7 - padded.size % 7) % 7) { -1 }
    Row(Modifier.fillMaxWidth()) { labels.forEach { Text(it, color = c.textMuted, fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) } }
    complete.chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            week.forEach { day ->
                if (day < 0) Spacer(Modifier.weight(1f).height(38.dp)) else {
                    val idx = day - 1
                    val enabled = day <= info.currentDayNumber
                    val active = if (taraweeh) year.taraweehNights.getOrNull(idx) == true else year.days.getOrNull(idx)?.status == FastingStatus.FASTED
                    val missed = !taraweeh && year.days.getOrNull(idx)?.status == FastingStatus.MISSED
                    val today = day == info.currentDayNumber
                    Box(Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(8.dp)).background(when { active -> c.accentGold; missed -> c.statusExpress; else -> c.tintSubtle }).border(if (today) 2.dp else if (taraweeh) 1.dp else 0.dp, if (today || active) c.accentGold else c.borderSoft, RoundedCornerShape(8.dp)).clickable(enabled = enabled) { onClick(day) }, contentAlignment = Alignment.Center) {
                        Text("$day", color = if (active || missed) c.textOnAccent else if (today) c.accentGold else c.textMuted, fontSize = 12.sp, fontWeight = if (today || active) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutRamadanSection(info: RamadanInfo, strings: Strings) {
    val c = colors()
    RamadanCardShell {
        Text(strings.tr("ramadan_about_this_month", "ABOUT THIS RAMADAN"), color = c.accentGold, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, modifier = Modifier.padding(bottom = 14.dp))
        SectionHeader(R.drawable.ic_ashra, strings.t("ramadan_ashras"))
        info.ashras.forEach { a ->
            val current = info.currentDayNumber in a.startHijriDay..a.endHijriDay
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (current) c.tintSubtle else Color.Transparent).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(if (current) c.accentGold else c.tintSoft).border(1.dp, c.borderSoft, CircleShape), contentAlignment = Alignment.Center) { Text("${a.number}", color = if (current) c.textOnAccent else c.accentGold, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Row { Text(strings.t(a.nameKey), color = c.textWhite, fontSize = 13.sp, fontWeight = if (current) FontWeight.Bold else FontWeight.Medium); Text("  ·  ${strings.t(a.significanceKey)}", color = c.accentGold, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Text("${RamadanHelper.formatShort(a.startDate, strings.languageTag)} – ${RamadanHelper.formatShort(a.endDate, strings.languageTag)}", color = c.textMuted, fontSize = 10.sp)
                }
            }
        }
        HorizontalDivider(color = c.borderSoft, modifier = Modifier.padding(vertical = 16.dp))
        SectionHeader(R.drawable.ic_star, strings.t("ramadan_laylat_al_qadr"))
        Text(strings.t("ramadan_laylat_al_qadr_desc"), color = c.textMuted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(bottom = 12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            info.laylatAlQadrNights.forEach { n ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (n.isToday) c.accentGold else c.tintSubtle).border(if (n.isToday) 0.dp else 1.dp, c.borderMedium, RoundedCornerShape(10.dp)).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${n.hijriDay}", color = if (n.isToday) c.textOnAccent else if (n.isPast) c.textMuted else c.accentGold, fontSize = 14.sp, fontWeight = if (n.isToday) FontWeight.Bold else FontWeight.Medium)
                    Text(if (n.isToday) strings.tr("ramadan_today", "Today") else RamadanHelper.formatShort(n.gregorianDate, strings.languageTag), color = if (n.isToday) c.textOnAccent else c.textMuted, fontSize = 8.sp)
                }
            }
        }
        info.jummahTulWidah?.let { date ->
            HorizontalDivider(color = c.borderSoft, modifier = Modifier.padding(vertical = 16.dp))
            SectionHeader(R.drawable.ic_nav_mosque, strings.tr("ramadan_jummah_tul_widah", "Jummah tul Widah"), RamadanHelper.formatShort(date, strings.languageTag))
            Text(strings.tr("ramadan_jummah_tul_widah_desc", "The final Friday of Ramadan."), color = c.textMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun QadaSection(info: RamadanInfo?, summary: QadaSummary, strings: Strings, onYear: (Int) -> Unit) {
    val c = colors()
    RamadanCardShell {
        SectionHeader(R.drawable.ic_refresh, strings.t("section_qada"))
        when {
            summary.totalMissed == 0 -> EmptyState(R.drawable.ic_refresh, strings.tr("qada_no_data", "No missed fasts recorded yet."))
            summary.remaining == 0 -> EmptyState(R.drawable.ic_check, strings.t("qada_all_done"), c.accentGold)
            else -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("${summary.remaining}", color = c.accentGold, fontSize = 46.sp, fontWeight = FontWeight.Bold); Text(strings.t("qada_remaining"), color = c.textMuted, fontSize = 11.sp) }
                    Column(Modifier.weight(1f)) {
                        QadaStat(strings.t("qada_total_fasted"), summary.totalFasted, c.textWhite)
                        QadaStat(strings.t("qada_total_missed"), summary.totalMissed, c.statusExpress)
                        QadaStat(strings.t("qada_total_made_up"), summary.totalMadeUp, c.accentGoldLight)
                        QadaStat(strings.t("qada_total_unmarked"), summary.totalUnmarked, c.textMuted)
                    }
                }
                HorizontalDivider(color = c.borderSoft, modifier = Modifier.padding(vertical = 14.dp))
                Text(strings.tr("qada_per_year", "BY YEAR"), color = c.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                summary.perYear.filter { it.missed > 0 }.forEach { row ->
                    Row(Modifier.fillMaxWidth().clickable { onYear(row.hijriYear) }.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${row.hijriYear}", color = c.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("${row.fasted} ${strings.tr("qada_row_fasted_suffix", "fasted")}  ·  ${row.missed} ${strings.tr("qada_row_missed_suffix", "missed")}  ·  ${row.madeUp} ${strings.tr("qada_row_made_up_suffix", "made up")}", color = c.textMuted, fontSize = 10.sp)
                        }
                        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = c.accentGold, modifier = Modifier.size(16.dp))
                    }
                }
                Text(if (info?.isRamadanNow == true) strings.tr("qada_not_during_ramadan", "Make-up status cannot be changed during Ramadan.") else strings.tr("qada_tap_year_hint", "Tap a year to review and update made-up fasts."), color = c.textMuted, fontSize = 11.sp, fontStyle = FontStyle.Italic, modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
}

@Composable
private fun DuasSection(suhoor: CompleteDua?, iftar: CompleteDua?) {
    val strings = LocalStrings.current
    RamadanCardShell {
        SectionHeader(R.drawable.ic_dua, strings.t("section_duas"))
        suhoor?.let { DuaBlock(it) }
        iftar?.let { DuaBlock(it) }
    }
}

@Composable
private fun DuaBlock(dua: CompleteDua) {
    val c = colors()
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp)).background(c.tintSubtle).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(dua.translatedName, color = c.accentGold, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(dua.arabic, color = c.textWhite, fontSize = 22.sp, textAlign = TextAlign.Center, lineHeight = 34.sp, modifier = Modifier.padding(top = 12.dp))
        dua.transliteration?.takeIf { it.isNotBlank() }?.let { Text(it, color = c.accentGold, fontSize = 12.sp, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)) }
        if (dua.translatedText.isNotBlank()) Text(dua.translatedText, color = c.textMuted, fontSize = 12.sp, textAlign = TextAlign.Center, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable private fun EmptyState(icon: Int, text: String, tint: Color = colors().textMuted) { val c=colors(); Column(Modifier.fillMaxWidth().padding(vertical=24.dp), horizontalAlignment=Alignment.CenterHorizontally) { Icon(painterResource(icon),null,tint=tint.copy(alpha=.5f),modifier=Modifier.size(48.dp)); Text(text,color=c.textMuted,fontSize=14.sp,textAlign=TextAlign.Center,lineHeight=20.sp,modifier=Modifier.padding(start=24.dp,end=24.dp,top=16.dp)) } }
@Composable private fun SummaryStat(value:Int,label:String,color:Color,modifier:Modifier=Modifier){ Column(modifier){Text("$value",color=color,fontSize=22.sp,fontWeight=FontWeight.Bold);Text(label,color=colors().textMuted,fontSize=10.sp)} }
@Composable private fun QadaStat(label:String,value:Int,color:Color){ Row(Modifier.fillMaxWidth().padding(vertical=3.dp)){Text(label,color=colors().textMuted,fontSize=11.sp,modifier=Modifier.weight(1f));Text("$value",color=color,fontSize=13.sp,fontWeight=FontWeight.Medium)} }
@Composable private fun SheetTitle(icon:Int,title:String,subtitle:String){val c=colors();Row(Modifier.fillMaxWidth().padding(20.dp),verticalAlignment=Alignment.CenterVertically){Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(c.tintSoft).border(1.dp,c.borderSoft,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){Icon(painterResource(icon),null,tint=c.accentGold,modifier=Modifier.size(22.dp))};Column(Modifier.padding(start=14.dp)){Text(title,color=c.textWhite,fontSize=18.sp,fontWeight=FontWeight.Bold);Text(subtitle,color=c.accentGold,fontSize=12.sp)}};HorizontalDivider(color=c.borderSoft)}
@Composable private fun SheetAction(icon:Int,label:String,tint:Color,onClick:()->Unit){val c=colors();Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=3.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick=onClick).padding(horizontal=16.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically){Box(Modifier.size(40.dp).clip(CircleShape).background(c.tintSoft).border(1.dp,c.borderSoft,CircleShape),contentAlignment=Alignment.Center){Icon(painterResource(icon),null,tint=tint,modifier=Modifier.size(20.dp))};Text(label,color=c.textWhite,fontSize=16.sp,fontWeight=FontWeight.Medium,modifier=Modifier.padding(start=14.dp).weight(1f));Icon(painterResource(R.drawable.ic_chevron_right),null,tint=c.accentGold,modifier=Modifier.size(16.dp))}}
@Composable private fun SheetCancel(label:String=LocalStrings.current.t("cancel"),onClick:()->Unit){val c=colors();Button(onClick=onClick,modifier=Modifier.fillMaxWidth().padding(16.dp).height(48.dp),shape=RoundedCornerShape(12.dp),colors=ButtonDefaults.buttonColors(containerColor=c.tintSoft)){Text(label,color=c.textWhite)}}
@Composable private fun colors()=LocalThemeColors.current
private fun Strings.tr(key:String,fallback:String):String=t(key).takeUnless{it.isBlank()||it==key}?:fallback
