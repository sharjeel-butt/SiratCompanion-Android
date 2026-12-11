package com.siratcompanion.android.hijricalendar

import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.data.prefs.PreferencesHelper

object HijriEngineResolver {
    private val ummAlQura: UmmAlQuraEngine = UmmAlQuraEngine()
    private val tabular: TabularHijriEngine = TabularHijriEngine()

    fun current(): HijriCalendarEngine {
        val type = PreferencesHelper.getString(
            StorageKeys.HIJRI_CALENDAR_TYPE,
            HijriCalendarType.UMM_AL_QURA.value
        )
        val base = base(type)
        val observations = ObservedMonthStartStorage.loadConfirmed()
        return if (observations.isEmpty()) base else ObservedHijriCalendarEngine(base, observations)
    }

    fun current(type: String): HijriCalendarEngine = base(type)

    private fun base(type: String): HijriCalendarEngine =
        if (type == HijriCalendarType.TABULAR.value) tabular else ummAlQura
}


