package com.pos.tax.reconciliation.ui.feature.ai_chat.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.pos.tax.reconciliation.ui.common.LocalReduceMotion
import com.pos.tax.reconciliation.ui.feature.ai_chat.RobotMood
import com.pos.tax.reconciliation.ui.feature.ai_chat.nextBlinkDelayMs
import com.pos.tax.reconciliation.ui.theme.PosSize
import kotlin.math.PI
import kotlin.math.sin

/**
 * Cute robot head drawn on a Canvas (no assets). Colors come from the theme. Animations run only while this is
 * composed; they are off (static pose) when [animated] is false or the system turns animations off.
 * [contentDescription] null means decorative.
 */
@Composable
fun RobotMascot(
    mood: RobotMood,
    size: Dp,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    contentDescription: String? = null
) {
    val motion = animated && !LocalReduceMotion.current

    // Shared phase 0..1 looping every PHASE_MS; every wave below uses an integer number of cycles so it loops cleanly.
    var phase = 0f
    if (motion) {
        val transition = rememberInfiniteTransition(label = "robot")
        val p by transition.animateFloat(
            initialValue = 0f, targetValue = 1f, label = "phase",
            animationSpec = infiniteRepeatable(tween(PHASE_MS, easing = LinearEasing), RepeatMode.Restart)
        )
        phase = p
    }

    // 0 = eyes open, 1 = closed. Random gap of 3..5 s between blinks.
    val blink = remember { Animatable(0f) }
    LaunchedEffect(motion) {
        if (!motion) { blink.snapTo(0f); return@LaunchedEffect }
        while (true) {
            kotlinx.coroutines.delay(nextBlinkDelayMs())
            blink.animateTo(1f, tween(BLINK_CLOSE_MS))
            blink.animateTo(0f, tween(BLINK_OPEN_MS))
        }
    }

    // One small hop each time the mood becomes HAPPY.
    val jump = remember { Animatable(0f) }
    LaunchedEffect(mood, motion) {
        if (mood == RobotMood.HAPPY && motion) {
            jump.animateTo(1f, tween(JUMP_UP_MS))
            jump.animateTo(0f, tween(JUMP_DOWN_MS))
        } else {
            jump.snapTo(0f)
        }
    }

    val scheme = MaterialTheme.colorScheme
    val colors = RobotColors(
        head = scheme.primary,
        plate = scheme.surface,
        feature = scheme.primary,
        cheek = scheme.error.copy(alpha = CHEEK_ALPHA),
        tip = scheme.tertiary,
        shadow = scheme.onSurface.copy(alpha = SHADOW_ALPHA)
    )
    val showShadow = size >= PosSize.robotShadowMin

    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier.clearAndSetSemantics { }
    }
    Canvas(modifier.size(size).then(semanticsModifier)) {
        drawRobot(colors, mood, phase, blink.value, jump.value, showShadow)
    }
}

private class RobotColors(
    val head: Color,
    val plate: Color,
    val feature: Color,
    val cheek: Color,
    val tip: Color,
    val shadow: Color
)

private fun wave(phase: Float, cycles: Int): Float = sin(2.0 * PI * phase * cycles).toFloat()

