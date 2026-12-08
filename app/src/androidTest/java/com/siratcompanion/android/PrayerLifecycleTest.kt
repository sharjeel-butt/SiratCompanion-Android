package com.siratcompanion.android

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.StorageKeys
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrayerLifecycleTest {
    @Test fun foregroundRestartBumpsForegroundVersion() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        var first = 0
        scenario.onActivity { first = AppState.version(StorageKeys.APP_FOREGROUND_TICK) }
        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        scenario.onActivity {
            assertTrue(AppState.version(StorageKeys.APP_FOREGROUND_TICK) > first)
        }
        scenario.close()
    }
}
