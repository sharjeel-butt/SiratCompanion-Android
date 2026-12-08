
package com.siratcompanion.android.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.hadith.HadithGrading
import com.siratcompanion.android.i18n.L
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.ThemeColors

/**
 * Authenticity grading badges, ported from `hadith/GradeBadge.ets`.
 *
 * One chip per grading row of `core.db#hadith_gradings` (strongest first, the
 * order [com.siratcompanion.android.hadith.HadithCoreDbHelper.getGrades] returns):
 * a grade icon, the localised grade name and the grader.
 *
 * ## Colour per grade
 *
 * | grade | colour | icon |
 * |---|---|---|
 * | `sahih` | `accentGold` | check |
 * | `hasan` | `accentGoldLight` | check |
 * | `daif` | `statusExpress` | warning |
 * | anything else (`mawdu`, unknown) | `textMuted` | info |
 *
 * That is the source's `colorFor`/`iconFor` mapping, kept as-is (note that
 * `mawdu` shares the neutral treatment with an unrecognised grade rather than
 * getting its own hue; changing that would be a visual divergence).
 *
 * When `core.db` has no grading rows the component renders the
 * `hadith_grade_unverified` note instead of nothing, as the source does.
 *
 * Grader names below are proper nouns (`Al-Albani`, `Zubair Ali Zai`, …) copied
 * verbatim from the ArkTS component: they are not translatable UI strings and the
 * resource catalogue has no keys for them, so they are the one literal set this
 * file keeps.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GradeBadge(
    grades: List<HadithGrading>,
    currentLanguage: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current

    if (grades.isEmpty()) {
        Text(
            text = L.get("hadith_grade_unverified", currentLanguage),
            color = colors.textMuted,
            fontSize = 11.sp,
            fontStyle = FontStyle.Italic,
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.tintSubtle)
                .padding(10.dp)
        )
        return
    }

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.tintSubtle)
            .border(1.dp, colors.borderSoft, RoundedCornerShape(10.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = L.get("hadith_grade_title", currentLanguage),
            color = colors.accentGold,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            grades.forEach { grading ->
                GradeChip(grading = grading, currentLanguage = currentLanguage, colors = colors)
            }
        }
    }
}

@Composable
private fun GradeChip(
    grading: HadithGrading,
    currentLanguage: String,
    colors: ThemeColors
) {
    val tint = HadithGradeTheme.colorFor(grading.grade, colors)
    Row(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.tintSoft)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(HadithGradeTheme.iconFor(grading.grade)),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = "${gradeLabel(grading.grade, currentLanguage)} (${graderLabel(grading.grader)})",
            color = tint,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** The source's `iconFor`. */
internal object HadithGradeTheme {
    @DrawableRes
    fun iconFor(grade: String): Int = when (grade.lowercase()) {
        "sahih", "hasan" -> R.drawable.ic_check
        "daif", "mawdu" -> R.drawable.ic_warning
        else -> R.drawable.ic_info
    }

    fun colorFor(grade: String, colors: ThemeColors): Color = when (grade.lowercase()) {
        "sahih" -> colors.accentGold
        "hasan" -> colors.accentGoldLight
        "daif", "mawdu" -> colors.statusExpress
        else -> colors.textMuted
    }
}

/**
 * The source's `gradeLabel`: localised from the resource catalogue.
 *
 * The source's `else` branch asks for `grade_unverified`, which no
 * `strings_hos.xml` table defines (a typo renders the key itself), so an unknown
 * grade falls back to `hadith_grade_unverified` — the same sentence, and the key
 * the source's empty-state note already uses.
 */
private fun gradeLabel(grade: String, language: String): String = when (grade) {
    "sahih" -> L.get("grade_sahih", language)
    "hasan" -> L.get("grade_hasan", language)
    "daif" -> L.get("grade_daif", language)
    "mawdu" -> L.get("grade_mawdu", language)
    else -> L.get("hadith_grade_unverified", language)
}

/**
 * The source's `graderLabel`. These are the stable grader ids stored in
 * `core.db#hadith_gradings.grader`; unknown ids fall through unchanged so a new
 * grader still renders something truthful.
 */
private fun graderLabel(grader: String): String = when (grader) {
    "albani" -> "Al-Albani"
    "zubair_ali_zai" -> "Zubair Ali Zai"
    "shuaib_al_arnaut" -> "Shuaib Al Arnaut"
    "abu_ghuddah" -> "Abu Ghuddah"
    "salim_al_hilali" -> "Salim Al-Hilali"
    "abdul_hamid" -> "Abdul Hamid"
    "abd_al_baqi" -> "Abd Al-Baqi"
    "bukhari" -> "Al-Bukhari"
    "muslim" -> "Muslim"
    "tirmidhi" -> "Al-Tirmidhi"
    "collection_consensus" -> "Collection Consensus"
    else -> grader
}


