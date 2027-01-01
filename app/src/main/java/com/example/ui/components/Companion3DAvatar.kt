package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.example.core.model.CompanionAnimationState
import com.example.core.model.CompanionPersona
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Renders all 6 Onyx 3D core companions using cohesive
 * multi-layered shading, orbital rings, specular ceramic highlights, and
 * real-time animated expressions for idle/listen/think/wave/happy states.
 */
@Composable
fun Companion3DAvatar(
    persona: CompanionPersona,
    animationState: CompanionAnimationState,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "companion_anim")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (animationState) {
                    CompanionAnimationState.THINK -> 1800
                    CompanionAnimationState.LISTEN -> 2400
                    CompanionAnimationState.WAVE -> 1600
                    CompanionAnimationState.HAPPY -> 1500
                    CompanionAnimationState.IDLE -> 3800
                },
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbit_phase",
    )

    val pulse by infinite.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (animationState) {
                    CompanionAnimationState.LISTEN -> 700
                    CompanionAnimationState.HAPPY -> 850
                    else -> 1900
                },
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glow_pulse",
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val base = min(w, h)
        val cx = w / 2f
        val bobY = sin(phase) * (base * when (animationState) {
            CompanionAnimationState.HAPPY -> 0.045f
            CompanionAnimationState.WAVE -> 0.032f
            else -> 0.022f
        })
        val cy = h / 2f + bobY
        val radius = base * 0.28f

        // 1. Ambient volumetric halo
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    persona.accentColor.copy(alpha = 0.34f * pulse),
                    persona.secondaryColor.copy(alpha = 0.14f),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = radius * 2.15f * pulse,
            ),
            radius = radius * 2.15f * pulse,
            center = Offset(cx, cy),
        )

        // 2. Floor shadow ellipse
        drawOval(
            color = persona.accentColor.copy(alpha = 0.22f),
            topLeft = Offset(cx - radius * 0.9f, h * 0.84f),
            size = Size(radius * 1.8f, radius * 0.22f),
        )

        // 3. Listen soundwave rings
        if (animationState == CompanionAnimationState.LISTEN) {
            val waveR1 = radius * (1.28f + 0.32f * ((phase / (2f * PI.toFloat()))))
            val waveAlpha = 1f - (phase / (2f * PI.toFloat()))
            drawCircle(
                color = persona.accentColor.copy(alpha = waveAlpha * 0.55f),
                radius = waveR1,
                center = Offset(cx, cy),
                style = Stroke(width = 3f),
            )
        }

        // 4. Persona-specific 3D silhouette
        when (persona) {
            CompanionPersona.AURA -> drawAura(cx, cy, radius, phase, pulse, persona, animationState)
            CompanionPersona.WINGED_VISOR -> drawWingedVisor(cx, cy, radius, phase, persona, animationState)
            CompanionPersona.AERO -> drawAero(cx, cy, radius, phase, persona, animationState)
            CompanionPersona.NOVA -> drawNova(cx, cy, radius, phase, persona, animationState)
            CompanionPersona.LUMI -> drawLumi(cx, cy, radius, phase, persona, animationState)
            CompanionPersona.PULSE -> drawPulse(cx, cy, radius, phase, persona, animationState)
        }

        // 5. Think orbit dots
        if (animationState == CompanionAnimationState.THINK) {
            for (i in 0 until 3) {
                val angle = phase * 2f + i * (2f * PI.toFloat() / 3f)
                val ox = cx + cos(angle) * radius * 1.48f
                val oy = cy + sin(angle) * radius * 0.62f
                drawCircle(
                    color = if (i == 0) persona.accentColor else persona.secondaryColor,
                    radius = radius * 0.085f,
                    center = Offset(ox, oy),
                )
            }
        }
    }
}

