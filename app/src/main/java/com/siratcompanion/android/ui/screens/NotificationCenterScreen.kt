package com.siratcompanion.android.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.notifications.AppNotification
import com.siratcompanion.android.notifications.NotificationCategory
import com.siratcompanion.android.notifications.NotificationService
import com.siratcompanion.android.ui.theme.LocalThemeColors

@Composable
fun NotificationCenterScreen(
    onOpenPrayer: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    var notifications by remember { mutableStateOf(NotificationService.getNotifications()) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
            .padding(16.dp)
            .testTag("notification_center")
    ) {
        if (notifications.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                Text(
                    text = strings.t("notifications_empty"),
                    color = colors.textMuted,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Spacer(Modifier.height(16.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(notifications, key = { it.id }) { item ->
                    NotificationCard(
                        item = item,
                        onOpen = {
                            if (item.category != NotificationCategory.ACHIEVEMENT) {
                                item.payload?.let { prayerId ->
                                    if (item.category == NotificationCategory.PRAYER) {
                                        AppState.setPrayerHighlightTarget(prayerId)
                                        onOpenPrayer(prayerId)
                                    }
                                }
                            }
                        },
                        onDismiss = {
                            NotificationService.dismissAchievement(item.id)
                            notifications = NotificationService.getNotifications()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(
    item: AppNotification,
    onOpen: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val iconRes = when {
        item.category == NotificationCategory.ACHIEVEMENT -> R.drawable.ic_trophy
        item.category == NotificationCategory.RAMADAN -> R.drawable.ic_ramadan_moon
        item.payload == "fajr" -> R.drawable.ic_fajr
        item.payload == "dhuhr" -> R.drawable.ic_dhuhr
        item.payload == "asr" -> R.drawable.ic_asr
        item.payload == "maghrib" -> R.drawable.ic_maghrib
        item.payload == "isha" -> R.drawable.ic_isha
        else -> R.drawable.ic_bell
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (item.category == NotificationCategory.ACHIEVEMENT) colors.tintSubtle else colors.cardDark)
            .clickable(onClick = onOpen)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = colors.accentGold,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = strings.t(item.titleKey),
                color = colors.textWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = strings.t(item.messageKey),
                color = colors.textMuted,
                fontSize = 13.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (NotificationService.canDismiss(item)) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(32.dp)
                    .background(colors.tintSoft, CircleShape)
                    .testTag("dismiss_notification_${item.id}")
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = strings.t("close"),
                    tint = colors.textMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

