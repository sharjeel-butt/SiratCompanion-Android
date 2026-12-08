package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.tasbih.Dhikr
import com.siratcompanion.android.tasbih.DhikrFields
import com.siratcompanion.android.ui.theme.TypographyHelper


@Composable
private fun HarmonyDhikrFieldLabel(text: String, color: Color) {
    Text(
        text = text,
        color = color,
        fontSize = 15.sp,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
fun TasbihDhikrEditor(existing: Dhikr?, onCancel: () -> Unit, onSave: (DhikrFields) -> Unit) {
    val strings = LocalStrings.current
    var arabic by remember(existing?.id) { mutableStateOf(existing?.arabic.orEmpty()) }
    var transliteration by remember(existing?.id) { mutableStateOf(existing?.transliteration.orEmpty()) }
    var translation by remember(existing?.id) { mutableStateOf(existing?.translation.orEmpty()) }
    var target by remember(existing?.id) { mutableStateOf(existing?.target?.toString() ?: "33") }
    val validTarget = target.toIntOrNull()?.takeIf { it in 1..9999 }
    val green = Color(0xFF18C461)
    val pageBg = Color(0xFFF6F7F9)
    val fieldBg = Color(0xFFE9EAEC)
    val muted = Color(0xFF7D8087)
    val placeholder = Color(0xFFB7B8BC)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = fieldBg,
        unfocusedContainerColor = fieldBg,
        disabledContainerColor = fieldBg,
        focusedBorderColor = Color.Transparent,
        unfocusedBorderColor = Color.Transparent,
        disabledBorderColor = Color.Transparent,
        cursorColor = green
    )
    Column(Modifier.fillMaxWidth().background(pageBg)) {
        Text(
            if(existing==null) strings.t("new_dhikr") else strings.t("edit_dhikr"),
            color=Color(0xFF15171B),fontSize=24.sp,fontWeight=FontWeight.Bold,
            textAlign=TextAlign.Center,
            modifier=Modifier.fillMaxWidth().padding(top=10.dp,bottom=15.dp)
        )
        HorizontalDivider(color=Color(0xFFD8D9DC))
        Column(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=12.dp)) {
            HarmonyDhikrFieldLabel(strings.t("arabic"), muted)
            OutlinedTextField(
                value=arabic,onValueChange={arabic=it},singleLine=true,
                placeholder={Text("سُبْحَانَ ٱللَّٰهِ",color=placeholder,fontFamily=TypographyHelper.getGeneralArabicFont(),textAlign=TextAlign.End,modifier=Modifier.fillMaxWidth())},
                textStyle=LocalTextStyle.current.copy(fontFamily=TypographyHelper.getGeneralArabicFont(),fontSize=20.sp,textAlign=TextAlign.End),
                modifier=Modifier.fillMaxWidth().height(52.dp),shape=RoundedCornerShape(12.dp),colors=fieldColors
            )
            HarmonyDhikrFieldLabel(strings.t("transliteration")+" (optional)", muted)
            OutlinedTextField(
                value=transliteration,onValueChange={transliteration=it},singleLine=true,
                placeholder={Text("e.g. SubhanAllah",color=placeholder)},
                modifier=Modifier.fillMaxWidth().height(52.dp),shape=RoundedCornerShape(12.dp),colors=fieldColors
            )
            HarmonyDhikrFieldLabel(strings.t("translation")+" (optional)", muted)
            OutlinedTextField(
                value=translation,onValueChange={translation=it},singleLine=true,
                placeholder={Text("e.g. Glory be to Allah",color=placeholder)},
                modifier=Modifier.fillMaxWidth().height(52.dp),shape=RoundedCornerShape(12.dp),colors=fieldColors
            )
            HarmonyDhikrFieldLabel(strings.t("target_count"), muted)
            OutlinedTextField(
                value=target,onValueChange={target=it.filter(Char::isDigit).take(4)},singleLine=true,
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),
                modifier=Modifier.fillMaxWidth().height(52.dp),shape=RoundedCornerShape(12.dp),colors=fieldColors
            )
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick=onCancel,modifier=Modifier.weight(1f).height(50.dp),shape=RoundedCornerShape(14.dp),
                    colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFE5E6E8))
                ){Text(strings.t("cancel"),color=Color(0xFF17191D),fontSize=17.sp,fontWeight=FontWeight.Medium)}
                Button(
                    enabled=arabic.isNotBlank() && validTarget!=null,
                    onClick={onSave(DhikrFields(arabic.trim(),transliteration.trim(),translation.trim(),validTarget!!))},
                    modifier=Modifier.weight(1f).height(50.dp),shape=RoundedCornerShape(14.dp),
                    colors=ButtonDefaults.buttonColors(containerColor=green,disabledContainerColor=green.copy(alpha=.35f))
                ){Text(strings.t("save"),color=Color.White,fontSize=17.sp,fontWeight=FontWeight.Medium)}
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