private fun DrawScope.drawAura(
    cx: Float,
    cy: Float,
    r: Float,
    phase: Float,
    pulse: Float,
    persona: CompanionPersona,
    state: CompanionAnimationState,
) {
    // Tilted ion halo ring (back half)
    rotate(degrees = -16f + sin(phase) * 6f, pivot = Offset(cx, cy)) {
        drawOval(
            color = persona.accentColor.copy(alpha = 0.65f),
            topLeft = Offset(cx - r * 1.45f, cy - r * 0.42f),
            size = Size(r * 2.9f, r * 0.84f),
            style = Stroke(width = r * 0.075f),
        )
    }
    // Titanium ear fins
    val finTilt = if (state == CompanionAnimationState.WAVE) sin(phase * 2f) * 10f else 0f
    rotate(finTilt, Offset(cx - r * 0.95f, cy)) {
        drawRoundRect(
            color = Color(0xFF8FA3BF),
            topLeft = Offset(cx - r * 1.18f, cy - r * 0.42f),
            size = Size(r * 0.30f, r * 0.84f),
            cornerRadius = CornerRadius(r * 0.14f),
        )
    }
    drawRoundRect(
        color = Color(0xFF8FA3BF),
        topLeft = Offset(cx + r * 0.88f, cy - r * 0.42f),
        size = Size(r * 0.30f, r * 0.84f),
        cornerRadius = CornerRadius(r * 0.14f),
    )
    // Pearl ceramic-glass head sphere
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFCDE6F5), Color(0xFF53708A)),
            center = Offset(cx - r * 0.28f, cy - r * 0.32f),
            radius = r * 1.4f,
        ),
        radius = r,
        center = Offset(cx, cy),
    )
    // Dark glass visor
    drawRoundRect(
        brush = Brush.linearGradient(listOf(Color(0xFF0A1424), Color(0xFF162B47))),
        topLeft = Offset(cx - r * 0.72f, cy - r * 0.30f),
        size = Size(r * 1.44f, r * 0.64f),
        cornerRadius = CornerRadius(r * 0.32f),
    )
    drawVisorEyes(cx, cy + r * 0.02f, r, persona.accentColor, state, phase)
    // Top crown arc spark
    drawCircle(
        color = persona.accentColor.copy(alpha = 0.9f),
        radius = r * 0.08f * pulse,
        center = Offset(cx, cy - r * 1.06f),
    )
}

private fun DrawScope.drawWingedVisor(
    cx: Float,
    cy: Float,
    r: Float,
    phase: Float,
    persona: CompanionPersona,
    state: CompanionAnimationState,
) {
    val flap = if (state == CompanionAnimationState.WAVE || state == CompanionAnimationState.HAPPY) {
        sin(phase * 2.5f) * 12f
    } else {
        sin(phase) * 4f
    }
    // 3-tier swept wings left & right
    for (tier in 0 until 3) {
        val len = r * (1.75f - tier * 0.24f)
        val yOff = r * (-0.32f + tier * 0.24f)
        val thick = r * (0.20f - tier * 0.02f)
        val wingColor = persona.accentColor.copy(alpha = 0.90f - tier * 0.20f)
        rotate(degrees = -18f + tier * 8f + flap, pivot = Offset(cx - r * 0.4f, cy + yOff)) {
            drawRoundRect(
                color = wingColor,
                topLeft = Offset(cx - len, cy + yOff),
                size = Size(len * 0.72f, thick),
                cornerRadius = CornerRadius(thick * 0.5f),
            )
        }
        rotate(degrees = 18f - tier * 8f - flap, pivot = Offset(cx + r * 0.4f, cy + yOff)) {
            drawRoundRect(
                color = wingColor,
                topLeft = Offset(cx + len * 0.28f, cy + yOff),
                size = Size(len * 0.72f, thick),
                cornerRadius = CornerRadius(thick * 0.5f),
            )
        }
    }
    // Helmet crest diamond
    val crest = Path().apply {
        moveTo(cx, cy - r * 1.05f)
        lineTo(cx + r * 0.85f, cy - r * 0.15f)
        lineTo(cx + r * 0.52f, cy + r * 0.86f)
        lineTo(cx - r * 0.52f, cy + r * 0.86f)
        lineTo(cx - r * 0.85f, cy - r * 0.15f)
        close()
    }
    drawPath(
        path = crest,
        brush = Brush.linearGradient(
            listOf(Color(0xFF1F385E), Color(0xFF0B162B)),
            start = Offset(cx, cy - r),
            end = Offset(cx, cy + r),
        ),
    )
    drawPath(path = crest, color = persona.accentColor.copy(alpha = 0.7f), style = Stroke(width = 4f))
    // Glowing V visor
    val visor = Path().apply {
        moveTo(cx - r * 0.65f, cy - r * 0.18f)
        lineTo(cx, cy + r * 0.08f)
        lineTo(cx + r * 0.65f, cy - r * 0.18f)
        lineTo(cx + r * 0.52f, cy + r * 0.20f)
        lineTo(cx, cy + r * 0.36f)
        lineTo(cx - r * 0.52f, cy + r * 0.20f)
        close()
    }
    drawPath(visor, color = persona.secondaryColor)
}

