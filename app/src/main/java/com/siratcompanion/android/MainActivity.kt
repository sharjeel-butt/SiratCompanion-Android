package com.siratcompanion.android

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import com.siratcompanion.android.core.StorageKeys
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.siratcompanion.android.bootstrap.BundleBootstrap
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.i18n.L
import com.siratcompanion.android.prayer.PrayerReminderService
import com.siratcompanion.android.i18n.ProvideStrings
import com.siratcompanion.android.i18n.rememberAppLanguage
import com.siratcompanion.android.settings.SettingsHelper
import com.siratcompanion.android.ui.MainTabs
import com.siratcompanion.android.ui.screens.WizardScreen
import com.siratcompanion.android.ui.theme.SiratTheme
import kotlinx.coroutines.launch

/**
 * The single Activity.
 *
 * Mirrors the UI half of the HarmonyOS `EntryAbility`: it does no business work
 * (that lives in `SiratApplication` and the helper layer), it only hosts the
 * Compose tree, decides where a cold start lands, and flushes preferences when
 * the app goes to the background.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        val splashStartedAt = SystemClock.elapsedRealtime()
        var isBootstrapping = true
        splash.setKeepOnScreenCondition {
            isBootstrapping ||
                SystemClock.elapsedRealtime() - splashStartedAt < MINIMUM_SPLASH_DURATION_MS
        }

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val startTab = resolveStartTab(intent)
        resolvePrayerTarget(intent)?.let(AppState::setPrayerHighlightTarget)

        lifecycleScope.launch {
            val completed = withTimeoutOrNull(10_000L) {
                runCatching {
                    BundleBootstrap.extractAll(applicationContext)
                }.onFailure { error ->
                    AppLogger.error(
                        "MainActivity",
                        "Bundle extraction failed: ${error.message}"
                    )
                }

                true
            } ?: false

            if (!completed) {
                AppLogger.warn(
                    "MainActivity",
                    "Bundle extraction timed out; releasing splash"
                )
            }

            isBootstrapping = false
        }

        setContent {
            SiratApp(startTab = startTab)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // A warm-process widget or notification tap: route it through the same
        // validated whitelist the cold-start path uses.
        resolveStartTab(intent)?.let { tab ->
            AppState.setNavTargetTab(tab)
            AppLogger.info("MainActivity", "Deep link routed to tab '$tab'")
        }
        resolvePrayerTarget(intent)?.let { prayerId ->
            AppState.setPrayerHighlightTarget(prayerId)
            AppLogger.info("MainActivity", "Prayer highlight requested for '$prayerId'")
        }
    }

    override fun onStart() {
        super.onStart()
        AppState.tickForeground()
        // Every foregrounding is an opportunity to repair the alarm window: a
        // settings change made elsewhere, a timezone move, or an OEM battery
        // manager that dropped our alarms. Cheap and idempotent.
        PrayerReminderService.rescheduleAllAsync(this)
    }

    override fun onStop() {
        super.onStop()
        // Durability before the process can be suspended, as EntryAbility.onBackground does.
        PreferencesHelper.flushNow()
    }

    /**
     * Resolve a widget/notification deep link to a tab id.
     *
     * The HarmonyOS build keeps an explicit whitelist (`WIDGET_TARGET_PAGES`) so a
     * misconfigured widget cannot open a page against an empty back stack. The
     * same guard applies here: an unknown target is ignored, not navigated to.
     */
    private fun resolvePrayerTarget(intent: Intent?): String? {
        val raw = intent?.getStringExtra(EXTRA_PRAYER_TARGET) ?: return null
        intent.removeExtra(EXTRA_PRAYER_TARGET)
        return raw.takeIf { it in KNOWN_PRAYERS }
    }

    private fun resolveStartTab(intent: Intent?): String? {
        val raw = intent?.getStringExtra(EXTRA_DEEP_LINK) ?: return null
        intent.removeExtra(EXTRA_DEEP_LINK)
        return if (raw in KNOWN_TABS) raw else null.also {
            AppLogger.warn("MainActivity", "Ignoring unknown deep link '$raw'")
        }
    }

    companion object {
        private const val MINIMUM_SPLASH_DURATION_MS = 1_500L

        /** Tab-id deep link, e.g. `home`, `prayers`, `calendar`, `qibla`, `tasbih`. */
        const val EXTRA_DEEP_LINK = "com.siratcompanion.android.extra.DEEP_LINK"
        const val EXTRA_PRAYER_TARGET = "com.siratcompanion.android.extra.PRAYER_TARGET"

        val KNOWN_TABS = setOf("home", "prayers", "calendar", "qibla", "compass", "tasbih", "quran", "hadith", "recitations", "duas")
        val KNOWN_PRAYERS = setOf("fajr", "dhuhr", "asr", "maghrib", "isha")

        fun deepLinkOf(intent: Intent?): String? = intent?.getStringExtra(EXTRA_DEEP_LINK)
    }
}

/**
 * Root composition.
 *
 * Order matters and mirrors the HarmonyOS root: theme → strings (which also sets
 * `LayoutDirection`) → **first-launch wizard or the tab shell**. `SiratTheme` and
 * `rememberAppLanguage` both read the preference revision, so a theme or language
 * change made anywhere below — including inside the wizard — recomposes from here
 * without recreating the Activity.
 *
 * The wizard gate is the Android equivalent of `EntryAbility` routing to
 * `pages/WizardPage` when `wizard_completed` is unset. It is read from
 * `AppState` (a snapshot value), so finishing the wizard swaps the tree
 * immediately instead of waiting for a restart.
 */
@Composable
fun SiratApp(startTab: String? = null) {
    L.init(SiratApplication.instance)

    SiratTheme {
        val language = rememberAppLanguage()
        ProvideStrings(language) {
            // The gate reads the preference directly rather than `AppState`:
            // AppState is seeded once at process start, so relying on it would make
            // the wizard depend on that seeding having happened before the first
            // composition — and would ignore a "run setup again" reset until the
            // next launch. Keying on `revision` makes the flag reactive to any
            // preference write, including a reset from Settings.
            val revision = PreferencesHelper.revision
            var wizardDone by remember(revision) {
                mutableStateOf(PreferencesHelper.getBoolean(StorageKeys.WIZARD_COMPLETED, false))
            }

            LaunchedEffect(startTab) {
                if (startTab != null) AppState.setNavTargetTab(startTab)
            }

            LaunchedEffect(revision) {
                AppLogger.info(
                    "SiratApp",
                    "wizard_completed=${PreferencesHelper.getBoolean(StorageKeys.WIZARD_COMPLETED, false)}"
                )
            }

            if (!wizardDone) {
                WizardScreen(
                    onFinish = {
                        SettingsHelper.markWizardCompleted()
                        PreferencesHelper.setBoolean(StorageKeys.WIZARD_COMPLETED, true)
                        PreferencesHelper.flushNow()
                        AppState.setWizardCompleted(true)
                        wizardDone = true
                        AppLogger.info("SiratApp", "wizard finished; entering MainTabs")
                    }
                )
            } else {
                val context = LocalContext.current
                MainTabs(onExit = { (context as? Activity)?.finishAffinity() })
            }
        }
    }
}