private fun DrawScope.drawRobot(c: RobotColors, mood: RobotMood, phase: Float, blink: Float, jump: Float, showShadow: Boolean) {
    val s = size.minDimension
    val bob = wave(phase, 1) * BOB_AMPLITUDE * s - jump * JUMP_HEIGHT * s
    val lift = (-bob / s).coerceIn(-0.2f, 0.2f)

    if (showShadow) {
        // The shadow stays on the ground and shrinks when the head rises.
        val w = SHADOW_WIDTH * s * (1f - lift)
        drawOval(c.shadow, Offset(s * 0.5f - w / 2, s * 0.9f), Size(w, s * 0.07f))
    }

    translate(top = bob) {
        // Antenna: stem sways, the tip glows (faster while thinking).
        val sway = wave(phase, 1) * 0.04f * s
        val tipCenter = Offset(s * 0.5f + sway, s * 0.12f)
        drawLine(c.head, Offset(s * 0.5f, s * 0.28f), tipCenter, strokeWidth = s * 0.03f, cap = StrokeCap.Round)
        val glow = 0.5f + 0.5f * wave(phase, if (mood == RobotMood.THINKING) 4 else 1)
        drawCircle(c.tip.copy(alpha = 0.18f + 0.3f * glow), radius = s * 0.11f, center = tipCenter)
        drawCircle(c.tip, radius = s * 0.065f, center = tipCenter)

        // Ears, head and face plate.
        drawCircle(c.head, s * 0.07f, Offset(s * 0.10f, s * 0.54f))
        drawCircle(c.head, s * 0.07f, Offset(s * 0.90f, s * 0.54f))
        drawRoundRect(c.head, Offset(s * 0.12f, s * 0.28f), Size(s * 0.76f, s * 0.52f), CornerRadius(s * 0.22f))
        drawRoundRect(c.plate, Offset(s * 0.19f, s * 0.35f), Size(s * 0.62f, s * 0.38f), CornerRadius(s * 0.15f))

        // Cheeks.
        drawOval(c.cheek, Offset(s * 0.22f, s * 0.57f), Size(s * 0.11f, s * 0.07f))
        drawOval(c.cheek, Offset(s * 0.67f, s * 0.57f), Size(s * 0.11f, s * 0.07f))

        drawEyes(c, mood, phase, blink, s)
        drawMouth(c, mood, s)

        if (mood == RobotMood.THINKING) {
            // Three small dots rising beside the head, lit one after another.
            repeat(3) { i ->
                val a = 0.25f + 0.75f * (0.5f + 0.5f * wave(phase - i / 6f, 2))
                drawCircle(c.tip.copy(alpha = a), s * 0.032f, Offset(s * (0.74f + i * 0.09f), s * (0.22f - i * 0.05f)))
            }
        }
    }
}

private fun DrawScope.drawEyes(c: RobotColors, mood: RobotMood, phase: Float, blink: Float, s: Float) {
    val y = s * 0.51f
    val r = s * 0.065f
    val stroke = Stroke(width = s * 0.03f, cap = StrokeCap.Round)
    listOf(0.37f, 0.63f).forEach { fx ->
        val x = s * fx
        when (mood) {
            RobotMood.HAPPY -> {
                // Happy arcs "^".
                drawArc(c.feature, 200f, 140f, false, Offset(x - r, y - r * 0.4f), Size(r * 2, r * 1.6f), style = stroke)
            }
            RobotMood.ERROR -> {
                // Sleepy half-closed eyes: flat top lid over a half disc.
                drawArc(c.feature, 0f, 180f, true, Offset(x - r, y - r), Size(r * 2, r * 2))
            }
            else -> {
                val look = if (mood == RobotMood.THINKING) wave(phase, 2) * s * 0.035f else 0f
                val h = r * 2 * (1f - 0.9f * blink)
                drawOval(c.feature, Offset(x - r + look, y - h / 2), Size(r * 2, h))
            }
        }
    }
}

private fun DrawScope.drawMouth(c: RobotColors, mood: RobotMood, s: Float) {
    val stroke = Stroke(width = s * 0.028f, cap = StrokeCap.Round)
    when (mood) {
        RobotMood.HAPPY -> drawArc(c.feature, 0f, 180f, true, Offset(s * 0.43f, s * 0.575f), Size(s * 0.14f, s * 0.11f))
        RobotMood.THINKING -> drawCircle(c.feature, s * 0.022f, Offset(s * 0.5f, s * 0.63f))
        RobotMood.ERROR -> drawArc(c.feature, 200f, 140f, false, Offset(s * 0.44f, s * 0.62f), Size(s * 0.12f, s * 0.08f), style = stroke)
        RobotMood.IDLE -> drawArc(c.feature, 20f, 140f, false, Offset(s * 0.43f, s * 0.56f), Size(s * 0.14f, s * 0.09f), style = stroke)
    }
}

private const val PHASE_MS = 2400
private const val BLINK_CLOSE_MS = 70
private const val BLINK_OPEN_MS = 100
private const val JUMP_UP_MS = 170
private const val JUMP_DOWN_MS = 260
private const val BOB_AMPLITUDE = 0.025f
private const val JUMP_HEIGHT = 0.12f
private const val SHADOW_WIDTH = 0.5f
private const val SHADOW_ALPHA = 0.12f
private const val CHEEK_ALPHA = 0.28f