private fun DrawScope.drawAero(
    cx: Float,
    cy: Float,
    r: Float,
    phase: Float,
    persona: CompanionPersona,
    state: CompanionAnimationState,
) {
    // Rabbit-ear explorer antennas
    val tilt = sin(phase) * 5f
    rotate(-18f + tilt, Offset(cx - r * 0.42f, cy - r * 0.68f)) {
        drawRoundRect(
            color = Color(0xFF33435C),
            topLeft = Offset(cx - r * 0.56f, cy - r * 1.48f),
            size = Size(r * 0.26f, r * 0.86f),
            cornerRadius = CornerRadius(r * 0.13f),
        )
        drawCircle(persona.accentColor, r * 0.09f, Offset(cx - r * 0.43f, cy - r * 1.48f))
    }
    rotate(18f - tilt, Offset(cx + r * 0.42f, cy - r * 0.68f)) {
        drawRoundRect(
            color = Color(0xFF33435C),
            topLeft = Offset(cx + r * 0.30f, cy - r * 1.48f),
            size = Size(r * 0.26f, r * 0.86f),
            cornerRadius = CornerRadius(r * 0.13f),
        )
        drawCircle(persona.accentColor, r * 0.09f, Offset(cx + r * 0.43f, cy - r * 1.48f))
    }
    // Rounded matte-slate body
    drawRoundRect(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF475B78), Color(0xFF1D293B), Color(0xFF101826)),
            center = Offset(cx - r * 0.28f, cy - r * 0.3f),
            radius = r * 1.5f,
        ),
        topLeft = Offset(cx - r * 0.96f, cy - r * 0.78f),
        size = Size(r * 1.92f, r * 1.58f),
        cornerRadius = CornerRadius(r * 0.55f),
    )
    // Solar amber bezel ring
    drawRoundRect(
        color = persona.accentColor,
        topLeft = Offset(cx - r * 0.96f, cy - r * 0.78f),
        size = Size(r * 1.92f, r * 1.58f),
        cornerRadius = CornerRadius(r * 0.55f),
        style = Stroke(width = r * 0.07f),
    )
    // Central gimbal screen
    drawRoundRect(
        color = Color(0xFF0A1220),
        topLeft = Offset(cx - r * 0.66f, cy - r * 0.36f),
        size = Size(r * 1.32f, r * 0.76f),
        cornerRadius = CornerRadius(r * 0.26f),
    )
    drawVisorEyes(cx, cy + r * 0.02f, r * 0.9f, persona.accentColor, state, phase)
}

