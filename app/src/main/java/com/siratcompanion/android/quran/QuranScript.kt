package com.siratcompanion.android.quran

enum class QuranScript(val storageValue: String) {
    UTHMANI("uthmani"),
    INDOPAK_NASTALEEQ("indopak_nastaleeq");

    companion object {
        fun fromStorage(value: String?): QuranScript = when (value) {
            "indopak", "indopak_nastaleeq", "hafs-nastaliq" -> INDOPAK_NASTALEEQ
            else -> UTHMANI
        }
    }
}

data class SurahCacheKey(val surahNumber: Int, val script: QuranScript)

fun Int.toEasternArabicDigits(): String {
    val digits = charArrayOf('٠','١','٢','٣','٤','٥','٦','٧','٨','٩')
    return toString().map { digits[it.digitToInt()] }.joinToString("")
}

fun Int.toIndoPakDigits(): String {
    val digits = charArrayOf('۰','۱','۲','۳','۴','۵','۶','۷','۸','۹')
    return toString().map { digits[it.digitToInt()] }.joinToString("")
}

fun formatVerseForDisplay(text: String, ayahNumber: Int, script: QuranScript): String =
    when (script) {
        QuranScript.INDOPAK_NASTALEEQ -> text.trim()
        QuranScript.UTHMANI -> "${text.trim()} ${ayahNumber.toEasternArabicDigits()}"
    }
