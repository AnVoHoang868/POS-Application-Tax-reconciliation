package com.pos.tax.reconciliation.ui.feature.auth.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * Custom Canvas component visualizing the connection between
 * the Merchant Storefront (Node 1) and the Owner/Admin Security Shield (Node 2)
 * with animated kinetic pulses along a dashed spline curve.
 */
@Composable
fun RegisterBusinessFlowCanvas(
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "RegisterFlowAnimation")

    // Traveling packet animation along the curve (0f to 1f)
    val travelProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "travelProgress"
    )

    // Center pulse dot pulsation
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp)
    ) {
        val width = size.width
        val height = size.height
        val centerY = height * 0.52f

        val node1Center = Offset(width * 0.22f, centerY)
        val node2Center = Offset(width * 0.78f, centerY)

        // 1. Soft radial background aura
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE6F5F7).copy(alpha = 0.7f),
                    Color(0xFFF1F4F7).copy(alpha = 0.15f),
                    Color.Transparent
                ),
                center = Offset(width * 0.5f, centerY),
                radius = width * 0.32f
            ),
            radius = width * 0.32f,
            center = Offset(width * 0.5f, centerY)
        )

        // 2. Control points for S-curve
        val cp1 = Offset(width * 0.38f, centerY - 28.dp.toPx())
        val cp2 = Offset(width * 0.62f, centerY + 28.dp.toPx())

        val splinePath = Path().apply {
            moveTo(node1Center.x, node1Center.y)
            cubicTo(cp1.x, cp1.y, cp2.x, cp2.y, node2Center.x, node2Center.y)
        }

        // Base subtle straight track
        drawLine(
            color = Color(0xFF087E8B).copy(alpha = 0.18f),
            start = node1Center,
            end = node2Center,
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Spline beam with gradient and dash
        val beamGradient = Brush.horizontalGradient(
            colors = listOf(
                Color(0xFF16A36A),
                Color(0xFF087E8B),
                Color(0xFF087E8B)
            ),
            startX = node1Center.x,
            endX = node2Center.x
        )

        drawPath(
            path = splinePath,
            brush = beamGradient,
            style = Stroke(
                width = 2.5.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), phase = -travelProgress * 40f)
            )
        )

        // 3. Kinetic traveling pulse along cubic bezier
        val t = travelProgress
        val oneMinusT = 1f - t
        val pulseX = oneMinusT * oneMinusT * oneMinusT * node1Center.x +
                3f * oneMinusT * oneMinusT * t * cp1.x +
                3f * oneMinusT * t * t * cp2.x +
                t * t * t * node2Center.x
        val pulseY = oneMinusT * oneMinusT * oneMinusT * node1Center.y +
                3f * oneMinusT * oneMinusT * t * cp1.y +
                3f * oneMinusT * t * t * cp2.y +
                t * t * t * node2Center.y

        // Glowing halo for traveling dot
        drawCircle(
            color = Color(0xFF087E8B).copy(alpha = 0.3f),
            radius = 7.dp.toPx(),
            center = Offset(pulseX, pulseY)
        )
        drawCircle(
            color = Color(0xFF16A36A),
            radius = 3.5.dp.toPx(),
            center = Offset(pulseX, pulseY)
        )

        // Center pulsating beacon
        val centerPt = Offset(width * 0.5f, centerY)
        drawCircle(
            color = Color(0xFF087E8B).copy(alpha = 0.25f * pulseAlpha),
            radius = 10.dp.toPx() * pulseScale,
            center = centerPt
        )
        drawCircle(
            color = Color(0xFF087E8B).copy(alpha = pulseAlpha),
            radius = 4.dp.toPx() * pulseScale,
            center = centerPt
        )

        // Ambient spark dots
        drawCircle(
            color = Color(0xFF16A36A).copy(alpha = 0.5f),
            radius = 2.dp.toPx(),
            center = Offset(width * 0.43f, centerY - 14.dp.toPx())
        )
        drawCircle(
            color = Color(0xFF087E8B).copy(alpha = 0.6f),
            radius = 2.dp.toPx(),
            center = Offset(width * 0.57f, centerY + 16.dp.toPx())
        )

        // 4. Node 1: Storefront (Merchant)
        drawStorefrontNode(center = node1Center)

        // 5. Node 2: Admin Security Shield
        drawAdminShieldNode(center = node2Center)
    }
}

/**
 * Draws the Storefront Node (Green circle with store roof & body + mini badge)
 */
