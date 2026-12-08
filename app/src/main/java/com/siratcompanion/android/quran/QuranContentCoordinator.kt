package com.siratcompanion.android.quran

import android.content.Context
import com.siratcompanion.android.core.AppLogger

/**
 * Single entry point for Quran content workflow state.
 *
 * Keeps graph initialization, reading progress, recent Surahs and streak updates
 * out of composables so UI layers can remain side-effect free.
 */
object QuranContentCoordinator {
    private const val TAG = "QuranContentCoordinator"

    data class Snapshot(
        val position: QuranReadingPosition?,
        val recentSurahs: List<RecentSurah>,
        val streak: QuranStreak,
        val graphReady: Boolean
    )

    @Volatile private var graphReady = false

    @Synchronized
    fun initialize(context: Context, language: String = "en"): Snapshot {
        graphReady = QuranGraphService.init(context.applicationContext, language)
        return snapshot()
    }

    fun snapshot(): Snapshot = Snapshot(
        position = QuranProgressService.getPosition(),
        recentSurahs = QuranProgressService.getRecentSurahs(),
        streak = QuranProgressService.getStreak(),
        graphReady = graphReady
    )

    fun recordVerseOpened(surahId: Int, ayahId: Int): Snapshot {
        QuranProgressService.savePosition(surahId, ayahId)
        AppLogger.info(TAG, "Recorded Quran position $surahId:$ayahId")
        return snapshot()
    }

    fun clearProgress(): Snapshot {
        QuranProgressService.clear()
        AppLogger.info(TAG, "Cleared Quran reading progress")
        return snapshot()
    }

    fun collectionDuas(collectionId: String): List<String> =
        if (graphReady) QuranGraphService.getDuaIdsForCollection(collectionId) else emptyList()

    fun prophetDuas(prophetId: String): List<String> =
        if (graphReady) QuranGraphService.getDuaIdsForProphet(prophetId) else emptyList()

    fun relatedDuas(duaId: String): List<String> =
        if (graphReady) QuranGraphService.getRelatedDuaIds(duaId) else emptyList()
}
