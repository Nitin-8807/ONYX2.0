package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.core.model.DslStep
import com.example.core.model.ScreenElement
import com.example.core.model.VisualInkStyle
import com.example.ui.theme.CoralFlare
import kotlin.math.roundToInt

/**
 * Interactive preview of Onyx's 3-pass contrast-safe visual ink engine:
 *   Pass 1: Outer translucent Glow
 *   Pass 2: Dark contrast Halo (legible over any screen)
 *   Pass 3: Vivid Core Stroke along a smooth cubic Bezier flight trail
 * with clickable normalized (0..1000) element badges.
 */
@Composable
fun VisualInkCanvas(
    elements: List<ScreenElement>,
    activeStep: DslStep?,
    selectedBadgeNumber: Int?,
    inkStyle: VisualInkStyle,
    showBadges: Boolean,
    onBadgeClick: (ScreenElement) -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetXNorm = (activeStep?.normX
        ?: elements.firstOrNull { it.badgeNumber == selectedBadgeNumber }?.normX
        ?: 500) / 1000f
    val targetYNorm = (activeStep?.normY
        ?: elements.firstOrNull { it.badgeNumber == selectedBadgeNumber }?.normY
        ?: 350) / 1000f

    val animX by animateFloatAsState(
        targetValue = targetXNorm,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "ink_x",
    )
    val animY by animateFloatAsState(
        targetValue = targetYNorm,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "ink_y",
    )

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(24.dp)),
    ) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        // Screen element layout preview
        elements.forEach { element ->
            val cardW = (element.normW / 1000f) * maxWidth.value
            val cardH = (element.normH / 1000f) * maxHeight.value
            val leftDp = (element.normX / 1000f) * maxWidth.value - cardW / 2f
            val topDp = (element.normY / 1000f) * maxHeight.value - cardH / 2f
            val isFocused = element.badgeNumber == selectedBadgeNumber || element.badgeNumber == activeStep?.badgeNumber

            Box(
                modifier = Modifier
                    .offset(x = leftDp.dp, y = topDp.dp)
                    .size(width = cardW.dp, height = cardH.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        when {
                            element.isSensitive -> CoralFlare.copy(alpha = 0.14f)
                            isFocused -> inkStyle.coreColor.copy(alpha = 0.16f)
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    )
                    .border(
                        width = if (isFocused) 1.5.dp else 1.dp,
                        color = when {
                            element.isSensitive -> CoralFlare.copy(alpha = 0.65f)
                            isFocused -> inkStyle.coreColor.copy(alpha = 0.9f)
                            else -> MaterialTheme.colorScheme.outlineVariant
                        },
                        shape = RoundedCornerShape(12.dp),
                    )
                    .clickable { onBadgeClick(element) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Column {
                    Text(
                        text = element.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = element.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 3-pass contrast-safe visual ink Bezier trail
        Canvas(modifier = Modifier.fillMaxSize()) {
            val start = Offset(size.width * 0.50f, size.height * 0.92f)
            val end = Offset(size.width * animX, size.height * animY)
            val ctrl1 = Offset(size.width * 0.16f, size.height * 0.68f)
            val ctrl2 = Offset(size.width * (0.15f + animX * 0.7f), size.height * (animY - 0.12f).coerceAtLeast(0.08f))

            val bezier = Path().apply {
                moveTo(start.x, start.y)
                cubicTo(ctrl1.x, ctrl1.y, ctrl2.x, ctrl2.y, end.x, end.y)
            }

            // Pass 1: Wide outer glow
            drawPath(
                path = bezier,
                color = inkStyle.glowColor.copy(alpha = 0.30f),
                style = Stroke(width = 24f, cap = StrokeCap.Round),
            )
            // Pass 2: Dark contrast halo
            drawPath(
                path = bezier,
                color = Color(0xFF04070D).copy(alpha = 0.85f),
                style = Stroke(width = 12f, cap = StrokeCap.Round),
            )
            // Pass 3: Vivid core stroke
            drawPath(
                path = bezier,
                color = inkStyle.coreColor,
                style = Stroke(width = 5f, cap = StrokeCap.Round),
            )

            // Target reticle
            drawCircle(color = inkStyle.glowColor.copy(alpha = 0.32f), radius = 28f, center = end)
            drawCircle(color = Color(0xFF04070D), radius = 16f, center = end, style = Stroke(width = 6f))
            drawCircle(color = inkStyle.coreColor, radius = 16f, center = end, style = Stroke(width = 3f))
            drawCircle(color = Color.White, radius = 5f, center = end)
        }

        // Numbered interaction badges (1..10)
        if (showBadges) {
            elements.forEach { element ->
                val xPx = ((element.normX - element.normW / 2f) / 1000f) * widthPx
                val yPx = ((element.normY - element.normH / 2f) / 1000f) * heightPx
                val isFocused = element.badgeNumber == selectedBadgeNumber || element.badgeNumber == activeStep?.badgeNumber
                Box(
                    modifier = Modifier
                        .offset { IntOffset((xPx - 16).roundToInt(), (yPx - 16).roundToInt()) }
                        .minimumInteractiveComponentSize()
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (isFocused) inkStyle.coreColor else MaterialTheme.colorScheme.surfaceContainerHighest)
                        .border(1.dp, Color(0xFF04070D), CircleShape)
                        .clickable { onBadgeClick(element) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = element.badgeNumber.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isFocused) Color(0xFF04070D) else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
