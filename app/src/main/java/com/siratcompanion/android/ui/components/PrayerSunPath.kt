package com.siratcompanion.android.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.siratcompanion.android.core.ClockFormatHelper
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.prayer.PrayerModel
import com.siratcompanion.android.ui.theme.LocalIsDark
import com.siratcompanion.android.ui.theme.LocalThemeColors
import kotlinx.coroutines.delay
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.sin

/** Compose port of HarmonyOS PrayerSunPath.ets. */
@Composable
fun PrayerSunPath(
    prayers: List<PrayerModel>,
    sunriseTime: String,
    sunsetTime: String,
    imsakTime: String,
    firstThirdTime: String,
    midnightTime: String,
    lastThirdTime: String,
    showImsakGuide: Boolean,
    showFirstThirdGuide: Boolean,
    showMidnightGuide: Boolean,
    showLastThirdGuide: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val isDark = LocalIsDark.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    // Observe both preference writes and the cross-tab refresh tick here, at the
    // actual Canvas owner. This avoids relying on a parent screen retaining and
    // forwarding fresh booleans after navigation between tabs.
    val preferencesRevision = PreferencesHelper.revision
    val tabRefreshTick = AppState.version(StorageKeys.TAB_REFRESH_TICK)
    @Suppress("UNUSED_VARIABLE")
    val visibilityRevision = preferencesRevision + tabRefreshTick
    val effectiveShowImsak = PreferencesHelper.getBoolean(StorageKeys.SHOW_IMSAK_SUNPATH, showImsakGuide)
    val effectiveShowFirstThird = PreferencesHelper.getBoolean(StorageKeys.SHOW_FIRST_THIRD_SUNPATH, showFirstThirdGuide)
    val effectiveShowMidnight = PreferencesHelper.getBoolean(StorageKeys.SHOW_MIDNIGHT_SUNPATH, showMidnightGuide)
    val effectiveShowLastThird = PreferencesHelper.getBoolean(StorageKeys.SHOW_LAST_THIRD_SUNPATH, showLastThirdGuide)
    var tickerMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            tickerMillis = System.currentTimeMillis()
            delay(500)
        }
    }

    val required = listOf("fajr", "dhuhr", "asr", "maghrib", "isha")
        .mapNotNull { id -> prayers.firstOrNull { it.id.equals(id, true) } }
    if (required.size < 5 || required.any { parseMinutes(it.time) == null }) return

    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(384.dp)
            .shadow(12.dp, shape, ambientColor = colors.shadowCard, spotColor = colors.shadowCard)
            .clip(shape)
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, shape)
    ) {
        Canvas(
            modifier = Modifier.fillMaxSize()
        ) {
            val w = size.width
            val h = size.height
            val edge = 12.dp.toPx()
            val baseY = 220.dp.toPx()
            val archH = 90.dp.toPx()
            val arcW = w - edge * 2f
            fun logicalX(minutes: Int): Float = edge + (minutes.coerceIn(0, 1439) / 1440f) * arcW
            fun screenX(minutes: Int): Float {
                val x = logicalX(minutes)
                return if (rtl) w - x else x
            }
            fun yForX(logical: Float): Float {
                val p = ((logical - edge) / arcW).coerceIn(0f, 1f)
                return baseY - archH * sin(PI.toFloat() * p)
            }
            fun point(minutes: Int): Offset {
                val lx = logicalX(minutes)
                return Offset(if (rtl) w - lx else lx, yForX(lx))
            }

            drawRect(
                brush = Brush.verticalGradient(
                    colors = if (isDark) listOf(
                        Color(0xFF0B132B), Color(0xFF1C2541), colors.cardDark
                    ) else listOf(
                        Color(0xFFE0F2FE), Color.White, colors.cardDark
                    ),
                    endY = h
                )
            )

            if (isDark) {
                val starCount = (w * 0.4f).toInt().coerceAtLeast(1)
                for (i in 0 until starCount) {
                    val x = ((i * 73 + 17) % 997) / 997f * w
                    val y = ((i * 47 + 19) % 719) / 719f * h * 0.85f
                    val radius = 0.5f + ((i * 29) % 150) / 100f
                    val alpha = 0.2f + ((i * 31) % 60) / 100f
                    drawCircle(Color.White.copy(alpha = alpha), radius = radius, center = Offset(x, y))
                }
            }

            val arc = Path()
            for (i in 0..96) {
                val lx = edge + arcW * i / 96f
                val p = Offset(if (rtl) w - lx else lx, yForX(lx))
                if (i == 0) arc.moveTo(p.x, p.y) else arc.lineTo(p.x, p.y)
            }
            drawPath(
                arc,
                color = if (isDark) Color(0xFFA5B8CC) else Color(0xFF7B8FA3),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )

            for (hour in 0..24) {
                val x = if (hour == 24) screenX(1439) else screenX(hour * 60)
                val len = if (hour % 3 == 0) 6.dp.toPx() else 4.dp.toPx()
                drawLine(
                    color = colors.textMuted.copy(alpha = 0.4f),
                    start = Offset(x, baseY + 6.dp.toPx()),
                    end = Offset(x, baseY + 6.dp.toPx() + len),
                    strokeWidth = 1.dp.toPx()
                )
            }

            val tickerInstant = java.time.Instant.ofEpochMilli(tickerMillis)
                .atZone(java.time.ZoneId.systemDefault())
                .toLocalTime()
            val nowMinutes = tickerInstant.hour * 60 + tickerInstant.minute
            val ticker = point(nowMinutes)
            if (!isDark) {
                drawCircle(Color(0x33FFD36A), 45.dp.toPx(), ticker)
                drawCircle(Color(0xFFFFD700), 7.dp.toPx(), ticker)
            }

            val prayerMinutes = required.map { parseMinutes(it.time) ?: 0 }
            val active = prayerMinutes.indexOfLast { it <= nowMinutes }
            required.forEachIndexed { index, prayer ->
                val minutes = prayerMinutes[index]
                val p = point(minutes)
                val activePrayer = index == active
                val leaderTop = p.y - listOf(30, 70, 55, 40, 30)[index].dp.toPx() - 12.dp.toPx()
                drawLine(
                    color = if (activePrayer) colors.accentGold else colors.textMuted.copy(alpha = 0.65f),
                    start = Offset(p.x, leaderTop),
                    end = Offset(p.x, p.y - 12.dp.toPx()),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx()))
                )
                if (activePrayer) drawCircle(colors.accentGold.copy(alpha = 0.22f), 14.dp.toPx(), p)
                drawCircle(
                    if (activePrayer) colors.accentGold else colors.textMuted,
                    if (activePrayer) 7.dp.toPx() else 6.dp.toPx(),
                    p
                )
                drawLabel(
                    x = p.x,
                    labelY = leaderTop - 22.dp.toPx(),
                    timeY = leaderTop - 4.dp.toPx(),
                    label = prayerLabel(prayer, strings::t),
                    time = ClockFormatHelper.reformat(prayer.time),
                    color = if (activePrayer) colors.accentGold else colors.textWhite,
                    density = density.density,
                    bold = activePrayer
                )
            }

            fun horizon(time: String, key: String) {
                val minutes = parseMinutes(time) ?: return
                val p = point(minutes)
                drawCircle(colors.statusExpress, 7.dp.toPx(), p, style = Stroke(2.dp.toPx()))
                drawCircle(colors.statusExpress, 3.dp.toPx(), p)
                drawLine(colors.statusExpress, Offset(p.x, p.y + 10.dp.toPx()), Offset(p.x, 246.dp.toPx()), 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
                drawLabel(p.x, 274.dp.toPx(), 286.dp.toPx(), strings.t(key), ClockFormatHelper.reformat(time), colors.statusExpress, density.density, true)
            }
            horizon(sunriseTime, "timing_sunrise")
            horizon(sunsetTime, "timing_sunset")

            fun guide(time: String, key: String, visible: Boolean) {
                if (!visible) return
                val minutes = parseMinutes(time) ?: return
                val x = screenX(minutes)
                drawLine(colors.textMuted.copy(alpha = 0.55f), Offset(x, 0f), Offset(x, 300.dp.toPx()), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())))
                drawLabel(x, 318.dp.toPx(), 330.dp.toPx(), strings.t(key), ClockFormatHelper.reformat(time), colors.accentGold, density.density, true)
            }
            guide(imsakTime, "timing_imsak", effectiveShowImsak)
            guide(firstThirdTime, "timing_first_third", effectiveShowFirstThird)
            guide(midnightTime, "timing_midnight", effectiveShowMidnight)
            guide(lastThirdTime, "timing_last_third", effectiveShowLastThird)

            drawLine(colors.categoryAppearance, Offset(ticker.x, ticker.y + 7.dp.toPx()), Offset(ticker.x, 344.dp.toPx()), 2.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
            drawCircle(colors.categoryAppearance, 5.dp.toPx(), ticker)
            drawCircle(colors.categoryAppearance, 8.dp.toPx(), ticker, style = Stroke(1.5.dp.toPx()))
            drawLabel(
                ticker.x,
                356.dp.toPx(),
                376.dp.toPx(),
                strings.t("sun_path_we_are_here"),
                ClockFormatHelper.formatMinutes(nowMinutes),
                colors.categoryAppearance,
                density.density,
                true
            )
        }
    }
}