private fun DrawScope.drawNova(
    cx: Float,
    cy: Float,
    r: Float,
    phase: Float,
    persona: CompanionPersona,
    state: CompanionAnimationState,
) {
    // Cat ears
    val leftEar = Path().apply {
        moveTo(cx - r * 0.76f, cy - r * 0.38f)
        lineTo(cx - r * 0.66f, cy - r * 1.24f)
        lineTo(cx - r * 0.14f, cy - r * 0.76f)
        close()
    }
    val rightEar = Path().apply {
        moveTo(cx + r * 0.76f, cy - r * 0.38f)
        lineTo(cx + r * 0.66f, cy - r * 1.24f)
        lineTo(cx + r * 0.14f, cy - r * 0.76f)
        close()
    }
    drawPath(leftEar, Color(0xFFF6EBE1))
    drawPath(rightEar, Color(0xFFF6EBE1))
    drawPath(leftEar, persona.accentColor, style = Stroke(width = 4f))
    drawPath(rightEar, persona.accentColor, style = Stroke(width = 4f))
    // Porcelain warm cream orb
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFF8F2), Color(0xFFE8D5C8), Color(0xFFA98C7C)),
            center = Offset(cx - r * 0.25f, cy - r * 0.3f),
            radius = r * 1.45f,
        ),
        radius = r * 0.96f,
        center = Offset(cx, cy),
    )
    // Soft face visor
    drawRoundRect(
        color = Color(0xFF1F1620),
        topLeft = Offset(cx - r * 0.66f, cy - r * 0.24f),
        size = Size(r * 1.32f, r * 0.56f),
        cornerRadius = CornerRadius(r * 0.28f),
    )
    drawVisorEyes(cx, cy + r * 0.04f, r * 0.92f, persona.accentColor, state, phase)
    // Rose-gold collar bell
    drawCircle(
        color = persona.secondaryColor,
        radius = r * 0.22f,
        center = Offset(cx, cy + r * 1.02f),
    )
    drawCircle(
        color = Color(0xFF5A3727),
        radius = r * 0.06f,
        center = Offset(cx, cy + r * 1.06f),
    )
}

private fun DrawScope.drawLumi(
    cx: Float,
    cy: Float,
    r: Float,
    phase: Float,
    persona: CompanionPersona,
    state: CompanionAnimationState,
) {
    // Counter-rotating gold astrolabe rings
    rotate(degrees = (phase * 180f / PI.toFloat()), pivot = Offset(cx, cy)) {
        drawOval(
            color = persona.secondaryColor.copy(alpha = 0.85f),
            topLeft = Offset(cx - r * 1.42f, cy - r * 0.38f),
            size = Size(r * 2.84f, r * 0.76f),
            style = Stroke(width = r * 0.065f),
        )
    }
    rotate(degrees = -(phase * 180f / PI.toFloat()) * 0.75f + 55f, pivot = Offset(cx, cy)) {
        drawOval(
            color = persona.accentColor.copy(alpha = 0.75f),
            topLeft = Offset(cx - r * 1.32f, cy - r * 0.34f),
            size = Size(r * 2.64f, r * 0.68f),
            style = Stroke(width = r * 0.055f),
        )
    }
    // Sapphire crystal orb
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFD9CFFF), persona.accentColor, Color(0xFF1D1B5E)),
            center = Offset(cx - r * 0.25f, cy - r * 0.28f),
            radius = r * 1.3f,
        ),
        radius = r * 0.84f,
        center = Offset(cx, cy),
    )
    // Specular star finial above
    val sy = cy - r * 1.24f + sin(phase * 2f) * r * 0.06f
    val star = Path().apply {
        moveTo(cx, sy - r * 0.26f)
        lineTo(cx + r * 0.14f, sy)
        lineTo(cx, sy + r * 0.26f)
        lineTo(cx - r * 0.14f, sy)
        close()
    }
    drawPath(star, persona.secondaryColor)
    drawVisorEyes(cx, cy + r * 0.02f, r * 0.78f, Color.White, state, phase)
}

