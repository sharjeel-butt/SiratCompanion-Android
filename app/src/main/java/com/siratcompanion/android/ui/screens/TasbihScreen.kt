package com.siratcompanion.android.ui.screens

import android.Manifest.permission
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import androidx.annotation.RequiresPermission
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.tasbih.*
import com.siratcompanion.android.ui.theme.LocalThemeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class TasbihSheet { NONE, TASBIHS, DHIKRS, TASBIH_EDITOR, DHIKR_EDITOR }
private val prayers = listOf("fajr", "dhuhr", "asr", "maghrib", "isha")
private const val TOP_TRANSFER_MS = 450
private const val BOTTOM_TRANSFER_MS = 800
private const val DHIKR_ADVANCE_DELAY_MS = 400L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasbihScreen(modifier: Modifier = Modifier, initialPrayer: String? = null) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tablet = LocalConfiguration.current.screenWidthDp >= 600
    var tasbihs by remember { mutableStateOf<List<Tasbih>>(emptyList()) }
    var activeId by remember { mutableStateOf("") }
    var dhikrIndex by remember { mutableIntStateOf(0) }
    var activePrayer by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(TasbihSheet.NONE) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var resetOne by remember { mutableStateOf(false) }
    var resetAll by remember { mutableStateOf(false) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var pulse by remember { mutableIntStateOf(0) }
    var advanceLock by remember { mutableStateOf(false) }
    var showProgress by remember { mutableStateOf(false) }
    var editingDhikr by remember { mutableStateOf<Dhikr?>(null) }
    if (showProgress) { TasbihProgressScreen(tasbihs, onBack = { showProgress = false }, modifier = modifier); return }
    val renderStyle = PreferencesHelper.getString(StorageKeys.TASBIH_RENDER_STYLE, "premium")

    fun save(next: List<Tasbih>, id: String = activeId, index: Int = dhikrIndex) {
        tasbihs = next; activeId = id; dhikrIndex = index
        scope.launch { withContext(Dispatchers.IO) { TasbihStorage.save(next, id, index) } }
    }
    LaunchedEffect(Unit) {
        val r = withContext(Dispatchers.IO) { TasbihStorage.load(TasbihManager.createDefaults()) }
        tasbihs = TasbihManager.rollOverStaleCounts(r.tasbihs)
        activeId = r.activeTasbihId.ifBlank { tasbihs.firstOrNull()?.id.orEmpty() }
        dhikrIndex = r.activeDhikrIndex
        initialPrayer?.takeIf { it.isNotBlank() }?.let { prayer ->
            tasbihs.firstOrNull { prayer in it.boundPrayerIds }?.let { activeId = it.id }
        }
        activePrayer = initialPrayer?.takeIf { it.isNotBlank() }
            ?: PreferencesHelper.getString("tasbih_active_prayer", "")
        val loadedActive = tasbihs.firstOrNull { it.id == activeId }
        if (loadedActive != null && loadedActive.boundPrayerIds.isNotEmpty()) {
            if (activePrayer !in loadedActive.boundPrayerIds) {
                activePrayer = loadedActive.boundPrayerIds.firstOrNull { prayer ->
                    !TasbihManager.isTasbihCompleteForPrayer(loadedActive, prayer, TasbihManager.todayKey())
                } ?: loadedActive.boundPrayerIds.first()
            }
            tasbihs = restorePrayerCount(tasbihs, activeId, "", activePrayer)
            dhikrIndex = TasbihManager.findFirstPendingDhikrIndex(loadedActive, activePrayer)
        } else {
            activePrayer = ""
        }
        loaded = true; runCatching { SoundHelper.init(context) }
    }
    val active = TasbihManager.findTasbih(tasbihs, activeId)
    val dhikr = TasbihManager.getActiveDhikr(tasbihs, activeId, dhikrIndex)
    val activePresetId = active?.themePresetId ?: TasbihThemes.DEFAULT_PRESET_ID
    val palette = TasbihThemes.paletteForPreset(activePresetId)
    val bound = activePrayer.isNotEmpty() && active?.boundPrayerIds?.contains(activePrayer) == true
    val shownCount = dhikr?.count ?: 0
    fun selectPrayer(prayerId: String) {
        if (prayerId == activePrayer) return
        val oldPrayer = activePrayer
        val next = restorePrayerCount(tasbihs, activeId, oldPrayer, prayerId)
        activePrayer = prayerId
        val selected = next.firstOrNull { it.id == activeId }
        val pending = TasbihManager.findFirstPendingDhikrIndex(selected, prayerId)
        save(next, activeId, pending)
        PreferencesHelper.setString("tasbih_active_prayer", prayerId)
        PreferencesHelper.flushNow()
    }

    fun increment() {
        if (advanceLock) return
        val d = dhikr ?: return
        val wasComplete = d.count >= d.target
        var next = TasbihManager.increment(tasbihs, activeId, d.id)
        if (bound) next = snapshotPrayerCount(next, activeId, activePrayer)
        val updatedTasbih = next.firstOrNull { it.id == activeId }
        val updatedDhikr = updatedTasbih?.dhikrs?.getOrNull(dhikrIndex)
        val isComplete = updatedDhikr != null && updatedDhikr.count >= updatedDhikr.target
        val hasNext = updatedTasbih != null && dhikrIndex < updatedTasbih.dhikrs.lastIndex
        pulse++; save(next); feedback(context)
        if (!wasComplete && isComplete && hasNext) {
            advanceLock = true
            scope.launch {
                kotlinx.coroutines.delay(DHIKR_ADVANCE_DELAY_MS)
                val nextIndex = dhikrIndex + 1
                save(next, activeId, nextIndex)
                advanceLock = false
            }
            return
        }
        if (!wasComplete && isComplete && !hasNext && updatedTasbih != null) {
            val allCompleted = updatedTasbih.dhikrs.all { it.count >= it.target }
            if (allCompleted) {
                if (bound) {
                    next = TasbihManager.markPrayerComplete(next, activeId, activePrayer, TasbihManager.todayKey())
                    next = snapshotPrayerCount(next, activeId, activePrayer)
                    save(next)
                }
                Toast.makeText(context, strings.t("all_dhikrs_complete"), Toast.LENGTH_SHORT).show()
            }
        }
    }
    fun decrement() {
        if (advanceLock) return
        val d = dhikr ?: return
        if (shownCount <= 0) return
        var next = TasbihManager.decrement(tasbihs, activeId, d.id)
        if (bound) next = snapshotPrayerCount(next, activeId, activePrayer)
        save(next); feedback(context)
    }
    Column(modifier.fillMaxSize().background(colors.primaryGreen).padding(horizontal=if(tablet) 32.dp else 16.dp, vertical=10.dp)) {
        if(!loaded){ Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator(color=colors.accentGold)}; return@Column }
        if(dhikr==null){ Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){TextButton(onClick={sheet=TasbihSheet.DHIKRS}){Text(strings.t("select_dhikr"))}}; return@Column }
        Row(Modifier.fillMaxWidth().padding(top=4.dp,bottom=8.dp),horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            SelectorPill(Modifier.weight(1f),"◌",active?.let{localizedName(it,strings)}?:strings.t("tab_tasbih"),colors.accentGold){sheet=TasbihSheet.TASBIHS}
            SelectorPill(Modifier.weight(1f),"",dhikr.transliterationKey?.let(strings::t)?:dhikr.transliteration,colors.accentGold){sheet=TasbihSheet.DHIKRS}
        }
        if (active != null && active.boundPrayerIds.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                prayers.filter { it in active.boundPrayerIds }.forEach { prayer ->
                    val selected = activePrayer == prayer
                    val complete = TasbihManager.isTasbihCompleteForPrayer(active, prayer, TasbihManager.todayKey())
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) colors.accentGold else colors.tintSoft)
                            .border(1.dp, if (complete && !selected) colors.accentGold else colors.borderSoft, RoundedCornerShape(12.dp))
                            .clickable { selectPrayer(prayer) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                              strings.t("prayer_$prayer"),
                              color = if (selected) colors.textOnAccent else colors.textMuted,
                              fontSize = 10.sp,
                              maxLines = 1,
                              softWrap = false
                          )
                        if (complete) Text(" ✓", color = if (selected) colors.textOnAccent else colors.accentGold, fontSize = 12.sp)
                    }
                }
            }
        }
        val modalOpen = sheet != TasbihSheet.NONE || resetOne || resetAll || deleteId != null
        Row(Modifier.fillMaxWidth().weight(1f).pointerInput(dhikr.id,modalOpen,advanceLock){
            if(!modalOpen && !advanceLock){
                var drag=0f
                var consumed=false
                detectVerticalDragGestures(
                    onDragStart={ drag=0f; consumed=false },
                    onDragCancel={ drag=0f; consumed=false },
                    onDragEnd={ drag=0f; consumed=false }
                ){_,dy->
                    if(!consumed){
                        drag+=dy
                        if (drag <= -50f) {
                            consumed = true
                            increment()
                        } else if (drag >= 50f) {
                            consumed = true
                            decrement()
                        }
                    }
                }
            }
        },verticalAlignment=Alignment.Top) {
            Column(
                Modifier.weight(1f).fillMaxHeight().padding(
                    start = if (tablet) 32.dp else 16.dp,
                    end = 0.dp,
                    top = 16.dp,
                    bottom = 12.dp
                ),
                horizontalAlignment = Alignment.Start
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.TopEnd
                ) {
                    Text(
                        text = dhikr.arabic,
                        color = colors.textWhite,
                        fontSize = if (tablet) 34.sp else 26.sp,
                        lineHeight = 38.sp,
                        textAlign = TextAlign.End,
                        style = LocalTextStyle.current.copy(textDirection = TextDirection.Rtl),
                        modifier = Modifier
                            .wrapContentWidth(Alignment.End)
                            .widthIn(max = if (tablet) 520.dp else 310.dp)
                            .absolutePadding(left = 4.dp, right = 0.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text("$shownCount",color=if(shownCount>=dhikr.target)Color(0xFF4ADE80) else colors.textWhite,fontSize=if(tablet)104.sp else 96.sp,fontWeight=FontWeight.Normal)
                Text("${strings.t("target_count")} ${dhikr.target}",color=colors.textMuted,fontSize=16.sp)
                Text("${active?.lifetimeCount?:0} ${strings.t("total_on_tasbih")}",color=colors.textMuted.copy(alpha=.7f),fontSize=12.sp,modifier=Modifier.padding(top=6.dp))
                Spacer(Modifier.height(24.dp))
                Text("↑ ${strings.t("flick_up_to_count")}",color=colors.textMuted,fontSize=12.sp,letterSpacing=1.sp)
                Text(strings.t("flick_hint"),color=colors.textMuted.copy(alpha=.7f),fontSize=10.sp,modifier=Modifier.padding(top=6.dp))
                Row(
                    Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { resetOne = true },
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(21.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("↻ ${strings.t("reset")}", color = colors.textMuted, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = { resetAll = true },
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(21.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("↻ ${strings.t("reset_all")}", color = colors.textMuted, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
            Box(
                Modifier
                    .width(if (tablet) 170.dp else 112.dp)
                    .fillMaxHeight()
                    // Keep the bottom bead stack above the app's floating bottom navigation bar.
                    .padding(
                        top = 16.dp,
                        bottom = if (tablet) 96.dp else 88.dp
                    ),
                contentAlignment = Alignment.BottomCenter
            ) {
                if (renderStyle == "classic") {
                    HarmonyBeadString(shownCount, dhikr.target, palette, false, pulse)
                } else {
                    HarmonyBeadString(shownCount, dhikr.target, palette, true, pulse)
                }
            }
        }
    }
    if(sheet!=TasbihSheet.NONE) ModalBottomSheet(
        onDismissRequest={sheet=TasbihSheet.NONE},
        containerColor=colors.cardDark,
        dragHandle={ if(sheet!=TasbihSheet.TASBIHS && sheet!=TasbihSheet.TASBIH_EDITOR && sheet!=TasbihSheet.DHIKRS && sheet!=TasbihSheet.DHIKR_EDITOR) BottomSheetDefaults.DragHandle() }
    ){ when(sheet){
        TasbihSheet.TASBIHS -> TasbihPicker(tasbihs,activeId,{id->val t=tasbihs.first{it.id==id};activePrayer="";val prayer=t.boundPrayerIds.firstOrNull{p->!TasbihManager.isTasbihCompleteForPrayer(t,p,TasbihManager.todayKey())}?:t.boundPrayerIds.firstOrNull().orEmpty();activePrayer=prayer;val next=if(prayer.isNotEmpty())restorePrayerCount(tasbihs,id,"",prayer)else tasbihs;val idx=TasbihManager.findFirstPendingDhikrIndex(t,prayer);save(next,id,idx);PreferencesHelper.setString("tasbih_active_prayer",prayer);PreferencesHelper.flushNow();sheet=TasbihSheet.NONE},{editingId=null;sheet=TasbihSheet.TASBIH_EDITOR},{id->editingId=id;sheet=TasbihSheet.TASBIH_EDITOR},{id->deleteId=id},{sheet=TasbihSheet.NONE},strings)
        TasbihSheet.DHIKRS -> DhikrPicker(active,dhikrIndex,{i->dhikrIndex=i;save(tasbihs);sheet=TasbihSheet.NONE},{ editingDhikr=null; sheet=TasbihSheet.DHIKR_EDITOR },{ d->editingDhikr=d; sheet=TasbihSheet.DHIKR_EDITOR },{ d->val next=TasbihManager.removeDhikr(tasbihs,activeId,d.id);save(next,activeId,0) },strings)
        TasbihSheet.DHIKR_EDITOR -> TasbihDhikrEditor(editingDhikr, { sheet=TasbihSheet.DHIKRS }) { fields -> val next=if(editingDhikr==null) TasbihManager.addDhikr(tasbihs,activeId,fields) else TasbihManager.updateDhikr(tasbihs,activeId,editingDhikr!!.id,fields); val idx=if(editingDhikr==null) (next.firstOrNull{it.id==activeId}?.dhikrs?.lastIndex?:0) else dhikrIndex; save(next,activeId,idx); sheet=TasbihSheet.DHIKRS }
        TasbihSheet.TASBIH_EDITOR -> TasbihEditor(tasbihs,editingId,{next,id->save(next,id,0);sheet=TasbihSheet.NONE},{sheet=TasbihSheet.NONE},strings)
        else -> Unit } }
    if(resetOne) Confirm(strings.t("reset"),strings.t("reset"),{resetOne=false},{save(TasbihManager.reset(tasbihs,activeId,dhikr!!.id));resetOne=false})
    if(resetAll) Confirm(strings.t("reset_all"),strings.t("reset_all"),{resetAll=false},{save(TasbihManager.resetAll(tasbihs,activeId));resetAll=false})
    deleteId?.let{id->Confirm(strings.t("delete"),strings.t("delete"),{deleteId=null},{val next=TasbihManager.removeTasbih(tasbihs,id);val nid=if(activeId==id)next.first().id else activeId;save(next,nid,0);deleteId=null;sheet=TasbihSheet.TASBIHS})}
}

@Composable private fun TasbihPicker(
    list:List<Tasbih>,
    active:String,
    onSelect:(String)->Unit,
    onNew:()->Unit,
    onEdit:(String)->Unit,
    onDelete:(String)->Unit,
    onCancel:()->Unit,
    strings:com.siratcompanion.android.i18n.Strings
){
    val colors=LocalThemeColors.current
    val green=Color(0xFF18C461)
    val orange=Color(0xFFFFA000)
    val sheetBg=colors.cardDark
    val selectedBg=colors.tintSoft
    val secondary=colors.textMuted
    Column(Modifier.fillMaxWidth().background(sheetBg)){
        Text(
            strings.t("my_tasbihs"),
            color=colors.textWhite,
            fontSize=24.sp,
            fontWeight=FontWeight.Bold,
            textAlign=TextAlign.Center,
            modifier=Modifier.fillMaxWidth().padding(top=10.dp,bottom=15.dp)
        )
        HorizontalDivider(color=colors.borderSoft)
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max=440.dp).padding(horizontal=3.dp,vertical=11.dp),
            verticalArrangement=Arrangement.spacedBy(3.dp)
        ){
            items(list){t->
                val selected=t.id==active
                val dhikrLabel=if(t.dhikrs.size==1) strings.t("dhikr_count_singular") else "dhikrs"
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if(selected)selectedBg else Color.Transparent)
                        .clickable{onSelect(t.id)}
                        .padding(horizontal=16.dp,vertical=13.dp),
                    verticalAlignment=Alignment.CenterVertically
                ){
                    Box(
                        Modifier.size(24.dp).border(2.dp,if(selected)green else colors.borderSoft,CircleShape),
                        contentAlignment=Alignment.Center
                    ){
                        if(selected) Box(Modifier.size(12.dp).clip(CircleShape).background(green))
                    }
                    Spacer(Modifier.width(13.dp))
                    Box(Modifier.size(20.dp).clip(CircleShape).background(green))
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)){
                        Text(localizedName(t,strings),color=colors.textWhite,fontSize=18.sp,fontWeight=FontWeight.Medium)
                        Text(
                            "${t.dhikrs.size} $dhikrLabel · ${t.lifetimeCount} ${strings.t("total_on_tasbih")}",
                            color=secondary,
                            fontSize=13.sp,
                            maxLines=1
                        )
                    }
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).clickable{onEdit(t.id)},
                        contentAlignment=Alignment.Center
                    ){ HarmonyTasbihEditGlyph(green) }
                    if(list.size>1) Box(
                        Modifier.size(42.dp).clip(CircleShape).clickable{onDelete(t.id)},
                        contentAlignment=Alignment.Center
                    ){ HarmonyTasbihDeleteGlyph(orange) }
                }
            }
        }
        Button(
            onClick=onNew,
            modifier=Modifier.fillMaxWidth().height(52.dp).padding(horizontal=20.dp),
            shape=RoundedCornerShape(14.dp),
            colors=ButtonDefaults.buttonColors(containerColor=green)
        ){Text(strings.t("new_tasbih_button"),color=Color.White,fontSize=17.sp)}
        Spacer(Modifier.height(10.dp))
        Button(
            onClick=onCancel,
            modifier=Modifier.fillMaxWidth().height(52.dp).padding(horizontal=20.dp),
            shape=RoundedCornerShape(14.dp),
            colors=ButtonDefaults.buttonColors(containerColor=colors.tintSoft)
        ){Text(strings.t("cancel"),color=colors.textWhite,fontSize=17.sp,fontWeight=FontWeight.Medium)}
        Spacer(Modifier.height(20.dp))
    }
}
@Composable private fun HarmonyTasbihEditGlyph(color:Color){
    Canvas(Modifier.size(23.dp)){
        drawLine(
            color=color,
            start=Offset(size.width*.25f,size.height*.76f),
            end=Offset(size.width*.73f,size.height*.28f),
            strokeWidth=size.width*.19f,
            cap=androidx.compose.ui.graphics.StrokeCap.Square
        )
        drawLine(
            color=color,
            start=Offset(size.width*.68f,size.height*.23f),
            end=Offset(size.width*.78f,size.height*.33f),
            strokeWidth=size.width*.19f,
            cap=androidx.compose.ui.graphics.StrokeCap.Square
        )
    }
}
@Composable private fun HarmonyTasbihDeleteGlyph(color:Color){
    Canvas(Modifier.size(22.dp)){
        drawRoundRect(
            color=color,
            topLeft=Offset(size.width*.29f,size.height*.31f),
            size=androidx.compose.ui.geometry.Size(size.width*.42f,size.height*.52f),
            cornerRadius=androidx.compose.ui.geometry.CornerRadius(size.width*.05f)
        )
        drawRect(
            color=color,
            topLeft=Offset(size.width*.22f,size.height*.22f),
            size=androidx.compose.ui.geometry.Size(size.width*.56f,size.height*.08f)
        )
        drawRect(
            color=color,
            topLeft=Offset(size.width*.39f,size.height*.15f),
            size=androidx.compose.ui.geometry.Size(size.width*.22f,size.height*.07f)
        )
    }
}
@Composable private fun DhikrPicker(
    t:Tasbih?, active:Int, onSelect:(Int)->Unit, onNew:()->Unit,
    onEdit:(Dhikr)->Unit, onDelete:(Dhikr)->Unit,
    strings:com.siratcompanion.android.i18n.Strings
){
    val colors=LocalThemeColors.current
    val green=Color(0xFF18C461)
    val orange=Color(0xFFFFA000)
    val bg=colors.cardDark
    val selectedBg=colors.tintSoft
    val muted=colors.textMuted
    Column(Modifier.fillMaxWidth().background(bg)){
        Text(
            strings.t("select_dhikr"),color=colors.textWhite,fontSize=24.sp,
            fontWeight=FontWeight.Bold,textAlign=TextAlign.Center,
            modifier=Modifier.fillMaxWidth().padding(top=10.dp,bottom=15.dp)
        )
        HorizontalDivider(color=Color(0xFFD8D9DC))
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max=452.dp).padding(horizontal=3.dp,vertical=12.dp),
            verticalArrangement=Arrangement.spacedBy(3.dp)
        ){
            itemsIndexed(t?.dhikrs.orEmpty()){i,d->
                val selected=i==active
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if(selected)selectedBg else Color.Transparent)
                        .clickable{onSelect(i)}.padding(horizontal=16.dp,vertical=14.dp),
                    verticalAlignment=Alignment.CenterVertically
                ){
                    Box(
                        Modifier.size(24.dp).border(2.dp,if(selected)green else Color(0xFFCACCCE),CircleShape),
                        contentAlignment=Alignment.Center
                    ){if(selected)Box(Modifier.size(12.dp).clip(CircleShape).background(green))}
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)){
                        Text(
                            d.transliterationKey?.let(strings::t)?:d.transliteration,
                            color=colors.textWhite,fontSize=18.sp,fontWeight=FontWeight.Medium,maxLines=1
                        )
                        Text("${d.count} / ${d.target}",color=muted,fontSize=13.sp)
                    }
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).clickable{onEdit(d)},
                        contentAlignment=Alignment.Center
                    ){HarmonyDhikrEditGlyph(green)}
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).clickable{onDelete(d)},
                        contentAlignment=Alignment.Center
                    ){HarmonyDhikrDeleteGlyph(orange)}
                }
            }
        }
        Button(
            onClick=onNew,modifier=Modifier.fillMaxWidth().height(52.dp).padding(horizontal=20.dp),
            shape=RoundedCornerShape(14.dp),colors=ButtonDefaults.buttonColors(containerColor=green)
        ){Text("+ ${strings.t("new_dhikr")}",color=Color.White,fontSize=17.sp)}
        Spacer(Modifier.height(10.dp))
        Button(
            onClick={onSelect(active)},modifier=Modifier.fillMaxWidth().height(52.dp).padding(horizontal=20.dp),
            shape=RoundedCornerShape(14.dp),colors=ButtonDefaults.buttonColors(containerColor=colors.tintSoft)
        ){Text(strings.t("cancel"),color=colors.textWhite,fontSize=17.sp,fontWeight=FontWeight.Medium)}
        Spacer(Modifier.height(20.dp))
    }
}
@Composable private fun HarmonyDhikrEditGlyph(color:Color){
    Canvas(Modifier.size(23.dp)){
        drawLine(color,Offset(size.width*.25f,size.height*.76f),Offset(size.width*.73f,size.height*.28f),size.width*.19f,androidx.compose.ui.graphics.StrokeCap.Square)
        drawLine(color,Offset(size.width*.68f,size.height*.23f),Offset(size.width*.78f,size.height*.33f),size.width*.19f,androidx.compose.ui.graphics.StrokeCap.Square)
    }
}
@Composable private fun HarmonyDhikrDeleteGlyph(color:Color){
    Canvas(Modifier.size(22.dp)){
        drawRoundRect(color,Offset(size.width*.29f,size.height*.31f),androidx.compose.ui.geometry.Size(size.width*.42f,size.height*.52f),androidx.compose.ui.geometry.CornerRadius(size.width*.05f))
        drawRect(color,Offset(size.width*.22f,size.height*.22f),androidx.compose.ui.geometry.Size(size.width*.56f,size.height*.08f))
        drawRect(color,Offset(size.width*.39f,size.height*.15f),androidx.compose.ui.geometry.Size(size.width*.22f,size.height*.07f))
    }
}
private val HARMONY_TASBIH_EDITOR_THEMES: List<Pair<String, String>> = listOf(
    "sirat" to "#1DB954", "charcoal" to "#333333", "sky" to "#00A8FF",
    "amethyst" to "#B158D6", "rose" to "#E91E63", "cobalt" to "#2B6DE6",
    "navy" to "#0F4C81", "violet" to "#6A4C93", "lime" to "#7CB342",
    "teal" to "#009688", "pine" to "#00796B", "olive" to "#3E5F3E",
    "sunflower" to "#FBC02D", "sand" to "#D4C4A8", "umber" to "#A16A3E",
    "wine" to "#880E4F", "mustard" to "#E5A824", "coral" to "#E57373",
    "crimson" to "#D81B60", "tangerine" to "#E64A19"
)
@Composable private fun TasbihEditor(
    list:List<Tasbih>, id:String?, onSave:(List<Tasbih>,String)->Unit,
    onCancel:()->Unit, strings:com.siratcompanion.android.i18n.Strings
){
    val colors=LocalThemeColors.current
    val old=list.firstOrNull{it.id==id}
    var name by remember(id){mutableStateOf(old?.name?:"")}
    var preset by remember(id){mutableStateOf(old?.themePresetId?:"sirat")}
    var bound by remember(id){mutableStateOf(old?.boundPrayerIds?.toSet()?:emptySet())}
    val green=Color(0xFF18C461)
    val bg=colors.cardDark
    val muted=colors.textMuted
    Column(Modifier.fillMaxWidth().background(bg)){
        Text(
            if(old==null) strings.t("new_tasbih_button") else strings.t("edit"),
            color=colors.textWhite,fontSize=24.sp,fontWeight=FontWeight.Bold,
            textAlign=TextAlign.Center,
            modifier=Modifier.fillMaxWidth().padding(top=10.dp,bottom=15.dp)
        )
        HorizontalDivider(color=Color(0xFFD8D9DC))
        Column(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=12.dp)){
            Text(strings.t("name"),color=muted,fontSize=15.sp,modifier=Modifier.padding(bottom=6.dp))
            OutlinedTextField(
                value=name,onValueChange={name=it},
                placeholder={Text("e.g. Evening Adhkar",color=colors.textMuted.copy(alpha=.65f))},
                singleLine=true,
                modifier=Modifier.fillMaxWidth().height(52.dp),
                shape=RoundedCornerShape(12.dp),
                colors=OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor=colors.tintSoft,focusedContainerColor=colors.tintSoft,
                    unfocusedTextColor=colors.textWhite,focusedTextColor=colors.textWhite,
                    unfocusedBorderColor=Color.Transparent,focusedBorderColor=green,
                    cursorColor=green
                )
            )
            Text("Bind to Prayers",color=muted,fontSize=15.sp,modifier=Modifier.padding(top=16.dp,bottom=8.dp))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                prayers.forEach{p->
                    val checked=p in bound
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                            .background(if(checked)green else colors.tintSoft)
                            .clickable{bound=if(checked)bound-p else bound+p}
                            .padding(vertical=7.dp),contentAlignment=Alignment.Center
                    ){Text(strings.t("prayer_$p"),color=if(checked)Color.White else colors.textWhite,fontSize=14.sp,maxLines=1)}
                }
            }
            Text("Tasbih Theme",color=muted,fontSize=15.sp,modifier=Modifier.padding(top=18.dp,bottom=10.dp))
            HARMONY_TASBIH_EDITOR_THEMES.chunked(6).forEach{row->
                Row(Modifier.fillMaxWidth().padding(bottom=12.dp),horizontalArrangement=Arrangement.SpaceBetween){
                    row.forEach{(themeId,hex)->
                        val selected=themeId==preset
                        Box(
                            Modifier.size(42.dp).clip(CircleShape)
                                .background(Color(android.graphics.Color.parseColor(hex)))
                                .border(if(selected)3.dp else 1.dp,if(selected)colors.textWhite else colors.borderSoft,CircleShape)
                                .clickable{preset=themeId}
                        )
                    }
                    repeat(6-row.size){Spacer(Modifier.size(42.dp))}
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Button(
                    onClick=onCancel,modifier=Modifier.weight(1f).height(50.dp),
                    shape=RoundedCornerShape(14.dp),
                    colors=ButtonDefaults.buttonColors(containerColor=colors.tintSoft)
                ){Text(strings.t("cancel"),color=colors.textWhite,fontSize=17.sp,fontWeight=FontWeight.Medium)}
                Button(
                    enabled=name.trim().isNotEmpty(),modifier=Modifier.weight(1f).height(50.dp),
                    shape=RoundedCornerShape(14.dp),
                    colors=ButtonDefaults.buttonColors(containerColor=green,disabledContainerColor=green.copy(alpha=.35f)),
                    onClick={
                        if(old==null){
                            val r=TasbihManager.addTasbih(list,name.trim(),preset)
                            onSave(TasbihManager.updateBinding(r.tasbihs,r.newId,bound.toList()),r.newId)
                        }else{
                            var n=TasbihManager.renameTasbih(list,old.id,name.trim(),preset)
                            n=TasbihManager.updateBinding(n,old.id,bound.toList())
                            onSave(n,old.id)
                        }
                    }
                ){Text(strings.t("save"),color=Color.White,fontSize=17.sp,fontWeight=FontWeight.Medium)}
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
@Composable private fun Confirm(title:String,text:String,onDismiss:()->Unit,onConfirm:()->Unit){AlertDialog(onDismissRequest=onDismiss,title={Text(title)},text={Text(text)},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}},confirmButton={Button(onClick=onConfirm){Text("OK")}})}

