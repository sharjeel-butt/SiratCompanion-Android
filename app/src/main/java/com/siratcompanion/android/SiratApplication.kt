package com.siratcompanion.android

import android.app.Application
import com.siratcompanion.android.bootstrap.BundleBootstrap
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.location.OfflineCityLookup
import com.siratcompanion.android.location.LocationRefreshScheduler
import com.siratcompanion.android.prayer.reminder.ReminderScheduler
import com.siratcompanion.android.tasbih.SoundHelper
import com.siratcompanion.android.hijricalendar.CustomEventNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Process-wide entry point.
 *
 * Mirrors the process half of `EntryAbility`: create the preference store, seed
 * the observable state, warm the two data tables that other layers assume are
 * ready, and start the (idempotent, background) canonical-database extraction.
 * UI work stays in `MainActivity` / Navigation.
 */
class SiratApplication : Application() {

    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        instance = this

        PreferencesHelper.init(this)
        AppLogger.init(this)

        // Seed AppState from disk before any composable can read it.
        AppState.reload()

        ReminderScheduler.ensureChannel(this)
        CustomEventNotifier.rescheduleAllAsync(this)

        startupScope.launch {
            // The offline city table (≈2.5 MB of JSON) drives timezone resolution.
            // Without it, TimezoneResolver silently degrades from the 200 km
            // nearest-city rung to the country box, which shifts DST handling for
            // anyone near a border. Warm it eagerly.
            runCatching { OfflineCityLookup.init(this@SiratApplication) }
                .onFailure { AppLogger.warn("SiratApplication", "City table init failed: ${it.message}") }

            // SoundPool warm-up so the first tasbih tap is not silent.
            runCatching { SoundHelper.init(this@SiratApplication) }
                .onFailure { AppLogger.warn("SiratApplication", "Sound init failed: ${it.message}") }

            // Eagerly materialise core.db / quran.db. Idempotent and version-gated,
            // exactly like BundleBootstrap.extractIfNeeded() on HarmonyOS.
            BundleBootstrap.extractAll(this@SiratApplication)
        }
    }

    companion object {
        lateinit var instance: SiratApplication
            private set
    }
}
