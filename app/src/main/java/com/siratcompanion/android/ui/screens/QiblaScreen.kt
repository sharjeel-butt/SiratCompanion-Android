package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.location.Declination
import com.siratcompanion.android.location.FALLBACK_LOCATION
import com.siratcompanion.android.location.LocationCache
import com.siratcompanion.android.qibla.OrientationReading
import com.siratcompanion.android.qibla.QiblaCalculator
import com.siratcompanion.android.qibla.QiblaSensorHelper
import com.siratcompanion.android.qibla.SensorAccuracy
import com.siratcompanion.android.ui.theme.LocalThemeColors
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun QiblaScreen(modifier: Modifier = Modifier) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    var city by remember { mutableStateOf(FALLBACK_LOCATION.cityName) }
    var latitude by remember { mutableStateOf(FALLBACK_LOCATION.latitude) }
    var longitude by remember { mutableStateOf(FALLBACK_LOCATION.longitude) }
    var reading by remember { mutableStateOf<OrientationReading?>(null) }
    var sensorAvailable by remember { mutableStateOf(true) }
    var showCalibration by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { LocationCache.load() }.getOrNull()?.let {
            latitude = it.latitude; longitude = it.longitude
            city = it.cityName.ifBlank { FALLBACK_LOCATION.cityName }
        }
    }
    val declination = remember(latitude, longitude) { runCatching { Declination.degreesAt(latitude, longitude) }.getOrDefault(0.0) }
    val bearing = remember(latitude, longitude) { QiblaCalculator.calculateBearing(latitude, longitude) }
    val distance = remember(latitude, longitude) { QiblaCalculator.calculateDistance(latitude, longitude) }
    DisposableEffect(latitude, longitude, declination) {
        sensorAvailable = QiblaSensorHelper.register(context, { declination }) { r ->
            reading = r
            if (r.accuracy == SensorAccuracy.UNRELIABLE) showCalibration = true
        }
        onDispose { QiblaSensorHelper.unregister() }
    }

    Box(modifier.fillMaxSize().background(colors.primaryGreen)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                Modifier
                    .padding(top = 20.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(androidx.compose.ui.graphics.Color.White)
                    .border(1.dp, androidx.compose.ui.graphics.Color(0xFFE2E2E2), RoundedCornerShape(22.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LocationPinIcon()
                Spacer(Modifier.size(9.dp))
                Text(
                    city.uppercase(),
                    color = androidx.compose.ui.graphics.Color(0xFF17171A),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(24.dp))
            HarmonyCompass(heading = reading?.heading ?: 0.0, bearing = bearing, enabled = reading != null)
            Spacer(Modifier.height(20.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.cardDark)
                    .border(1.dp, colors.borderSoft, RoundedCornerShape(16.dp)).padding(16.dp)
            ) {
                InfoRow(strings.t("qibla_direction"), "${bearing.toInt()}°", true)
                HorizontalDivider(color = colors.borderSoft)
                InfoRow(strings.t("device_heading"), "${(reading?.heading ?: 0.0).toInt()}°", false)
                HorizontalDivider(color = colors.borderSoft)
                InfoRow(strings.t("distance_to_kaaba"), if (distance < 1) "${(distance * 1000).toInt()} m" else "${distance.toInt()} km", true)
            }
            StatusCard(sensorAvailable, reading) { showCalibration = true }
            Spacer(Modifier.height(120.dp))
        }
        if (showCalibration) CalibrationOverlay { showCalibration = false }
    }
}

@Composable
private fun LocationPinIcon() {
    Canvas(Modifier.size(16.dp)) {
        val black = androidx.compose.ui.graphics.Color.Black
        val center = Offset(size.width / 2f, size.height * .38f)
        drawCircle(black, size.width * .27f, center)
        val tail = Path().apply {
            moveTo(size.width * .27f, size.height * .38f)
            quadraticBezierTo(size.width * .30f, size.height * .72f, size.width * .50f, size.height * .92f)
            quadraticBezierTo(size.width * .70f, size.height * .72f, size.width * .73f, size.height * .38f)
            close()
        }
        drawPath(tail, black)
        drawCircle(androidx.compose.ui.graphics.Color.White, size.width * .09f, center)
    }
}

@Composable
private fun InfoRow(label: String, value: String, accent: Boolean) {
    val colors = LocalThemeColors.current
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = colors.textMuted, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value, color = if (accent) colors.accentGold else colors.textWhite, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StatusCard(sensorAvailable: Boolean, reading: OrientationReading?, onCalibrate: () -> Unit) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val message = when {
        !sensorAvailable -> strings.t("sensor_unavailable")
        reading == null -> strings.t("qibla_calibrate_desc")
        !reading.isFlat -> strings.t("keep_device_flat")
        else -> strings.t("compass_ready")
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(12.dp)).background(colors.tintSubtle)
            .border(1.dp, colors.borderSoft, RoundedCornerShape(12.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (sensorAvailable && reading?.isFlat == true) "✓" else "!", color = colors.accentGold, fontWeight = FontWeight.Bold)
        Text(message, color = colors.textMuted, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
        if (sensorAvailable) Text(strings.t("qibla_calibrate_hint"), color = colors.accentGold, fontSize = 10.sp, modifier = Modifier.clickable(onClick = onCalibrate))
    }
}

@Composable
private fun HarmonyCompass(heading: Double, bearing: Double, enabled: Boolean) {
    val colors = LocalThemeColors.current
    Box(
        Modifier.size(280.dp).clip(CircleShape).background(colors.cardDark).border(2.dp, colors.borderSoft, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize().padding(12.dp)) {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(colors.borderStrong, r - 2f, c, style = Stroke(2f))
            for (deg in 0 until 360 step 15) {
                val rad = Math.toRadians(deg.toDouble())
                val outer = Offset(c.x + r * .92f * sin(rad).toFloat(), c.y - r * .92f * cos(rad).toFloat())
                val len = if (deg % 45 == 0) r * .09f else r * .05f
                val inner = Offset(c.x + (r * .92f - len) * sin(rad).toFloat(), c.y - (r * .92f - len) * cos(rad).toFloat())
                drawLine(if (deg % 45 == 0) colors.textMuted else colors.borderStrong, inner, outer, if (deg % 45 == 0) 2.5f else 1.5f)
            }
            rotate((bearing - heading).toFloat(), c) {
                val green = if (enabled) androidx.compose.ui.graphics.Color(0xFF18B85A) else colors.placeholder
                val cubeCenter = Offset(c.x, c.y - r * .70f)
                val dotCenter = c
                val cube = r * .105f

                drawLine(
                    color = green,
                    start = Offset(cubeCenter.x, cubeCenter.y + cube),
                    end = Offset(dotCenter.x, dotCenter.y - r * .09f),
                    strokeWidth = 5f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
                drawCircle(androidx.compose.ui.graphics.Color.White, r * .085f, dotCenter)
                drawCircle(green, r * .065f, dotCenter)

                val top = Offset(cubeCenter.x, cubeCenter.y - cube)
                val left = Offset(cubeCenter.x - cube, cubeCenter.y - cube * .45f)
                val bottomLeft = Offset(cubeCenter.x - cube * .72f, cubeCenter.y + cube * .70f)
                val bottom = Offset(cubeCenter.x, cubeCenter.y + cube)
                val bottomRight = Offset(cubeCenter.x + cube * .72f, cubeCenter.y + cube * .70f)
                val right = Offset(cubeCenter.x + cube, cubeCenter.y - cube * .45f)
                val cubePath = Path().apply {
                    moveTo(top.x, top.y); lineTo(left.x, left.y); lineTo(bottomLeft.x, bottomLeft.y)
                    lineTo(bottom.x, bottom.y); lineTo(bottomRight.x, bottomRight.y)
                    lineTo(right.x, right.y); close()
                }
                drawPath(cubePath, green, style = Stroke(width = 4f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawLine(color = green, start = top, end = bottom, strokeWidth = 3f)
                drawLine(color = green, start = left, end = cubeCenter, strokeWidth = 3f)
                drawLine(color = green, start = right, end = cubeCenter, strokeWidth = 3f)
            }
        }
        Text("N", color = colors.accentGold, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopCenter).padding(top = 15.dp))
        Text("S", color = colors.textMuted, fontSize = 18.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 15.dp))
        Text("W", color = colors.textMuted, fontSize = 18.sp, modifier = Modifier.align(Alignment.CenterStart).padding(start = 15.dp))
        Text("E", color = colors.textMuted, fontSize = 18.sp, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 15.dp))
    }
}

@Composable
private fun CalibrationOverlay(onDismiss: () -> Unit) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = .82f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(28.dp)) {
            Text("∞", color = colors.accentGold, fontSize = 86.sp, fontWeight = FontWeight.Light)
            Text(strings.t("qibla_calibrate_title"), color = androidx.compose.ui.graphics.Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(strings.t("qibla_calibrate_desc"), color = androidx.compose.ui.graphics.Color.White.copy(alpha = .78f), fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
            Text(strings.t("qibla_calibrate_skip"), color = androidx.compose.ui.graphics.Color.White, fontSize = 13.sp,
                modifier = Modifier.padding(top = 28.dp).clip(RoundedCornerShape(20.dp)).background(androidx.compose.ui.graphics.Color.White.copy(alpha = .12f)).clickable(onClick = onDismiss).padding(horizontal = 22.dp, vertical = 11.dp))
        }
    }
}


