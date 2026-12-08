package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.progress.*
import com.siratcompanion.android.tasbih.TasbihManager
import com.siratcompanion.android.tasbih.TasbihStorage
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.ThemeColors
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale

private enum class PrayerPeriod { WEEK, MONTH, YEAR }

@Composable fun ProgressScreen(modifier: Modifier = Modifier) = PrayerProgressScreen(modifier)

@Composable
fun PrayerProgressScreen(modifier: Modifier = Modifier) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    var period by remember { mutableStateOf(PrayerPeriod.WEEK) }
    val details = remember { ProgressHelper.getPrayerDetails() }
    val week = remember { ProgressHelper.getWeekDetail() }
    val year = remember { ProgressHelper.getYearDetail() }
    val total = when(period){ PrayerPeriod.WEEK->details.weekTotal; PrayerPeriod.MONTH->details.monthTotal; PrayerPeriod.YEAR->details.yearTotal }
    val possible = when(period){ PrayerPeriod.WEEK->details.weekPossible; PrayerPeriod.MONTH->details.monthPossible; PrayerPeriod.YEAR->details.yearPossible }
    val perPrayer = when(period){ PrayerPeriod.WEEK->details.weekPerPrayer; PrayerPeriod.MONTH->details.monthPerPrayer; PrayerPeriod.YEAR->details.yearPerPrayer }
    val now = LocalDate.now()
    LazyColumn(modifier.fillMaxSize().background(colors.primaryGreen), contentPadding=PaddingValues(start=16.dp,end=16.dp,top=16.dp,bottom=40.dp), verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item { PeriodSelector(period.name.lowercase(), mapOf("week" to "#${now.get(WeekFields.of(Locale.getDefault()).weekOfWeekBasedYear())}","month" to "#${now.monthValue}","year" to "#${now.year}"), strings::t, colors){ period=PrayerPeriod.valueOf(it.uppercase()) } }
        item { PrayerSummary(total,possible,details.currentStreak,details.bestStreak,strings::t,colors) }
        item { PerPrayerCard(perPrayer, (possible/5).coerceAtLeast(1), strings::t, colors) }
        item { when(period){ PrayerPeriod.WEEK->WeekCard(week,total,possible,strings::t,colors); PrayerPeriod.MONTH->MonthCard(details.monthProgress,strings.languageTag,strings::t,colors); PrayerPeriod.YEAR->YearCard(year,strings::t,colors) } }
    }
}

