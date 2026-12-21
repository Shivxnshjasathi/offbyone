package com.example.offbyone.core.ui.components

import android.app.ActivityManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.offbyone.core.ui.theme.EditorialOverlineStyle
import com.example.offbyone.core.ui.theme.LocalSemanticColors
import com.example.offbyone.core.ui.theme.MonoTabularStyle
import kotlinx.coroutines.delay

private val CardShape = RoundedCornerShape(12.dp)
private val HeroCardShape = RoundedCornerShape(14.dp)
private val ButtonShape = RoundedCornerShape(10.dp)
private val PillShape = RoundedCornerShape(8.dp)
private val SegmentedOuterShape = RoundedCornerShape(10.dp)
private val SegmentedInnerShape = RoundedCornerShape(7.dp)
private val DashPathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)

@Composable
private fun rememberIsLowRamDevice(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.isLowRamDevice == true
    }
}

/**
 * Engineering graph-paper dot-matrix background canvas.
 * Uses drawWithCache + a single batched drawPoints call (instead of ~800 per-frame drawCircle calls)
 * so scrolling and animations stay 60fps on low-end Android devices.
 */
@Composable
fun DotGridBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val semantics = LocalSemanticColors.current
    val bgColor = MaterialTheme.colorScheme.background
    val dotColor = semantics.dotGrid
    val isLowRam = rememberIsLowRamDevice()
    val dotSpacingDp = if (isLowRam) 26.dp else 20.dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .drawWithCache {
                val spacing = dotSpacingDp.toPx()
                val diameter = 2.2.dp.toPx()
                val cols = (size.width / spacing).toInt() + 1
                val rows = (size.height / spacing).toInt() + 1
                val points = ArrayList<Offset>(cols * rows)
                var y = spacing * 0.5f
                while (y < size.height) {
                    var x = spacing * 0.5f
                    while (x < size.width) {
                        points.add(Offset(x, y))
                        x += spacing
                    }
                    y += spacing
                }
                onDrawBehind {
                    drawPoints(
                        points = points,
                        pointMode = PointMode.Points,
                        color = dotColor,
                        strokeWidth = diameter,
                        cap = StrokeCap.Round
                    )
                }
            }
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            content()
        }
    }
}

/**
 * Crisp entrance animation for workbench modules.
 * Skips stagger overhead on low-RAM devices so first paint is immediate with zero frame drops.
 */
@Composable
fun StaggeredEntrance(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val isLowRam = rememberIsLowRamDevice()
    if (isLowRam) {
        Box(modifier = modifier) { content() }
        return
    }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((index.coerceAtMost(4) * 40L))
        visible = true
    }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
            slideInVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                initialOffsetY = { it / 16 }
            )
    ) {
        content()
    }
}

/**
 * Technical dashed rule divider (like a tear-off ticket perforation or blueprint rule).
 */
@Composable
fun DashedHairlineDivider(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.outlineVariant,
    strokeWidth: Dp = 1.dp
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(strokeWidth)
    ) {
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = strokeWidth.toPx(),
            pathEffect = DashPathEffect
        )
    }
}

/**
 * Tactile 3D offset-shadow workbench card.
 * Features a crisp machined border and a solid hard drop-shadow that physically
 * depresses when pressed (clickable variant).
 */
