package com.siratcompanion.android

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrayerPdfExportFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Before fun setup() {
        Intents.init()
        rule.activityRule.scenario.onActivity {
            PreferencesHelper.setBoolean(StorageKeys.WIZARD_COMPLETED, true)
            AppState.setWizardCompleted(true)
            AppState.setNavTargetTab("prayers")
        }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("prayer_export_pdf").fetchSemanticsNodes().isNotEmpty() }
    }

    @After fun tearDown() = Intents.release()

    @Test fun cancelingDocumentPickerRestoresExportAction() {
        intending(hasAction(Intent.ACTION_CREATE_DOCUMENT)).respondWith(
            Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
        )
        rule.onNodeWithTag("prayer_export_pdf").assertExists().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("prayer_export_pdf").assertExists().performClick()
    }

    @Test fun exportUsesPdfMimeTypeAndExpectedFilenamePattern() {
        intending(hasAction(Intent.ACTION_CREATE_DOCUMENT)).respondWith(
            Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
        )
        rule.onNodeWithTag("prayer_export_pdf").performClick()
        Intents.intended(hasAction(Intent.ACTION_CREATE_DOCUMENT))
        val captured = Intents.getIntents().last { it.action == Intent.ACTION_CREATE_DOCUMENT }
        assertThat(captured.type, equalTo("application/pdf"))
        val title = captured.getStringExtra(Intent.EXTRA_TITLE).orEmpty()
        assertThat(title.matches(Regex("Prayer_Timetable_\\d+_\\d+\\.pdf")), equalTo(true))
    }
}
