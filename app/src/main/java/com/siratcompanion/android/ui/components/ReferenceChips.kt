package com.siratcompanion.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R

/** One independently actionable citation shown below a dua or recitation. */
data class ReferenceChipItem(
    val key: String,
    val label: String,
    val onClick: (() -> Unit)? = null
)

/**
 * Screenshot-parity reference row: each citation is its own light, green link chip;
 * FlowRow moves additional citations onto following lines without truncating the set.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReferenceChips(
    items: List<ReferenceChipItem>,
    modifier: Modifier = Modifier
) {
    val visible = items.filter { it.label.isNotBlank() }.distinctBy { it.key to it.label }
    if (visible.isEmpty()) return
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        visible.forEach { item ->
            Row(
                modifier = Modifier
                    .background(Color(0xFFF2FAF5), RoundedCornerShape(14.dp))
                    .border(1.dp, Color(0xFFE1E9E4), RoundedCornerShape(14.dp))
                    .then(if (item.onClick != null) Modifier.clickable(onClick = item.onClick) else Modifier)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_link),
                    contentDescription = null,
                    tint = Color(0xFF18B85A),
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = item.label,
                    color = Color(0xFF18B85A),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