@Composable
private fun SelectorPill(
    modifier: Modifier,
    icon: String,
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    val colors = LocalThemeColors.current
    Row(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(colors.tintSoft)
            .border(1.dp, colors.borderSoft, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon.isNotEmpty()) {
            Text(icon, color = accent, fontSize = 20.sp)
        }
        Text(
            text = label,
            color = if (icon.isEmpty()) accent else colors.textWhite,
            fontSize = 12.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = if (icon.isEmpty()) 0.dp else 6.dp)
        )
        Text("⌄", color = accent, fontSize = 12.sp)
    }
}
@Composable private fun HarmonyBeadString(count:Int,target:Int,p:BeadColors,premium:Boolean,pulse:Int){
    var previousCount by remember { mutableIntStateOf(count) }
    var settledView by remember { mutableStateOf(TasbihManager.computeBeadView(Dhikr("","","","",target=target,count=count))) }
    val currentView=TasbihManager.computeBeadView(Dhikr("","","","",target=target,count=count))
    val travel=remember{Animatable(1f)}
    var travelling by remember { mutableStateOf(false) }
    var travelFromCount by remember { mutableIntStateOf(count) }

    LaunchedEffect(count,pulse){
        val incremented=count==previousCount+1
        if(incremented){
            // Keep the pre-increment layout settled while one physical bead travels.
            travelFromCount=previousCount
            travelling=true
            travel.stop()
            travel.snapTo(0f)
            travel.animateTo(1f,tween(TOP_TRANSFER_MS,easing=FastOutSlowInEasing))
            settledView=currentView
            travelling=false
        }else{
            travel.snapTo(1f)
            settledView=currentView
            travelling=false
        }
        previousCount=count
    }

    Canvas(Modifier.fillMaxSize()){
        val x=size.width*.52f
        val r=(size.width*.30f).coerceIn(28f,46f)
        val step=r*2.08f
        val topY=r
        val bottomY=size.height-r
        val doneHi=Color(0xFFA7F3C0)
        val doneBase=Color(0xFF4ADE80)
        val doneLo=Color(0xFF1E7A4E)
        drawLine(Color(0xFFB8B8B8),Offset(x,0f),Offset(x,size.height),3f)

        fun bead(c:Offset,alpha:Float=1f,scale:Float=1f,grey:Boolean=false,complete:Boolean=currentView.isComplete){
            val br=r*scale
            val hi=(if(grey)Color(0xFFD8D8D8) else if(complete)doneHi else Color(android.graphics.Color.parseColor(p.hi))).copy(alpha=alpha)
            val base=(if(grey)Color(0xFF9E9E9E) else if(complete)doneBase else Color(android.graphics.Color.parseColor(p.base))).copy(alpha=alpha)
            val lo=(if(grey)Color(0xFF686868) else if(complete)doneLo else Color(android.graphics.Color.parseColor(p.lo))).copy(alpha=alpha)
            if(premium) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha=alpha),hi,base,lo),Offset(c.x-br*.32f,c.y-br*.35f),br*1.35f),br,c)
            else drawCircle(base,br,c)
            drawCircle(Color.Black.copy(alpha=.16f*alpha),br,c,style=Stroke(1.5f))
        }

        val displayView=if(travelling) settledView else currentView
        displayView.topIds.take(MAX_TOP_BEADS).forEachIndexed{i,_ ->
            bead(Offset(x,topY+i*step),complete=displayView.isComplete)
        }
        val visibleBottom=displayView.bottomIds.take(MAX_BOTTOM_BEADS).let { ids ->
            if(travelling && ids.isNotEmpty()) ids.dropLast(1) else ids
        }
        visibleBottom.forEachIndexed{i,_ ->
            bead(Offset(x,bottomY-(visibleBottom.lastIndex-i)*step),grey=true,complete=false)
        }

        if(travelling){
            val progress=travel.value.coerceIn(0f,1f)
            val destinationIndex=(currentView.topIds.size-1).coerceIn(0,MAX_TOP_BEADS-1)
            val destinationY=topY+destinationIndex*step
            val easedX=x + kotlin.math.sin(progress*Math.PI).toFloat()*r*.55f
            val movingY=bottomY+(destinationY-bottomY)*progress
            val movingGrey=progress<0.35f
            bead(
                Offset(easedX,movingY),
                scale=1f+0.06f*kotlin.math.sin(progress*Math.PI).toFloat(),
                grey=movingGrey,
                complete=currentView.isComplete
            )
        }
    }
}
@Composable private fun PremiumBeads(count:Int,target:Int,p:BeadColors,pulse:Int){val s by animateFloatAsState(if(pulse%2==0)1f else 1.12f,label="beadPulse");Canvas(Modifier.fillMaxSize().padding(20.dp).scale(s)){drawBeads(count,target,p,true)}}
@Composable private fun ClassicBeads(count:Int,target:Int,p:BeadColors,pulse:Int){Canvas(Modifier.fillMaxSize().padding(20.dp)){drawBeads(count,target,p,false)}}
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBeads(count:Int,target:Int,p:BeadColors,premium:Boolean){val visible=target.coerceIn(1,11);val top=size.height*.08f;val bottom=size.height*.92f;val step=(bottom-top)/(visible-1).coerceAtLeast(1);val filled=((count.toFloat()/target.coerceAtLeast(1))*visible).toInt().coerceIn(0,visible);drawLine(Color.DarkGray,Offset(size.width/2,top),Offset(size.width/2,bottom),3f);for(i in 0 until visible){val r=(step*.28f).coerceIn(9f,24f);val c=Offset(size.width/2,top+i*step);val base=Color(android.graphics.Color.parseColor(if(i<filled)p.base else "#384152"));if(premium)drawCircle(Brush.radialGradient(listOf(Color(android.graphics.Color.parseColor(p.hi)),base,Color(android.graphics.Color.parseColor(p.lo))),c,r),r,c)else drawCircle(base,r,c);drawCircle(Color.White.copy(alpha=.25f),r,c,style=Stroke(1.5f))}}
private fun snapshotPrayerCount(list:List<Tasbih>,tasbihId:String,prayerId:String):List<Tasbih>{
    if(prayerId.isBlank()) return list
    return list.map{t->if(t.id!=tasbihId)t else t.copy(dhikrs=t.dhikrs.map{d->d.copy(liveCounts=d.liveCounts.orEmpty()+(prayerId to d.count))})}
}
private fun restorePrayerCount(list:List<Tasbih>,tasbihId:String,oldPrayer:String,newPrayer:String):List<Tasbih>{
    if(newPrayer.isBlank()) return list
    return list.map{t->if(t.id!=tasbihId)t else t.copy(dhikrs=t.dhikrs.map{d->
        var counts=d.liveCounts.orEmpty()
        if(oldPrayer.isNotBlank()) counts=counts+(oldPrayer to d.count)
        d.copy(count=counts[newPrayer]?:0,liveCounts=counts)
    })}
}
private fun nextPrayer(current:String,available:List<String>):String{if(available.isEmpty())return "";val i=available.indexOf(current);return available[(i+1).mod(available.size)]}
private fun localizedName(t:Tasbih,s:com.siratcompanion.android.i18n.Strings)=t.nameKey?.let(s::t)?:t.name
@androidx.annotation.RequiresPermission(android.Manifest.permission.VIBRATE)
private fun feedback(context: android.content.Context) {
    if (
        PreferencesHelper.getBoolean(StorageKeys.SOUND_ENABLED, true) &&
        SoundHelper.isSystemSoundEnabled()
    ) {
        SoundHelper.tick()
    }
    if (
        !PreferencesHelper.getBoolean(StorageKeys.VIBRATION_ENABLED, true) ||
        !SoundHelper.isSystemHapticsEnabled()
    ) return

    runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
        }
        if (Build.VERSION.SDK_INT >= 26) {
            vibrator?.vibrate(
                VibrationEffect.createOneShot(
                    12L,
                    VibrationEffect.DEFAULT_AMPLITUDE
                )
            )
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(12L)
        }
    }
}
