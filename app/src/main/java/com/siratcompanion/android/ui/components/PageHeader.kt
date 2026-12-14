package com.siratcompanion.android.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.i18n.L
import com.siratcompanion.android.prayer.AsrShadowRule
import com.siratcompanion.android.prayer.CalculationMethod
import com.siratcompanion.android.settings.CalculationSource
import com.siratcompanion.android.settings.SettingsHelper
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.ThemeColors
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/**
 * Shared page header used by the Home and Prayer pages.
 *
 * Contains:
 *  - Hijri-date pill
 *  - Location pill
 *  - Current-prayer / Next-prayer card
 *  - Calculation convention pills
 *  - Ramadan fasting-window row
 */
@Composable
fun PageHeader(
    currentLanguage: String = "en",
    hijriDateString: String = "",
    currentLocation: String = "",
    isLoadingLocation: Boolean = true,
    todayCurrentPrayerName: String = "â€”",
    todayCurrentPrayerTime: String = "--:--",
    todayNextPrayerName: String = "â€”",
    todayNextPrayerTime: String = "--:--",
    nextPrayerCountdown: String = "--:--:--",
    currentPrayerValidUntil: String = "",
    currentPrayerPreferredUntil: String = "",
    currentPrayerValidUntilTomorrow: Boolean = false,
    calcMethod: CalculationMethod = CalculationMethod.KARACHI,
    asrRule: AsrShadowRule = AsrShadowRule.STANDARD,
    calcSource: CalculationSource = CalculationSource.LOCAL,
    showCalcPills: Boolean = true,
    isRamadan: Boolean = false,
    fastingEndTime: String = "",
    formatTime: (String) -> String = { it },
    onOpenLocationSettings: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenRamadanDetails: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val isRtl = L.isRtlLang(currentLanguage)

    val t: (String) -> String = remember(currentLanguage) {
        { key: String ->
            L.get(key, currentLanguage)
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("page_header")
            .background(colors.primaryGreen)
            .padding(horizontal = 16.dp)
    ) {
        HeaderIdentitySection(
            colors = colors,
            hijriDateString = hijriDateString,
            currentLocation = currentLocation,
            isLoadingLocation = isLoadingLocation,
            isRtl = isRtl,
            onOpenLocationSettings = onOpenLocationSettings
        )

        when {
            isRamadan -> {
                FastingWindowRow(
                    colors = colors,
                    fastingEndsAtLabel = t("fasting_ends_at"),
                    fastingEndTime = formatTimeSafely(
                        value = fastingEndTime,
                        formatter = formatTime
                    ),
                    detailsLabel = t("details_view"),
                    isRtl = isRtl,
                    onClick = onOpenRamadanDetails
                )
            }

            showCalcPills -> {
                CalculationPillsRow(
                    colors = colors,
                    currentLanguage = currentLanguage,
                    calcMethod = calcMethod,
                    asrRule = asrRule,
                    calcSource = calcSource,
                    onOpenSettings = onOpenSettings
                )
            }
        }
                if (todayNextPrayerName != "â€”" || nextPrayerCountdown != "--:--:--") {
            CurrentNextPrayerCard(
                colors = colors,
                currentPrayerLabel = t("current_prayer"),
                currentPrayerName = translateEventName(
                    raw = todayCurrentPrayerName,
                    translate = t
                ),
                currentPrayerTime = formatTimeSafely(
                    value = todayCurrentPrayerTime,
                    formatter = formatTime
                ),

                currentPrayerValidUntil = formatTimeSafely(
                    value = currentPrayerValidUntil,
                    formatter = formatTime
                ),
                currentPrayerPreferredUntil = formatTimeSafely(
                    value = currentPrayerPreferredUntil,
                    formatter = formatTime
                ),
                currentPrayerValidUntilTomorrow = currentPrayerValidUntilTomorrow,

                nextPrayerLabel = t("next_prayer"),
                nextPrayerName = translateEventName(
                    raw = todayNextPrayerName,
                    translate = t
                ),

                nextPrayerTime = formatTimeSafely(
                    value = todayNextPrayerTime,
                    formatter = formatTime
                ),
                nextPrayerCountdown = nextPrayerCountdown,
                remainingLabel = t("remaining"),
                translate = t
            )
        }
    }
    }
}

// ============================================================
// ROW 1: HIJRI DATE + LOCATION
// ============================================================