@Composable
fun AestheticCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    shape: Shape = CardShape,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val semantics = LocalSemanticColors.current
    val shadowOffset = 3.dp

    val resolvedBorderColor = if (semantics.isDark) {
        borderColor
    } else {
        if (borderColor == MaterialTheme.colorScheme.outlineVariant) {
            semantics.hairlineStrong.copy(alpha = 0.78f)
        } else {
            borderColor
        }
    }

    val shadowColor = if (semantics.isDark) {
        semantics.hardShadow.copy(alpha = 0.85f)
    } else {
        semantics.hardShadow.copy(alpha = 0.16f)
    }

    Box(modifier = modifier.padding(end = shadowOffset, bottom = shadowOffset)) {
        // Hard 3D offset shadow plate
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = shadowOffset, y = shadowOffset)
                .clip(shape)
                .background(shadowColor)
        )

        val clickableModifier = if (onClick != null) {
            val haptics = LocalHapticFeedback.current
            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()
            val pressOffset by animateDpAsState(
                targetValue = if (isPressed) shadowOffset else 0.dp,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessHigh
                ),
                label = "cardPressOffset"
            )
            Modifier
                .graphicsLayer {
                    val px = pressOffset.toPx()
                    translationX = px
                    translationY = px
                }
                .clip(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
        } else {
            Modifier
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .then(clickableModifier),
            shape = shape,
            color = containerColor,
            border = BorderStroke(if (semantics.isDark) 1.25.dp else 1.5.dp, resolvedBorderColor),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(content = content)
        }
    }
}

/**
 * High-contrast Contest Ticket / Instrument Hero Card.
 * Replaces generic AI radial-glow cards with a sharp dark chassis, signal-orange
 * top instrument strip, technical corner ticks, and physical 3D offset shadow.
 */
@Composable
fun GamifiedHeroBannerCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val semantics = LocalSemanticColors.current
    val shadowOffset = 4.dp

    val shadowPlateColor = if (semantics.isDark) {
        semantics.heroGlow.copy(alpha = 0.28f)
    } else {
        semantics.hardShadow.copy(alpha = 0.22f)
    }

    Box(modifier = modifier.padding(end = shadowOffset, bottom = shadowOffset)) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = shadowOffset, y = shadowOffset)
                .clip(HeroCardShape)
                .background(shadowPlateColor)
        )

        val interactionMod = if (onClick != null) {
            val haptics = LocalHapticFeedback.current
            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()
            val pressOffset by animateDpAsState(
                targetValue = if (isPressed) shadowOffset else 0.dp,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessHigh
                ),
                label = "heroPressOffset"
            )
            Modifier
                .graphicsLayer {
                    val px = pressOffset.toPx()
                    translationX = px
                    translationY = px
                }
                .clip(HeroCardShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
        } else {
            Modifier.clip(HeroCardShape)
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .then(interactionMod),
            shape = HeroCardShape,
            color = semantics.heroStart,
            border = BorderStroke(
                width = 1.75.dp,
                color = if (semantics.isDark) semantics.heroAccent.copy(alpha = 0.75f) else semantics.heroAccent
            ),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Signature signal-orange hardware instrument top bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(semantics.heroGlow)
                )
                Box(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Subtle corner registration marks
                    val tickColor = semantics.heroOnSurface.copy(alpha = 0.14f)
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val tickLen = 8.dp.toPx()
                        val inset = 10.dp.toPx()
                        val sw = 1.dp.toPx()
                        // Top-right tick
                        drawLine(tickColor, Offset(size.width - inset - tickLen, inset), Offset(size.width - inset, inset), sw)
                        drawLine(tickColor, Offset(size.width - inset, inset), Offset(size.width - inset, inset + tickLen), sw)
                        // Bottom-left tick
                        drawLine(tickColor, Offset(inset, size.height - inset), Offset(inset + tickLen, size.height - inset), sw)
                        drawLine(tickColor, Offset(inset, size.height - inset - tickLen), Offset(inset, size.height - inset), sw)
                    }
                    content()
                }
            }
        }
    }
}

/**
 * Mechanical keycap CTA button with a solid 4dp base lip that collapses on press.
 */
