package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.hijricalendar.*
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.ui.theme.LocalThemeColors
import java.time.LocalDate

@Composable
fun ObservedMonthStartsCard(items: List<ObservedMonthStart>, onAdd: () -> Unit, onEdit: (ObservedMonthStart) -> Unit, onDelete: (ObservedMonthStart) -> Unit) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).background(colors.cardDark, RoundedCornerShape(16.dp)).border(1.dp, colors.borderSoft, RoundedCornerShape(16.dp)).padding(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(R.drawable.ic_nav_calendar), null, tint = colors.accentGold, modifier = Modifier.size(16.dp))
            Text(strings.t("observed_month_starts"), color = colors.accentGold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, modifier = Modifier.weight(1f))
            Button(onClick = onAdd, modifier = Modifier.height(34.dp), shape = RoundedCornerShape(17.dp), colors = ButtonDefaults.buttonColors(containerColor = colors.accentGold, contentColor = colors.textOnAccent), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp)) { Text(strings.t("add"), fontSize = 12.sp) }
        }
        Text(strings.t("observed_month_starts_desc"), color = colors.textMuted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 10.dp))
        if (items.isEmpty()) Text(strings.t("no_observations"), color = colors.textMuted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
        else items.forEach { item ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).background(colors.tintSoft, RoundedCornerShape(10.dp)).border(1.dp, colors.borderSoft, RoundedCornerShape(10.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("${HIJRI_MONTH_NAMES.getOrElse(item.hijriMonth - 1) { item.hijriMonth.toString() }} ${item.hijriYear}", color = colors.textWhite, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("${item.gregorianStart} · ${item.authority} · ${item.region}", color = colors.textMuted, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                }
                IconButton(onClick = { onEdit(item) }, modifier = Modifier.size(32.dp)) { Icon(painterResource(R.drawable.ic_edit), strings.t("edit"), tint = colors.accentGold, modifier = Modifier.size(16.dp)) }
                IconButton(onClick = { onDelete(item) }, modifier = Modifier.size(32.dp)) { Icon(painterResource(R.drawable.ic_delete), strings.t("delete"), tint = Color(0xFFFF9800), modifier = Modifier.size(16.dp)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ObservationSheet(existing: ObservedMonthStart?, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val colors = LocalThemeColors.current; val strings = LocalStrings.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val today = LocalDate.now(); val current = HijriCalendarHelper.getHijriDate(today, 0); val initial = existing?.gregorianStart ?: today
    var hy by remember(existing) { mutableStateOf((existing?.hijriYear ?: current.year).toString()) }; var hm by remember(existing) { mutableStateOf((existing?.hijriMonth ?: current.month).toString()) }
    var gy by remember(existing) { mutableStateOf(initial.year.toString()) }; var gm by remember(existing) { mutableStateOf(initial.monthValue.toString()) }; var gd by remember(existing) { mutableStateOf(initial.dayOfMonth.toString()) }
    var authority by remember(existing) { mutableStateOf(existing?.authority.orEmpty()) }; var region by remember(existing) { mutableStateOf(existing?.region.orEmpty()) }; var confirmed by remember(existing) { mutableStateOf(existing?.confirmed ?: true) }; var error by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.cardDark, dragHandle = { Box(Modifier.padding(top = 10.dp, bottom = 16.dp).size(44.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(colors.overlayDimSoft)) }) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).background(colors.tintSoft, RoundedCornerShape(12.dp)).border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_nav_calendar), null, tint = colors.accentGold, modifier = Modifier.size(20.dp)) }
                Text(if (existing == null) strings.t("add_observation") else strings.t("edit_observation"), color = colors.textWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            HorizontalDivider(Modifier.fillMaxWidth(.9f).align(Alignment.CenterHorizontally).padding(top = 16.dp), color = colors.borderSoft)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                SectionLabel(strings.t("hijri_month")); NumericRow(listOf(strings.t("year") to hy, strings.t("month") to hm), listOf({ hy = it }, { hm = it }))
                SectionLabel(strings.t("gregorian_month_start")); NumericRow(listOf(strings.t("year") to gy, strings.t("month") to gm, strings.t("day") to gd), listOf({ gy = it }, { gm = it }, { gd = it }))
                ParityTextField(authority, { authority = it }, strings.t("observation_authority"), strings.t("observation_authority_hint"))
                ParityTextField(region, { region = it }, strings.t("observation_region"), strings.t("observation_region_hint"))
                Row(Modifier.fillMaxWidth().height(52.dp).background(colors.tintSoft, RoundedCornerShape(10.dp)).border(1.dp, colors.borderSoft, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { Text(strings.t("observation_confirmed"), color = colors.textWhite, fontSize = 14.sp, modifier = Modifier.weight(1f)); Switch(confirmed, { confirmed = it }) }
                if (error.isNotBlank()) Text(error, color = Color(0xFFFF9800), fontSize = 12.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(12.dp), border = androidx.compose.foundation.BorderStroke(1.dp, colors.borderSoft)) { Text(strings.t("cancel"), color = colors.textWhite) }
                    Button(onClick = { val value = runCatching { ObservedMonthStart(hy.toInt(), hm.toInt(), LocalDate.of(gy.toInt(), gm.toInt(), gd.toInt()), authority.trim(), region.trim(), confirmed, existing?.recordedAtEpochMs ?: System.currentTimeMillis()) }.getOrNull(); if (value == null || authority.isBlank() || region.isBlank()) error = strings.t("observation_invalid") else ObservedMonthStartStorage.upsert(value).onSuccess { HijriObservationRefresh.refresh(context); onSaved() }.onFailure { error = it.message.orEmpty() } }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = colors.accentGold, contentColor = colors.textOnAccent)) { Text(strings.t("save"), fontWeight = FontWeight.Bold) }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable private fun SectionLabel(text: String) { val c = LocalThemeColors.current; Text(text, color = c.textMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
@Composable private fun ParityTextField(value: String, onChange: (String) -> Unit, label: String, hint: String) { val c = LocalThemeColors.current; Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { SectionLabel(label); OutlinedTextField(value, onChange, modifier = Modifier.fillMaxWidth(), placeholder = { Text(hint, color = c.textMuted) }, singleLine = true, shape = RoundedCornerShape(10.dp)) } }
@Composable private fun NumericRow(fields: List<Pair<String, String>>, changes: List<(String) -> Unit>) { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { fields.forEachIndexed { index, field -> Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) { Text(field.first, fontSize = 11.sp, color = LocalThemeColors.current.textMuted); OutlinedTextField(field.second, { changes[index](it.filter(Char::isDigit)) }, singleLine = true, shape = RoundedCornerShape(10.dp), textStyle = LocalTextStyle.current.copy(textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)) } } }

}