@Composable
private fun HeaderIdentitySection(
    colors: ThemeColors,
    hijriDateString: String,
    currentLocation: String,
    isLoadingLocation: Boolean,
    isRtl: Boolean,
    onOpenLocationSettings: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isRtl) Alignment.End else Alignment.Start
    ) {
        HijriDatePill(
            colors = colors,
            hijriDateString = hijriDateString
        )

        LocationPill(
            colors = colors,
            currentLocation = currentLocation,
            isLoadingLocation = isLoadingLocation,
            isRtl = isRtl,
            onClick = onOpenLocationSettings
        )
    }
}

@Composable
private fun HijriDatePill(
    colors: ThemeColors,
    hijriDateString: String
) {
    Row(
        modifier = Modifier
            .height(30.dp)
            .clip(CircleShape)
            .background(colors.cardDark)
            .border(
                border = BorderStroke(
                    width = 1.dp,
                    color = colors.borderSoft
                ),
                shape = CircleShape
            )
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_nav_calendar),
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = colors.accentGold
        )

        Text(
            text = hijriDateString,
            color = colors.accentGold,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LocationPill(
    colors: ThemeColors,
    currentLocation: String,
    isLoadingLocation: Boolean,
    isRtl: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .padding(top = 6.dp)
            .height(38.dp)
            .clip(CircleShape)
            .background(colors.cardDark)
            .border(
                border = BorderStroke(
                    width = 1.dp,
                    color = colors.borderSoft
                ),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_pin),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = colors.accentGold
        )

        Text(
            text = currentLocation,
            color = colors.textWhite,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(
                weight = 1f,
                fill = false
            )
        )

        if (isLoadingLocation) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = colors.accentGold,
                strokeWidth = 2.dp
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                modifier = Modifier
                    .size(16.dp)
                    .rotate(if (isRtl) 180f else 0f),
                tint = colors.accentGold.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
private fun PrayerValidityInfo(
    colors: ThemeColors,
    preferredUntil: String,
    validUntil: String,
    validUntilTomorrow: Boolean,
    translate: (String) -> String
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (preferredUntil.isNotBlank()) {
            ValidityRow(
                label = translate("preferred_until"),
                time = preferredUntil,
                suffix = "",
                colors = colors
            )
        }
        if (validUntil.isNotBlank()) {
            ValidityRow(
                label = translate("valid_until"),
                time = validUntil,
                suffix = if (validUntilTomorrow) " (${translate("tomorrow")})" else "",
                colors = colors
            )
        }
    }
}