@Composable
fun TactileButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    lipColor: Color = Color.Unspecified,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit
) {
    val semantics = LocalSemanticColors.current
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val lipHeight = 4.dp
    val offsetY by animateDpAsState(
        targetValue = if (isPressed && enabled) lipHeight else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "keycapPressY"
    )

    val effectiveContainer = if (enabled) containerColor else containerColor.copy(alpha = 0.40f)
    val effectiveLip = when {
        !enabled -> containerColor.copy(alpha = 0.20f)
        lipColor != Color.Unspecified -> lipColor
        semantics.isDark -> Color(0xFF9A4400)
        else -> semantics.hardShadow
    }
    val effectiveContent = if (enabled) contentColor else contentColor.copy(alpha = 0.65f)
    val borderStrokeColor = if (semantics.isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        semantics.hardShadow
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .padding(bottom = lipHeight)
    ) {
        // Mechanical keycap base
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(y = lipHeight)
                .clip(ButtonShape)
                .background(effectiveLip)
        )

        // Keycap top surface
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .graphicsLayer { translationY = offsetY.toPx() }
                .clip(ButtonShape)
                .background(effectiveContainer)
                .border(1.5.dp, borderStrokeColor, ButtonShape)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            CompositionLocalProvider(LocalContentColor provides effectiveContent) {
                Row(
                    modifier = Modifier.padding(contentPadding),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    content = content
                )
            }
        }
    }
}

/**
 * Mechanical Workbench Launcher Tile with physical 3D press, left accent rail,
 * and a miniature keyboard shortcut cap ([S], [P], [T], [M] or index tag).
 */
@Composable
fun BentoActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    accentContainer: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    indexLabel: String? = null
) {
    val semantics = LocalSemanticColors.current
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val shadowOffset = 3.dp
    val pressOffset by animateDpAsState(
        targetValue = if (isPressed) shadowOffset else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "bentoPressOffset"
    )

    val tileBorder = if (semantics.isDark) {
        MaterialTheme.colorScheme.outlineVariant
    } else {
        semantics.hairlineStrong.copy(alpha = 0.80f)
    }
    val shadowColor = if (semantics.isDark) {
        semantics.hardShadow.copy(alpha = 0.85f)
    } else {
        semantics.hardShadow.copy(alpha = 0.16f)
    }

    Box(modifier = modifier.padding(end = shadowOffset, bottom = shadowOffset)) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = shadowOffset, y = shadowOffset)
                .clip(CardShape)
                .background(shadowColor)
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val px = pressOffset.toPx()
                    translationX = px
                    translationY = px
                }
                .clip(CardShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            shape = CardShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(if (semantics.isDark) 1.25.dp else 1.5.dp, tileBorder),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Top colored status bar strip
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(accentColor)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 104.dp)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.size(34.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = accentContainer,
                            border = BorderStroke(1.25.dp, accentColor.copy(alpha = 0.55f)),
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (indexLabel != null) {
                            // Keycap legend badge
                            Surface(
                                shape = RoundedCornerShape(5.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Text(
                                    text = indexLabel,
                                    style = MonoTabularStyle.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            style = MonoTabularStyle.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Tactile workbench filter tag chip.
 */
@Composable
fun MonochromePillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingDotColor: Color? = null,
    leadingIcon: ImageVector? = null
) {
    val semantics = LocalSemanticColors.current
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "chipScale"
    )

    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = tween(durationMillis = 150),
        label = "chipBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(durationMillis = 150),
        label = "chipFg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            if (semantics.isDark) MaterialTheme.colorScheme.primary else semantics.hardShadow
        } else {
            if (semantics.isDark) MaterialTheme.colorScheme.outlineVariant else semantics.hairlineStrong.copy(alpha = 0.55f)
        },
        animationSpec = tween(durationMillis = 150),
        label = "chipBorder"
    )

    Surface(
        modifier = modifier
            .heightIn(min = 38.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(PillShape)
            .semantics { this.selected = selected }
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        shape = PillShape,
        color = containerColor,
        border = BorderStroke(1.25.dp, borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp)
                )
            } else if (leadingDotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (selected) contentColor else leadingDotColor)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Technical hardware-style segmented switch.
 */
@Composable
fun MonochromeSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantics = LocalSemanticColors.current
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SegmentedOuterShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.25.dp,
            if (semantics.isDark) MaterialTheme.colorScheme.outlineVariant else semantics.hairlineStrong.copy(alpha = 0.65f)
        ),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            options.forEachIndexed { index, label ->
                val isSelected = index == selectedIndex
                val bg by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.Transparent
                    },
                    animationSpec = tween(durationMillis = 150),
                    label = "segBg"
                )
                val fg by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(durationMillis = 150),
                    label = "segFg"
                )

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clip(SegmentedInnerShape)
                        .semantics { selected = isSelected }
                        .clickable(
                            role = Role.Tab
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(index)
                        },
                    shape = SegmentedInnerShape,
                    color = bg,
                    border = if (isSelected && !semantics.isDark) {
                        BorderStroke(1.dp, semantics.hardShadow)
                    } else {
                        null
                    },
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = label,
                            style = MonoTabularStyle.copy(
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Code-comment technical section header (`// SECTION TITLE`) with solid divider and right badge.
 * Distinctly developer-craft instead of generic editorial AI headers.
 */
@Composable
fun SectionHeaderRow(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    indexLabel: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) {
                    append("// ")
                }
                append(title.uppercase())
            },
            style = EditorialOverlineStyle.copy(fontSize = 12.sp, letterSpacing = 0.9.sp),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
        if (!trailing.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(5.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(
                    text = trailing.uppercase(),
                    style = MonoTabularStyle.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

/**
 * Crisp hardware-LED status badge pill.
 */
@Composable
fun StatusDotPill(
    label: String,
    dotColor: Color,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.45f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MonoTabularStyle.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = textColor,
                maxLines = 1
            )
        }
    }
}