@Composable
fun TasbihProgressDetailsScreen(modifier: Modifier = Modifier) {
    val colors=LocalThemeColors.current; val strings=LocalStrings.current
    var period by remember { mutableStateOf(TasbihPeriod.WEEK) }
    var snapshot by remember { mutableStateOf<TasbihDetailsSnapshot?>(null) }
    LaunchedEffect(period,strings.languageTag){ val x=TasbihStorage.load(TasbihManager.createDefaults()); snapshot=ProgressHelper.getTasbihDetails(x.tasbihs,x.activeTasbihId,period,strings::t) }
    val now=LocalDate.now(); val labels=mapOf("week" to "#${now.get(WeekFields.of(Locale.getDefault()).weekOfWeekBasedYear())}","month" to "#${now.monthValue}","year" to "#${now.year}")
    LazyColumn(modifier.fillMaxSize().background(colors.primaryGreen),contentPadding=PaddingValues(start=16.dp,end=16.dp,top=16.dp,bottom=40.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        item { PeriodSelector(period.value,labels,strings::t,colors){ period=TasbihPeriod.entries.first{x->x.value==it} } }
        snapshot?.let { s -> item { TasbihSummary(s.totalDaysCompleted,s.totalDaysPossible,s.totalCountInPeriod,strings::t,colors) }; items(s.rows){ TasbihDetailCard(it,strings::t,colors) } }
    }
}

@Composable private fun PeriodSelector(selected:String, numbers:Map<String,String>, t:(String)->String, c:ThemeColors,onSelect:(String)->Unit){ Row(Modifier.fillMaxWidth().background(c.cardDark,RoundedCornerShape(12.dp)).border(1.dp,c.borderSoft,RoundedCornerShape(12.dp)).padding(4.dp)){ listOf("week","month","year").forEach{ id-> Column(Modifier.weight(1f).height(48.dp).background(if(selected==id)c.accentGold else androidx.compose.ui.graphics.Color.Transparent,RoundedCornerShape(9.dp)).clickable{onSelect(id)}.padding(bottom=4.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){Text(t("details_period_$id"),color=if(selected==id)c.textOnAccent else c.textWhite,fontSize=13.sp,fontWeight=if(selected==id)FontWeight.Bold else FontWeight.Normal);Text(numbers[id].orEmpty(),color=if(selected==id)c.textOnAccent else c.textMuted,fontSize=10.sp,modifier=Modifier.padding(top=1.dp))} } } }
@Composable private fun Ring(percent:Int,c:ThemeColors){Box(Modifier.size(72.dp),contentAlignment=Alignment.Center){Canvas(Modifier.fillMaxSize()){val sw=6.dp.toPx();val inset=sw/2;drawArc(c.tintMedium,-90f,360f,false,Offset(inset,inset),Size(size.width-sw,size.height-sw),style=Stroke(sw,cap=StrokeCap.Round));drawArc(c.accentGold,-90f,360f*(percent/100f),false,Offset(inset,inset),Size(size.width-sw,size.height-sw),style=Stroke(sw,cap=StrokeCap.Round))};Text("$percent%",color=c.textWhite,fontSize=15.sp,fontWeight=FontWeight.Bold)}}
@Composable private fun PrayerSummary(v:Int,p:Int,current:Int,best:Int,t:(String)->String,c:ThemeColors){val pct=if(p==0)0 else (v*100/p);Card(c){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Row(verticalAlignment=Alignment.Bottom){Text("$v",color=c.textWhite,fontSize=48.sp,fontWeight=FontWeight.Bold);Text(" / $p",color=c.textMuted,fontSize=20.sp,modifier=Modifier.padding(bottom=8.dp))};Text(t("details_prayers_completed"),color=c.textMuted,fontSize=12.sp)};Ring(pct,c)};Row(Modifier.fillMaxWidth().padding(top=18.dp)){Stat(current,t("home_streak"),c,Modifier.weight(1f));Box(Modifier.width(1.dp).height(36.dp).background(c.borderSoft));Stat(best,t("details_best_streak"),c,Modifier.weight(1f).padding(start=12.dp))}}}
@Composable private fun TasbihSummary(v:Int,p:Int,count:Int,t:(String)->String,c:ThemeColors){val pct=if(p==0)0 else v*100/p;Card(c){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Row(verticalAlignment=Alignment.Bottom){Text("$v",color=c.textWhite,fontSize=48.sp,fontWeight=FontWeight.Bold);Text(" / $p",color=c.textMuted,fontSize=20.sp,modifier=Modifier.padding(bottom=8.dp))};Text(t("details_tasbih_summary_dhikrs"),color=c.textMuted,fontSize=12.sp)};Ring(pct,c)};Text("$count",color=c.accentGold,fontSize=20.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=16.dp));Text(t("details_tasbih_summary_lifetime"),color=c.textMuted,fontSize=10.sp,modifier=Modifier.padding(top=2.dp))}}
@Composable private fun Stat(v:Int,label:String,c:ThemeColors,m:Modifier){Column(m){Text("$v",color=c.accentGold,fontSize=18.sp,fontWeight=FontWeight.Bold);Text(label,color=c.textMuted,fontSize=10.sp)}}
@Composable private fun PerPrayerCard(x:PerPrayerCount,p:Int,t:(String)->String,c:ThemeColors){Card(c){Text(t("details_per_prayer"),color=c.accentGold,fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=1.2.sp,modifier=Modifier.padding(bottom=12.dp));listOf("fajr" to x.fajr,"dhuhr" to x.dhuhr,"asr" to x.asr,"maghrib" to x.maghrib,"isha" to x.isha).forEach{(n,v)->ProgressRow(t("prayer_$n"),v,p,c)}}}
@Composable private fun ProgressRow(label:String,v:Int,p:Int,c:ThemeColors){Column(Modifier.fillMaxWidth().padding(bottom=12.dp)){Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(label,color=c.textWhite,fontSize=14.sp,fontWeight=FontWeight.Medium);Text("$v / $p",color=c.accentGold,fontSize=13.sp,fontWeight=FontWeight.Bold)};LinearProgressIndicator(progress={if(p==0)0f else (v.toFloat()/p).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth().height(6.dp).padding(top=0.dp),color=c.accentGold,trackColor=c.tintMedium)}}
@Composable
private fun WeekCard(
    days: List<WeekDetailCell>,
    completed: Int,
    possible: Int,
    t: (String) -> String,
    c: ThemeColors
) {
    val locale = Locale.getDefault()
    Card(c) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PeriodCardIcon(PeriodCardIconType.WEEK, c.accentGold)
            Text(
                "${t("details_period_week")} ${LocalDate.now().get(WeekFields.of(locale).weekOfWeekBasedYear())}",
                color = c.textMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                modifier = Modifier.padding(start = 8.dp).weight(1f)
            )
            Text("$completed / $possible", color = c.accentGold, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            days.forEach { day ->
                val dayLabel = java.time.DayOfWeek.of(day.dayOfWeek.coerceIn(1, 7))
                    .getDisplayName(java.time.format.TextStyle.NARROW, locale)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(dayLabel, color = c.textMuted, fontSize = 9.sp, maxLines = 1)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .padding(top = 4.dp)
                            .background(weekCellColor(day.completed, day.isFuture, c), RoundedCornerShape(8.dp))
                            .then(
                                if (day.isToday) Modifier.border(2.dp, c.accentGold, RoundedCornerShape(8.dp))
                                else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            day.dayOfMonth.toString(),
                            color = weekCellTextColor(day.completed, day.isToday, day.isFuture, c),
                            fontSize = 14.sp,
                            fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                    Text(
                        "${day.completed}/5",
                        color = if (day.isFuture) c.textMuted.copy(alpha = 0.45f) else c.textMuted,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.Bottom) {
            Text(completed.toString(), color = c.accentGold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(t("details_prayers_completed"), color = c.textMuted, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp, bottom = 2.dp))
        }
    }
}

private fun weekCellColor(completed: Int, future: Boolean, c: ThemeColors): Color = when {
    future -> Color.Transparent
    completed >= 5 -> c.accentGold
    completed >= 3 -> c.tintMedium
    completed >= 1 -> c.tintSubtle
    else -> Color.Transparent
}

private fun weekCellTextColor(completed: Int, today: Boolean, future: Boolean, c: ThemeColors): Color = when {
    future -> c.textMuted.copy(alpha = 0.45f)
    completed >= 5 -> c.textOnAccent
    completed > 0 || today -> c.accentGold
    else -> c.textWhite
}
@Composable
private fun MonthCard(
    month: MonthProgress,
    language: String,
    t: (String) -> String,
    c: ThemeColors
) {
    val locale = runCatching { Locale.forLanguageTag(language) }.getOrDefault(Locale.getDefault())
    val weekdayHeaders = listOf(
        java.time.DayOfWeek.SUNDAY, java.time.DayOfWeek.MONDAY, java.time.DayOfWeek.TUESDAY,
        java.time.DayOfWeek.WEDNESDAY, java.time.DayOfWeek.THURSDAY,
        java.time.DayOfWeek.FRIDAY, java.time.DayOfWeek.SATURDAY
    )
    Card(c) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PeriodCardIcon(PeriodCardIconType.MONTH, c.accentGold)
            Text(
                t("details_this_month").uppercase(locale),
                color = c.textMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                modifier = Modifier.padding(start = 8.dp).weight(1f)
            )
            Text(
                ProgressHelper.formatGregorianMonth(month.year, month.monthIndex, language),
                color = c.accentGold,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp)) {
            weekdayHeaders.forEach { day ->
                Text(
                    day.getDisplayName(java.time.format.TextStyle.NARROW, locale),
                    color = c.textMuted,
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        month.weeks.forEach { week ->
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                week.forEach { day ->
                    if (day.isPadding) {
                        Spacer(Modifier.weight(1f).height(32.dp).padding(horizontal = 2.dp))
                    } else {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(32.dp)
                                .padding(horizontal = 2.dp)
                                .background(monthCellColor(day.completed, day.isFuture, c), RoundedCornerShape(8.dp))
                                .then(
                                    if (day.isToday) Modifier.border(2.dp, c.accentGold, RoundedCornerShape(8.dp))
                                    else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                day.dayOfMonth.toString(),
                                color = monthCellTextColor(day.completed, day.isToday, day.isFuture, c),
                                fontSize = 12.sp,
                                fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.Bottom) {
            Text(month.perfectDays.toString(), color = c.accentGold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(t("details_perfect_days"), color = c.textMuted, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp, bottom = 2.dp))
        }
    }
}

private fun monthCellColor(completed: Int, future: Boolean, c: ThemeColors): Color = when {
    future -> Color.Transparent
    completed >= 5 -> c.accentGold
    completed >= 3 -> c.tintMedium
    completed >= 1 -> c.tintSubtle
    else -> Color.Transparent
}

private fun monthCellTextColor(completed: Int, today: Boolean, future: Boolean, c: ThemeColors): Color = when {
    future -> c.textMuted.copy(alpha = 0.45f)
    completed >= 5 -> c.textOnAccent
    completed > 0 || today -> c.accentGold
    else -> c.textMuted
}
@Composable
private fun YearCard(year: YearDetailSnapshot, t: (String) -> String, c: ThemeColors) {
    val locale = Locale.getDefault()
    Card(c) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PeriodCardIcon(PeriodCardIconType.YEAR, c.accentGold)
            Text(
                t("details_period_year"),
                color = c.textMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                modifier = Modifier.padding(start = 8.dp).weight(1f)
            )
            Text(year.year.toString(), color = c.accentGold, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
            year.months.forEach { month ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        java.time.Month.of(month.monthIndex + 1).getDisplayName(java.time.format.TextStyle.SHORT, locale),
                        color = if (month.isFuture) c.textMuted.copy(alpha = 0.5f) else c.textWhite,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(34.dp)
                    )
                    Row(
                        Modifier.weight(1f).padding(start = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        month.completed.forEach { count ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(10.dp)
                                    .background(yearHeatColor(count, c), RoundedCornerShape(2.dp))
                            )
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.Bottom) {
            Text(year.totalCompleted.toString(), color = c.accentGold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(t("details_prayers_completed"), color = c.textMuted, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp, bottom = 2.dp))
        }
    }
}

private fun yearHeatColor(completed: Int, c: ThemeColors): Color = when {
    completed < 0 -> c.tintSubtle.copy(alpha = 0.20f)
    completed >= 5 -> c.accentGold
    completed >= 3 -> c.tintMedium
    completed >= 1 -> c.tintSubtle
    else -> c.tintSoft
}

private enum class PeriodCardIconType { WEEK, MONTH, YEAR }

@Composable
private fun PeriodCardIcon(type: PeriodCardIconType, color: Color) {
    Canvas(Modifier.size(16.dp)) {
        val stroke = 1.6.dp.toPx()
        when (type) {
            PeriodCardIconType.WEEK -> {
                drawRoundRect(color, style = Stroke(stroke), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                drawLine(color, Offset(size.width * .25f, size.height * .58f), Offset(size.width * .25f, size.height * .78f), stroke)
                drawLine(color, Offset(size.width * .50f, size.height * .42f), Offset(size.width * .50f, size.height * .78f), stroke)
                drawLine(color, Offset(size.width * .75f, size.height * .25f), Offset(size.width * .75f, size.height * .78f), stroke)
            }
            PeriodCardIconType.MONTH -> {
                drawRoundRect(color, style = Stroke(stroke), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                drawLine(color, Offset(0f, size.height * .30f), Offset(size.width, size.height * .30f), stroke)
                drawLine(color, Offset(size.width * .28f, 0f), Offset(size.width * .28f, size.height * .20f), stroke)
                drawLine(color, Offset(size.width * .72f, 0f), Offset(size.width * .72f, size.height * .20f), stroke)
            }
            PeriodCardIconType.YEAR -> {
                drawRoundRect(color, style = Stroke(stroke), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                drawLine(color, Offset(0f, size.height * .30f), Offset(size.width, size.height * .30f), stroke)
                for (row in 0..1) for (col in 0..2) {
                    drawCircle(color, radius = 1.dp.toPx(), center = Offset(size.width * (.25f + col * .25f), size.height * (.52f + row * .24f)))
                }
            }
        }
    }
}
@Composable private fun TasbihDetailCard(r:TasbihProgressRow,t:(String)->String,c:ThemeColors){Column(Modifier.fillMaxWidth().background(c.tintSubtle,RoundedCornerShape(14.dp)).padding(16.dp)){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Box(Modifier.size(14.dp).background(c.accentGold,RoundedCornerShape(7.dp)));Spacer(Modifier.width(12.dp));Text(r.tasbihName,color=c.textWhite,fontSize=16.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f));if(r.isActive)Text(t("tasbih_active_badge"),color=c.textOnAccent,fontSize=10.sp,fontWeight=FontWeight.Bold,modifier=Modifier.background(c.accentGold,RoundedCornerShape(8.dp)).padding(horizontal=8.dp,vertical=2.dp));Spacer(Modifier.width(6.dp));Text("${r.totalDaysCompleted} / ${r.totalDaysPossible}",color=c.accentGold,fontSize=13.sp,fontWeight=FontWeight.Bold)};r.perDhikr.forEach{d->Column(Modifier.fillMaxWidth().padding(8.dp)){Row(Modifier.fillMaxWidth()){Text(d.dhikrLabel,color=c.textWhite,fontSize=14.sp,fontWeight=FontWeight.Medium,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f));Text("${d.daysCompleted} / ${d.daysInPeriod}",color=c.accentGold,fontSize=12.sp)};LinearProgressIndicator(progress={if(d.daysInPeriod==0)0f else d.daysCompleted.toFloat()/d.daysInPeriod},modifier=Modifier.fillMaxWidth().height(5.dp),color=c.accentGold,trackColor=c.tintMedium);Text("${d.totalCount} · ${t("target_count")} ${d.target}",color=c.textMuted,fontSize=10.sp,modifier=Modifier.padding(top=4.dp))}}}}
@Composable private fun Card(c:ThemeColors,content:@Composable ColumnScope.()->Unit){Column(Modifier.fillMaxWidth().background(c.cardDark,RoundedCornerShape(18.dp)).border(1.dp,c.borderSoft,RoundedCornerShape(18.dp)).padding(18.dp),content=content)}
