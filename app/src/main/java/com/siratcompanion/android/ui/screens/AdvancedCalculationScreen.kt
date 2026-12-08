package com.siratcompanion.android.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.prayer.CalculationMethod
import com.siratcompanion.android.prayer.DEFAULT_ADVANCED_CALC
import com.siratcompanion.android.prayer.HighLatitudeRule
import com.siratcompanion.android.prayer.MidnightMethod
import com.siratcompanion.android.prayer.PolarResolution
import com.siratcompanion.android.prayer.RoundingMethod
import com.siratcompanion.android.prayer.Shafaq
import com.siratcompanion.android.settings.SettingsHelper
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.ThemeColors

private enum class AdvancedSheet { ROUNDING, MIDNIGHT, HIGH_LATITUDE, POLAR, SHAFAQ }

private data class AdvancedOption(val id: String, val label: String, val selected: Boolean)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedCalculationScreen(modifier: Modifier = Modifier) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    var settings by remember { mutableStateOf(DEFAULT_ADVANCED_CALC) }
    var highLatRule by remember { mutableStateOf(HighLatitudeRule.NONE) }
    var calcMethod by remember { mutableStateOf(CalculationMethod.KARACHI) }
    var activeSheet by remember { mutableStateOf<AdvancedSheet?>(null) }

    LaunchedEffect(Unit) {
        settings = SettingsHelper.getAdvancedCalcSettings()
        highLatRule = SettingsHelper.getHighLatRule()
        calcMethod = SettingsHelper.loadAll().method
        if (calcMethod == CalculationMethod.JAFARI || calcMethod == CalculationMethod.TEHRAN) {
            settings = settings.copy(midnight = MidnightMethod.JAFARI)
        }
    }

    val midnightLocked = calcMethod == CalculationMethod.JAFARI || calcMethod == CalculationMethod.TEHRAN
    val shafaqApplicable = calcMethod == CalculationMethod.MOONSIGHTING_COMMITTEE

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
    ) {
        val tablet = maxWidth >= 600.dp
        val pagePadding = if (tablet) 28.dp else 16.dp
        val contentModifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = pagePadding, vertical = 20.dp)

        if (tablet) {
            Row(contentModifier, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdvancedSettingCard(
                        strings.t("rounding_method"), strings.t("rounding_method_desc"),
                        roundingLabel(settings.rounding, strings::t), colors
                    ) { activeSheet = AdvancedSheet.ROUNDING }
                    AdvancedSettingCard(
                        strings.t("high_latitude"), strings.t("high_latitude_desc"),
                        SettingsHelper.getHighLatRuleLabel(highLatRule, strings::t), colors
                    ) { activeSheet = AdvancedSheet.HIGH_LATITUDE }
                    AdvancedSettingCard(
                        strings.t("shafaq"), strings.t("shafaq_desc"),
                        shafaqLabel(settings.shafaq, strings::t), colors,
                        enabled = shafaqApplicable,
                        unavailable = if (shafaqApplicable) null else strings.t("shafaq_method_unavailable")
                    ) { activeSheet = AdvancedSheet.SHAFAQ }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdvancedSettingCard(
                        strings.t("midnight_method"), strings.t("midnight_method_desc"),
                        if (midnightLocked) strings.t("midnight_jafari") else midnightLabel(settings.midnight, strings::t),
                        colors, enabled = !midnightLocked
                    ) { activeSheet = AdvancedSheet.MIDNIGHT }
                    AdvancedSettingCard(
                        strings.t("polar_resolution"), strings.t("polar_resolution_desc"),
                        polarLabel(settings.polarResolution, strings::t), colors
                    ) { activeSheet = AdvancedSheet.POLAR }
                }
            }
        } else {
            Column(contentModifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AdvancedSettingCard(strings.t("rounding_method"), strings.t("rounding_method_desc"), roundingLabel(settings.rounding, strings::t), colors) { activeSheet = AdvancedSheet.ROUNDING }
                AdvancedSettingCard(strings.t("midnight_method"), strings.t("midnight_method_desc"), if (midnightLocked) strings.t("midnight_jafari") else midnightLabel(settings.midnight, strings::t), colors, enabled = !midnightLocked) { activeSheet = AdvancedSheet.MIDNIGHT }
                AdvancedSettingCard(strings.t("high_latitude"), strings.t("high_latitude_desc"), SettingsHelper.getHighLatRuleLabel(highLatRule, strings::t), colors) { activeSheet = AdvancedSheet.HIGH_LATITUDE }
                AdvancedSettingCard(strings.t("polar_resolution"), strings.t("polar_resolution_desc"), polarLabel(settings.polarResolution, strings::t), colors) { activeSheet = AdvancedSheet.POLAR }
                AdvancedSettingCard(strings.t("shafaq"), strings.t("shafaq_desc"), shafaqLabel(settings.shafaq, strings::t), colors, enabled = shafaqApplicable, unavailable = if (shafaqApplicable) null else strings.t("shafaq_method_unavailable")) { activeSheet = AdvancedSheet.SHAFAQ }
            }
        }
    }

    activeSheet?.let { sheet ->
        val options = optionsFor(sheet, settings.rounding, settings.midnight, highLatRule, settings.polarResolution, settings.shafaq, strings::t)
        ModalBottomSheet(
            onDismissRequest = { activeSheet = null },
            containerColor = colors.cardDark,
            contentColor = colors.textWhite,
            scrimColor = colors.overlayDim,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            AdvancedPickerSheet(
                title = sheetTitle(sheet, strings::t), options = options, colors = colors,
                cancel = strings.t("cancel"), onCancel = { activeSheet = null }
            ) { selected ->
                when (sheet) {
                    AdvancedSheet.ROUNDING -> RoundingMethod.fromValue(selected)?.let { value ->
                        SettingsHelper.saveRounding(value); settings = settings.copy(rounding = value)
                    }
                    AdvancedSheet.MIDNIGHT -> MidnightMethod.fromValue(selected)?.let { value ->
                        SettingsHelper.saveMidnight(value); settings = settings.copy(midnight = value)
                    }
                    AdvancedSheet.HIGH_LATITUDE -> HighLatitudeRule.fromValue(selected).let { value ->
                        SettingsHelper.saveHighLatRule(value); highLatRule = value
                    }
                    AdvancedSheet.POLAR -> PolarResolution.fromValue(selected)?.let { value ->
                        SettingsHelper.savePolarResolution(value); settings = settings.copy(polarResolution = value)
                    }
                    AdvancedSheet.SHAFAQ -> Shafaq.fromValue(selected)?.let { value ->
                        SettingsHelper.saveShafaq(value); settings = settings.copy(shafaq = value)
                    }
                }
                activeSheet = null
            }
        }
    }
}