/**
 * Subtle disclosure row for build-time heuristic estimates.
 */
@Composable
fun HeuristicDisclaimerRow(
    text: String = "Readiness tier, difficulty scores, time estimates, and recommendations are build-time heuristics.",
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = AppIcons.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(13.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Compact badge indicating the Python judge verification status of a problem.
 */
@Composable
fun QualityVerificationBadge(
    verificationStatus: String,
    dataQualityStatus: String,
    qualityFlags: List<String> = emptyList(),
    modifier: Modifier = Modifier
) {
    val semantics = LocalSemanticColors.current
    val isWarning = verificationStatus.equals("unverified", ignoreCase = true) ||
        dataQualityStatus.equals("needs-review", ignoreCase = true) ||
        dataQualityStatus.equals("unverified", ignoreCase = true) ||
        qualityFlags.isNotEmpty()
    val isVerified = verificationStatus.contains("verified", ignoreCase = true) && !isWarning

    if (!isWarning && !isVerified && verificationStatus.isBlank() && dataQualityStatus.isBlank()) {
        return
    }

    val label = when {
        isWarning && qualityFlags.isNotEmpty() -> "REVIEW · ${qualityFlags.size} FLAG(S)"
        verificationStatus.equals("unverified", ignoreCase = true) -> "UNVERIFIED"
        dataQualityStatus.equals("needs-review", ignoreCase = true) -> "NEEDS REVIEW"
        isVerified -> "VERIFIED"
        else -> verificationStatus.ifBlank { dataQualityStatus }.uppercase()
    }

    val (bg, fg, dot) = when {
        isWarning -> Triple(semantics.mediumContainer, semantics.mediumText, semantics.mediumDot)
        isVerified -> Triple(semantics.easyContainer, semantics.easyText, semantics.easyDot)
        else -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.outline
        )
    }
    StatusDotPill(
        label = label,
        dotColor = dot,
        textColor = fg,
        containerColor = bg,
        modifier = modifier
    )
}

/**
 * Compact clickable tag chip for topic/pattern navigation.
 */
@Composable
fun ClickableTagChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "tagScale"
    )

    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(6.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Text(
            text = label,
            style = MonoTabularStyle.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