private fun DrawScope.drawStorefrontNode(center: Offset) {
    val outerRadius = 24.dp.toPx()
    val innerRadius = 20.dp.toPx()

    // Outer white disc with subtle border
    drawCircle(
        color = Color.White,
        radius = outerRadius,
        center = center
    )
    drawCircle(
        color = Color(0xFFE2E7EC),
        radius = outerRadius,
        center = center,
        style = Stroke(width = 1.dp.toPx())
    )

    // Inner mint fill
    drawCircle(
        color = Color(0xFFE8F7F0),
        radius = innerRadius,
        center = center
    )

    // Storefront icon drawing (Roof + Body + Door)
    val greenColor = Color(0xFF16A36A)
    val housePath = Path().apply {
        // Roof triangle
        moveTo(center.x, center.y - 8.dp.toPx())
        lineTo(center.x + 9.dp.toPx(), center.y - 1.dp.toPx())
        lineTo(center.x + 7.5.dp.toPx(), center.y + 7.dp.toPx())
        lineTo(center.x - 7.5.dp.toPx(), center.y + 7.dp.toPx())
        lineTo(center.x - 9.dp.toPx(), center.y - 1.dp.toPx())
        close()
    }
    drawPath(path = housePath, color = greenColor, style = Fill)

    // Door cutout (white)
    val doorPath = Path().apply {
        moveTo(center.x - 3.dp.toPx(), center.y + 7.dp.toPx())
        lineTo(center.x - 3.dp.toPx(), center.y + 1.dp.toPx())
        lineTo(center.x + 3.dp.toPx(), center.y + 1.dp.toPx())
        lineTo(center.x + 3.dp.toPx(), center.y + 7.dp.toPx())
        close()
    }
    drawPath(path = doorPath, color = Color.White, style = Fill)

    // Top-right mini checkmark badge
    val badgeCenter = Offset(center.x + 11.dp.toPx(), center.y - 10.dp.toPx())
    drawCircle(
        color = greenColor,
        radius = 6.dp.toPx(),
        center = badgeCenter
    )
    val checkPath = Path().apply {
        moveTo(badgeCenter.x - 3.dp.toPx(), badgeCenter.y)
        lineTo(badgeCenter.x - 0.8.dp.toPx(), badgeCenter.y + 2.2.dp.toPx())
        lineTo(badgeCenter.x + 3.dp.toPx(), badgeCenter.y - 1.8.dp.toPx())
    }
    drawPath(
        path = checkPath,
        color = Color.White,
        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

/**
 * Draws the Admin Security Shield Node (Teal circle with shield & lock)
 */
private fun DrawScope.drawAdminShieldNode(center: Offset) {
    val outerRadius = 26.dp.toPx()
    val innerRadius = 22.dp.toPx()

    // Outer white disc
    drawCircle(
        color = Color.White,
        radius = outerRadius,
        center = center
    )
    drawCircle(
        color = Color(0xFFE2E7EC),
        radius = outerRadius,
        center = center,
        style = Stroke(width = 1.dp.toPx())
    )

    // Inner teal fill
    val tealColor = Color(0xFF087E8B)
    drawCircle(
        color = tealColor,
        radius = innerRadius,
        center = center
    )

    // Shield outline & lock
    val shieldPath = Path().apply {
        moveTo(center.x, center.y - 9.dp.toPx())
        lineTo(center.x + 8.dp.toPx(), center.y - 5.dp.toPx())
        lineTo(center.x + 8.dp.toPx(), center.y + 2.dp.toPx())
        quadraticTo(
            center.x + 7.dp.toPx(), center.y + 8.5.dp.toPx(),
            center.x, center.y + 11.dp.toPx()
        )
        quadraticTo(
            center.x - 7.dp.toPx(), center.y + 8.5.dp.toPx(),
            center.x - 8.dp.toPx(), center.y + 2.dp.toPx()
        )
        lineTo(center.x - 8.dp.toPx(), center.y - 5.dp.toPx())
        close()
    }
    drawPath(
        path = shieldPath,
        color = Color.White.copy(alpha = 0.25f),
        style = Fill
    )
    drawPath(
        path = shieldPath,
        color = Color.White,
        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    // Center lock dot & shackle
    drawCircle(
        color = Color.White,
        radius = 2.2.dp.toPx(),
        center = Offset(center.x, center.y - 0.5.dp.toPx())
    )
    drawLine(
        color = Color.White,
        start = Offset(center.x, center.y + 2.dp.toPx()),
        end = Offset(center.x, center.y + 5.5.dp.toPx()),
        strokeWidth = 1.8.dp.toPx(),
        cap = StrokeCap.Round
    )
}
