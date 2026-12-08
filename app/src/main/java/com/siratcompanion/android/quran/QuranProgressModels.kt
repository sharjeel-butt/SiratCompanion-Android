package com.siratcompanion.android.quran

data class QuranReadingPosition(val surahId: Int, val ayahId: Int, val timestamp: Long)
data class RecentSurah(val surahId: Int, val timestamp: Long)
data class QuranStreak(val current: Int, val best: Int)