@Composable
private fun ValidityRow(
    label: String,
    time: String,
    suffix: String,
    colors: ThemeColors
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = colors.textMuted,
            fontSize = 11.sp,
            textAlign = TextAlign.Start,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = time + suffix,
                color = colors.textMuted,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

// ============================================================
// ROW 2: CURRENT + NEXT PRAYER
// ============================================================

@Composable
private fun CurrentNextPrayerCard(
    colors: ThemeColors,
    currentPrayerLabel: String,
    currentPrayerName: String,
    currentPrayerTime: String,
    currentPrayerValidUntil: String,
    currentPrayerPreferredUntil: String,
    currentPrayerValidUntilTomorrow: Boolean,
    nextPrayerLabel: String,
    nextPrayerName: String,
    nextPrayerTime: String,
    nextPrayerCountdown: String,
    remainingLabel: String,
    translate: (String) -> String
) {
    val cardShape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier.weight(1f).clip(cardShape).background(colors.cardDark)
                .border(1.dp, colors.borderSoft, cardShape).heightIn(min = 190.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(currentPrayerLabel, color = colors.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            Text(currentPrayerName, color = colors.accentGold, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(currentPrayerTime, color = colors.textWhite, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            PrayerValidityInfo(colors, currentPrayerPreferredUntil, currentPrayerValidUntil,
                currentPrayerValidUntilTomorrow, translate)
        }
        Column(
            modifier = Modifier.weight(1f).clip(cardShape).background(colors.cardDark)
                .border(1.dp, colors.borderSoft, cardShape).heightIn(min = 190.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(nextPrayerLabel, color = colors.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            Text(nextPrayerName, color = colors.accentGold, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(nextPrayerTime, color = colors.textWhite, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(nextPrayerCountdown, color = colors.accentGold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Text(remainingLabel, color = colors.textMuted, fontSize = 11.sp)
        }
    }
}
@Composable
private fun CurrentPrayerCard(
    colors: ThemeColors,
    label: String,
    prayerName: String,
    prayerTime: String
) {
    val shape = RoundedCornerShape(19.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 12.dp)
            .clip(shape)
            .background(colors.cardDark)
            .border(
                border = BorderStroke(
                    width = 1.dp,
                    color = colors.borderSoft
                ),
                shape = shape
            )
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 8.dp
            ),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            color = colors.textMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.5.sp,
            textAlign = TextAlign.Start,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = prayerName,
                color = colors.accentGold,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
                modifier = Modifier.weight(1f)
            )

            Spacer(Modifier.width(8.dp))

            // Times and numbers remain physically LTR in RTL languages.
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Ltr
            ) {
                Text(
                    text = prayerTime,
                    color = colors.textWhite,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

// ============================================================
// ROW 3A: RAMADAN FASTING WINDOW
// ============================================================

@Composable
private fun FastingWindowRow(
    colors: ThemeColors,
    fastingEndsAtLabel: String,
    fastingEndTime: String,
    detailsLabel: String,
    isRtl: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 4.dp)
            .height(38.dp)
            .clip(shape)
            .background(colors.cardDark)
            .border(
                border = BorderStroke(
                    width = 1.dp,
                    color = colors.accentGold
                ),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_fast),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = colors.accentGold
        )

        Text(
            text = fastingEndsAtLabel,
            color = colors.textMuted,
            fontSize = 12.sp,
            maxLines = 1
        )

        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Ltr
        ) {
            Text(
                text = fastingEndTime,
                color = colors.accentGold,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        Spacer(Modifier.weight(1f))

        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = detailsLabel,
                color = colors.accentGold,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )

            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                modifier = Modifier
                    .size(12.dp)
                    .rotate(if (isRtl) 180f else 0f),
                tint = colors.accentGold
            )
        }
    }
}

// ============================================================
// ROW 3B: CALCULATION CONVENTION PILLS
// ============================================================

@Composable
private fun CalculationPillsRow(
    colors: ThemeColors,
    currentLanguage: String,
    calcMethod: CalculationMethod,
    asrRule: AsrShadowRule,
    calcSource: CalculationSource,
    onOpenSettings: () -> Unit
) {
    val t: (String) -> String = remember(currentLanguage) {
        { key: String ->
            L.get(key, currentLanguage)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CalculationPill(
            colors = colors,
            iconRes = R.drawable.ic_nav_mosque,
            label = SettingsHelper.getCalcMethodShortLabel(
                method = calcMethod,
                localize = t
            ),
            onClick = onOpenSettings,
            modifier = Modifier.weight(1f)
        )

        CalculationPill(
            colors = colors,
            iconRes = R.drawable.ic_asr_rule,
            label = SettingsHelper.getAsrRuleShortLabel(
                rule = asrRule,
                localize = t
            ),
            onClick = onOpenSettings,
            modifier = Modifier.weight(1f)
        )

        CalculationPill(
            colors = colors,
            iconRes = R.drawable.ic_globe,
            label = SettingsHelper.getCalcSourceShortLabel(
                source = calcSource,
                localize = t
            ),
            onClick = onOpenSettings,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun CalculationPill(
    colors: ThemeColors,
    @DrawableRes iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(colors.cardDark)
            .border(
                border = BorderStroke(
                    width = 1.dp,
                    color = colors.borderSoft
                ),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = colors.accentGold
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            color = colors.accentGold,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

// ============================================================
// HELPERS
// ============================================================

private fun formatTimeSafely(
    value: String,
    formatter: (String) -> String
): String {
    if (value.isBlank()) return value
    return runCatching { formatter(value) }.getOrDefault(value)
}

private fun translateEventName(
    raw: String,
    translate: (String) -> String
): String {
    val key = when (raw.trim().lowercase()) {
        "fajr" -> "prayer_fajr"
        "dhuhr" -> "prayer_dhuhr"
        "asr" -> "prayer_asr"
        "maghrib" -> "prayer_maghrib"
        "isha" -> "prayer_isha"
        "jummah" -> "prayer_jummah"

        "imsak" -> "timing_imsak"
        "sunrise" -> "timing_sunrise"
        "sunset" -> "timing_sunset"

        "first third",
        "first_third",
        "first-third" -> "timing_first_third"

        "midnight" -> "timing_midnight"

        "last third",
        "last_third",
        "last-third" -> "timing_last_third"

        else -> return raw
    }

    val localized = translate(key)
    return localized.takeUnless { it.isBlank() || it == key } ?: raw
}
