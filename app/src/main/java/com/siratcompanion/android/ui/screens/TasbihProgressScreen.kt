package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.tasbih.Tasbih
import com.siratcompanion.android.ui.theme.LocalThemeColors

@Composable
fun TasbihProgressScreen(tasbihs: List<Tasbih>, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val today = com.siratcompanion.android.tasbih.TasbihManager.todayKey()
    Column(modifier.fillMaxSize().background(colors.primaryGreen).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹", color = colors.textWhite, fontSize = 24.sp) }
            Text(strings.t("tasbih_progress"), color = colors.textWhite, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        val todayTotal = tasbihs.sumOf { t -> t.dhikrs.sumOf { it.dailyTotal ?: it.count } }
        val lifetime = tasbihs.sumOf { it.lifetimeCount }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SummaryCard(strings.t("today"), todayTotal, Modifier.weight(1f))
            SummaryCard(strings.t("lifetime"), lifetime, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(tasbihs, key = { it.id }) { tasbih ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.cardDark).padding(14.dp)) {
                    Text(tasbih.nameKey?.let(strings::t) ?: tasbih.name, color = colors.textWhite, fontWeight = FontWeight.Bold)
                    Text("${tasbih.lifetimeCount} ${strings.t("total_on_tasbih")}", color = colors.textMuted, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    tasbih.dhikrs.forEach { d ->
                        val count = d.dailyTotal ?: d.count
                        val progress = (count.toFloat() / d.target.coerceAtLeast(1)).coerceIn(0f, 1f)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(d.transliterationKey?.let(strings::t) ?: d.transliteration, color = colors.textWhite, fontSize = 12.sp)
                            Text("$count/${d.target}", color = colors.textMuted, fontSize = 12.sp)
                        }
                        LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth(), color = colors.accentGold)
                        Spacer(Modifier.height(8.dp))
                    }
                    val todayLog = tasbih.history.firstOrNull { it.dateKey == today }
                    if (todayLog != null) Text("${todayLog.dhikrCounts.sumOf { it.count }} ${strings.t("today")}", color = colors.accentGold, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable private fun SummaryCard(label: String, value: Int, modifier: Modifier) {
    val colors = LocalThemeColors.current
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(colors.cardDark).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), color = colors.accentGold, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(label, color = colors.textMuted, fontSize = 12.sp)
    }
}