private fun parseMinutes(value: String): Int? {
    if (value.isBlank() || value == "--:--") return null
    val parts = value.trim().split(Regex("\\s+"), limit = 2)
    val hm = parts[0].split(":")
    if (hm.size != 2) return null
    var hour = hm[0].toIntOrNull() ?: return null
    val minute = hm[1].toIntOrNull() ?: return null
    if (parts.size == 2) {
        when (parts[1].uppercase()) {
            "PM" -> if (hour != 12) hour += 12
            "AM" -> if (hour == 12) hour = 0
        }
    }
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour * 60 + minute
}

private fun prayerLabel(prayer: PrayerModel, translate: (String) -> String): String = when {
    prayer.name.equals("Jummah", true) -> translate("prayer_jummah")
    prayer.id.equals("fajr", true) -> translate("prayer_fajr")
    prayer.id.equals("dhuhr", true) -> translate("prayer_dhuhr")
    prayer.id.equals("asr", true) -> translate("prayer_asr")
    prayer.id.equals("maghrib", true) -> translate("prayer_maghrib")
    prayer.id.equals("isha", true) -> translate("prayer_isha")
    else -> prayer.name
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLabel(
    x: Float,
    labelY: Float,
    timeY: Float,
    label: String,
    time: String,
    color: Color,
    density: Float,
    bold: Boolean
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        this.color = color.toArgb()
        typeface = if (bold) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
    }
    drawContext.canvas.nativeCanvas.apply {
        paint.textSize = 11f * density
        drawText(label, x, labelY, paint)
        paint.textSize = 9f * density
        paint.typeface = android.graphics.Typeface.DEFAULT
        drawText(time, x, timeY, paint)
    }
}

private fun Color.toArgb(): Int = android.graphics.Color.argb(
    (alpha * 255).toInt(),
    (red * 255).toInt(),
    (green * 255).toInt(),
    (blue * 255).toInt()
)