@Composable
private fun AdvancedSettingCard(title: String, description: String, value: String, colors: ThemeColors, enabled: Boolean = true, unavailable: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.55f)
            .testTag("advanced_${title.hashCode()}")
            .clip(RoundedCornerShape(12.dp))
            .background(colors.tintSubtle)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(16.dp, 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.textWhite, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (description.isNotBlank()) Text(description, color = colors.textMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp), maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(value, color = if (enabled) colors.accentGold else colors.textMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            unavailable?.let { Text(it, color = colors.textMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        if (enabled) Text("›", color = colors.accentGold.copy(alpha = 0.7f), fontSize = 22.sp, modifier = Modifier.padding(start = 12.dp))
    }
}
@Composable
private fun AdvancedPickerSheet(
    title: String,
    options: List<AdvancedOption>,
    colors: ThemeColors,
    cancel: String,
    onCancel: () -> Unit,
    onSelect: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(title, color = colors.textWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp))
        HorizontalDivider(color = colors.borderSoft)
        Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            options.forEach { option ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (option.selected) colors.tintSoft else Color.Transparent, RoundedCornerShape(12.dp))
                        .clickable { onSelect(option.id) }
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .width(20.dp)
                            .height(20.dp)
                            .border(2.dp, if (option.selected) colors.accentGold else colors.textMuted, CircleShape)
                            .padding(4.dp)
                    ) {
                        if (option.selected) Box(Modifier.fillMaxSize().background(colors.accentGold, CircleShape))
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(option.label, color = if (option.selected) colors.accentGold else colors.textWhite, fontSize = 15.sp, fontWeight = if (option.selected) FontWeight.Bold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(4.dp))
            }
        }
        Text(
            cancel,
            color = colors.textWhite,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 24.dp)
                .background(colors.tintSoft, RoundedCornerShape(12.dp))
                .clickable(onClick = onCancel)
                .padding(vertical = 14.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

private fun optionsFor(sheet: AdvancedSheet, rounding: RoundingMethod, midnight: MidnightMethod, highLat: HighLatitudeRule, polar: PolarResolution, shafaq: Shafaq, t: (String) -> String): List<AdvancedOption> = when (sheet) {
    AdvancedSheet.ROUNDING -> RoundingMethod.entries.map { AdvancedOption(it.value, roundingLabel(it, t), it == rounding) }
    AdvancedSheet.MIDNIGHT -> MidnightMethod.entries.map { AdvancedOption(it.value, midnightLabel(it, t), it == midnight) }
    AdvancedSheet.HIGH_LATITUDE -> listOf(HighLatitudeRule.NONE, HighLatitudeRule.MIDDLE_OF_NIGHT, HighLatitudeRule.ONE_SEVENTH, HighLatitudeRule.ANGLE_BASED).map { AdvancedOption(it.value, SettingsHelper.getHighLatRuleLabel(it, t), it == highLat) }
    AdvancedSheet.POLAR -> PolarResolution.entries.map { AdvancedOption(it.value, polarLabel(it, t), it == polar) }
    AdvancedSheet.SHAFAQ -> Shafaq.entries.map { AdvancedOption(it.value, shafaqLabel(it, t), it == shafaq) }
}

private fun sheetTitle(sheet: AdvancedSheet, t: (String) -> String) = t(when (sheet) {
    AdvancedSheet.ROUNDING -> "rounding_method"; AdvancedSheet.MIDNIGHT -> "midnight_method"; AdvancedSheet.HIGH_LATITUDE -> "high_latitude"; AdvancedSheet.POLAR -> "polar_resolution"; AdvancedSheet.SHAFAQ -> "shafaq"
})
private fun roundingLabel(value: RoundingMethod, t: (String) -> String) = t(when (value) { RoundingMethod.UP -> "rounding_up"; RoundingMethod.NONE -> "rounding_none"; else -> "rounding_nearest" })
private fun midnightLabel(value: MidnightMethod, t: (String) -> String) = if (value == MidnightMethod.STANDARD) "${t("midnight_standard")} (${t("midnight_standard_desc")})" else t("midnight_jafari")
private fun polarLabel(value: PolarResolution, t: (String) -> String) = when (value) { PolarResolution.AQRAB_BALAD -> t("polar_aqrab_balad"); PolarResolution.AQRAB_YAUM -> t("polar_aqrab_yaum"); else -> "${t("polar_unresolved")} (${t("polar_unresolved_desc")})" }
private fun shafaqLabel(value: Shafaq, t: (String) -> String) = when (value) { Shafaq.AHMER -> t("shafaq_ahmer"); Shafaq.ABYAD -> t("shafaq_abyad"); else -> "${t("shafaq_general")} (${t("shafaq_general_desc")})" }
