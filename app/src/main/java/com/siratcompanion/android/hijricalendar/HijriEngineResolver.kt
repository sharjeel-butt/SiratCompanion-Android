// app/src/main/java/com/siratcompanion/android/hijricalendar/HijriEngineResolver.kt

package com.siratcompanion.android.hijricalendar

import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper

/**
 * Returns the Hijri calendar engine matching the user's current
 * calendar-type setting. Both engines are stateless and cheap to
 * keep alive for the process lifetime, so they are instantiated
 * once and reused.
 *
 * The type is read from [PreferencesHelper] on every call rather than
 * cached, so switching the setting in Settings → Hijri Calendar takes
 * effect on the next conversion without any invalidation step. This is
 * the Android equivalent of the ArkTS resolver reading `AppStorage`
 * each time.
 *
 * [current] with an explicit value is pure; the no-argument overload is
 * the only one that touches persisted state, so JVM unit tests (and
 * Compose previews) can exercise the selection logic without Android.
 */
object HijriEngineResolver {
    private val ummAlQura: UmmAlQuraEngine = UmmAlQuraEngine()
    private val tabular: TabularHijriEngine = TabularHijriEngine()

    fun current(): HijriCalendarEngine {
        val type = PreferencesHelper.getString(
            StorageKeys.HIJRI_CALENDAR_TYPE,
            HijriCalendarType.UMM_AL_QURA.value
        )
        return current(type)
    }

    /**
     * Resolve an explicit persisted calendar-type value. Anything other
     * than [HijriCalendarType.TABULAR] falls back to Umm al-Qura, which is
     * exactly how the ArkTS `type === HijriCalendarType.TABULAR` check
     * behaved for missing/unknown values.
     */
    fun current(type: String): HijriCalendarEngine {
        if (type == HijriCalendarType.TABULAR.value) {
            return tabular
        }
        return ummAlQura
    }
}
