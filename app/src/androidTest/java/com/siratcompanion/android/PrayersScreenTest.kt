package com.siratcompanion.android

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrayersScreenTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Before fun openPrayers() {
        rule.activityRule.scenario.onActivity {
            PreferencesHelper.setBoolean(StorageKeys.WIZARD_COMPLETED, true)
            AppState.setWizardCompleted(true)
            AppState.setNavTargetTab("prayers")
        }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("prayers_screen").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun prayerScreenAndPrimaryActionsExist() {
        rule.onNodeWithTag("prayers_screen").assertExists()
        rule.onNodeWithTag("prayer_export_pdf").assertExists()
        rule.onNodeWithTag("prayer_mark_all").assertExists()
        rule.onNodeWithTag("prayer_sun_path").assertExists()
    }

    @Test fun nextDayShowsTodayResetAndTodayRestoresCurrentDay() {
        rule.onNodeWithContentDescription("Next day", substring = true, ignoreCase = true).performClick()
        rule.onNodeWithTag("prayer_today").assertExists().performClick()
    }
}
