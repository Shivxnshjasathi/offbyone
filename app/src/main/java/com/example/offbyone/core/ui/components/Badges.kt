package com.example.offbyone.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.offbyone.core.ui.theme.LocalSemanticColors
import com.example.offbyone.core.ui.theme.MonoTabularStyle

private val BadgeShape = RoundedCornerShape(6.dp)

/**
 * Signature 3-bar signal difficulty meter + crisp label.
 * Easy = 1 emerald bar, Medium = 2 amber bars, Hard = 3 crimson bars.
 */
@Composable
fun DifficultyBadge(
    difficulty: String,
    modifier: Modifier = Modifier
) {
    val semantics = LocalSemanticColors.current
    val (bg, fg, barColor, activeBars) = when (difficulty.lowercase()) {
        "easy" -> Quad4(semantics.easyContainer, semantics.easyText, semantics.easyDot, 1)
        "medium" -> Quad4(semantics.mediumContainer, semantics.mediumText, semantics.mediumDot, 2)
        "hard" -> Quad4(semantics.hardContainer, semantics.hardText, semantics.hardDot, 3)
        else -> Quad4(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.outline,
            0
        )
    }

    Surface(
        modifier = modifier,
        shape = BadgeShape,
        color = bg,
        border = BorderStroke(1.dp, barColor.copy(alpha = 0.45f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (activeBars > 0) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(1.5.dp)
                ) {
                    val heights = listOf(5.dp, 8.dp, 11.dp)
                    heights.forEachIndexed { idx, h ->
                        val filled = idx < activeBars
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .height(h)
                                .clip(RoundedCornerShape(1.dp))
                                .background(
                                    if (filled) barColor else barColor.copy(alpha = 0.22f)
                                )
                        )
                    }
                }
            }
            Text(
                text = difficulty.uppercase(),
                style = MonoTabularStyle.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp
                ),
                color = fg
            )
        }
    }
}

/**
 * Crisp coding-judge verdict stamp ([AC], [WA], [TLE], [RE], [CE]).
 */
@Composable
fun VerdictBadge(
    verdict: String,
    modifier: Modifier = Modifier
) {
    val semantics = LocalSemanticColors.current
    val (bg, fg, label) = when (verdict.uppercase()) {
        "AC" -> Triple(semantics.acContainer, semantics.ac, "AC · PASSED")
        "WA" -> Triple(semantics.waContainer, semantics.wa, "WA · WRONG")
        "TLE" -> Triple(semantics.tleContainer, semantics.tle, "TLE · TIMEOUT")
        "RE" -> Triple(semantics.reCeContainer, semantics.reCe, "RE · RUNTIME")
        "CE" -> Triple(semantics.reCeContainer, semantics.reCe, "CE · SYNTAX")
        else -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            verdict.uppercase()
        )
    }

    Surface(
        modifier = modifier,
        shape = BadgeShape,
        color = bg,
        border = BorderStroke(1.5.dp, fg.copy(alpha = 0.65f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Text(
            text = label,
            style = MonoTabularStyle.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            ),
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun PracticeOnlyBadge(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = BadgeShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Text(
            text = "PRACTICE ONLY",
            style = MonoTabularStyle.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private data class Quad4<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
