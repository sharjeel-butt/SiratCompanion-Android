package com.siratcompanion.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.siratcompanion.android.prayer.HomeController
import com.siratcompanion.android.ui.components.PrayerSunPath
import com.siratcompanion.android.ui.theme.Palettes
import com.siratcompanion.android.ui.theme.SiratTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrayerResponsiveLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test fun sunPathRendersAtPhoneWidth() {
        rule.setContent {
            SiratTheme(Palettes.siratLight(), false) {
                Box(Modifier.width(360.dp)) {
                    PrayerSunPath(
                        prayers = HomeController.DEFAULT_PRAYER_TEMPLATE.mapIndexed { i, p ->
                            p.copy(time = listOf("5:00 AM", "12:15 PM", "4:00 PM", "6:30 PM", "8:00 PM")[i])
                        },
                        sunriseTime = "6:15 AM", sunsetTime = "6:30 PM", imsakTime = "4:50 AM",
                        firstThirdTime = "10:00 PM", midnightTime = "12:20 AM", lastThirdTime = "2:40 AM",
                        showImsakGuide = true, showFirstThirdGuide = true,
                        showMidnightGuide = true, showLastThirdGuide = true
                    )
                }
            }
        }
        rule.onNodeWithTag("prayer_sun_path").assertExists()
    }

    @Test fun sunPathRendersAtTabletWidth() {
        rule.setContent {
            SiratTheme(Palettes.siratDark(), true) {
                Box(Modifier.width(800.dp)) {
                    PrayerSunPath(
                        prayers = HomeController.DEFAULT_PRAYER_TEMPLATE.mapIndexed { i, p ->
                            p.copy(time = listOf("5:00 AM", "12:15 PM", "4:00 PM", "6:30 PM", "8:00 PM")[i])
                        },
                        sunriseTime = "6:15 AM", sunsetTime = "6:30 PM", imsakTime = "4:50 AM",
                        firstThirdTime = "10:00 PM", midnightTime = "12:20 AM", lastThirdTime = "2:40 AM",
                        showImsakGuide = false, showFirstThirdGuide = false,
                        showMidnightGuide = false, showLastThirdGuide = false
                    )
                }
            }
        }
        rule.onNodeWithTag("prayer_sun_path").assertExists()
    }
}