private fun DrawScope.drawPulse(
    cx: Float,
    cy: Float,
    r: Float,
    phase: Float,
    persona: CompanionPersona,
    state: CompanionAnimationState,
) {
    // Samurai crescent horns
    val hornL = Path().apply {
        moveTo(cx - r * 0.56f, cy - r * 0.56f)
        lineTo(cx - r * 1.18f, cy - r * 1.18f)
        lineTo(cx - r * 0.22f, cy - r * 0.78f)
        close()
    }
    val hornR = Path().apply {
        moveTo(cx + r * 0.56f, cy - r * 0.56f)
        lineTo(cx + r * 1.18f, cy - r * 1.18f)
        lineTo(cx + r * 0.22f, cy - r * 0.78f)
        close()
    }
    drawPath(hornL, persona.accentColor)
    drawPath(hornR, persona.accentColor)
    // Hexagonal mecha shell
    val hex = Path()
    for (i in 0 until 6) {
        val a = (PI / 3.0 * i - PI / 6.0).toFloat()
        val x = cx + cos(a) * r
        val y = cy + sin(a) * r
        if (i == 0) hex.moveTo(x, y) else hex.lineTo(x, y)
    }
    hex.close()
    drawPath(
        hex,
        brush = Brush.linearGradient(
            listOf(Color(0xFF33475E), Color(0xFF121C29)),
            start = Offset(cx, cy - r),
            end = Offset(cx, cy + r),
        ),
    )
    drawPath(hex, persona.accentColor.copy(alpha = 0.85f), style = Stroke(width = 4.5f))
    // Inner glowing hex reactor core
    val innerR = r * (0.48f + (if (state == CompanionAnimationState.LISTEN) 0.08f else 0.02f) * sin(phase * 3f))
    val core = Path()
    for (i in 0 until 6) {
        val a = (PI / 3.0 * i - PI / 6.0).toFloat()
        val x = cx + cos(a) * innerR
        val y = cy + sin(a) * innerR
        if (i == 0) core.moveTo(x, y) else core.lineTo(x, y)
    }
    core.close()
    drawPath(core, color = persona.accentColor.copy(alpha = 0.35f))
    drawPath(core, color = persona.accentColor, style = Stroke(width = 5f))
    drawCircle(Color.White, r * 0.14f, Offset(cx, cy))
}

private fun DrawScope.drawVisorEyes(
    cx: Float,
    cy: Float,
    r: Float,
    color: Color,
    state: CompanionAnimationState,
    phase: Float,
) {
    val eyeSpacing = r * 0.30f
    when (state) {
        CompanionAnimationState.HAPPY, CompanionAnimationState.WAVE -> {
            // Curved smiling eye arcs
            drawArc(
                color = color,
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(cx - eyeSpacing - r * 0.13f, cy - r * 0.08f),
                size = Size(r * 0.26f, r * 0.20f),
                style = Stroke(width = r * 0.07f, cap = StrokeCap.Round),
            )
            drawArc(
                color = color,
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(cx + eyeSpacing - r * 0.13f, cy - r * 0.08f),
                size = Size(r * 0.26f, r * 0.20f),
                style = Stroke(width = r * 0.07f, cap = StrokeCap.Round),
            )
        }
        CompanionAnimationState.LISTEN -> {
            val h = r * (0.20f + 0.10f * sin(phase * 3f))
            drawRoundRect(
                color = color,
                topLeft = Offset(cx - eyeSpacing - r * 0.09f, cy - h / 2f),
                size = Size(r * 0.18f, h),
                cornerRadius = CornerRadius(r * 0.09f),
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(cx + eyeSpacing - r * 0.09f, cy - h / 2f),
                size = Size(r * 0.18f, h),
                cornerRadius = CornerRadius(r * 0.09f),
            )
        }
        else -> {
            drawCircle(color = color, radius = r * 0.105f, center = Offset(cx - eyeSpacing, cy))
            drawCircle(color = color, radius = r * 0.105f, center = Offset(cx + eyeSpacing, cy))
        }
    }
}
