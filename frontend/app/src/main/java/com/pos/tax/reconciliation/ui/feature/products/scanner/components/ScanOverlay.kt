package com.pos.tax.reconciliation.ui.feature.products.scanner.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

private const val SCAN_LINE_MILLIS = 1800

/** Chiều cao khung quét; màn khác (gợi ý W3) đặt nội dung theo hằng này thay vì số rời. */
internal val SCAN_FRAME_HEIGHT = 180.dp

/** Lớp phủ tối quanh khung quét, bốn góc sáng và một vạch quét chạy lên xuống. */
@Composable
internal fun ScanOverlay(modifier: Modifier = Modifier, cornerColor: Color = Color.White) {
    val reduce = com.pos.tax.reconciliation.ui.common.LocalReduceMotion.current
    val progress = scanProgress(reduce)
    val accent = MaterialTheme.colorScheme.primary

    Canvas(modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
        val frameW = 280.dp.toPx()
        val frameH = SCAN_FRAME_HEIGHT.toPx()
        val radius = 20.dp.toPx()
        val left = (size.width - frameW) / 2f
        val top = (size.height - frameH) / 2f
        val right = left + frameW
        val bottom = top + frameH

        drawRect(Color.Black.copy(alpha = 0.55f))
        drawRoundRect(
            color = Color.Transparent,
            topLeft = Offset(left, top),
            size = Size(frameW, frameH),
            cornerRadius = CornerRadius(radius),
            blendMode = BlendMode.Clear
        )

        val arm = 36.dp.toPx()
        val d = radius * 2
        val corners = Path().apply {
            moveTo(left, top + arm); lineTo(left, top + radius)
            arcTo(Rect(left, top, left + d, top + d), 180f, 90f, false); lineTo(left + arm, top)
            moveTo(right - arm, top); lineTo(right - radius, top)
            arcTo(Rect(right - d, top, right, top + d), 270f, 90f, false); lineTo(right, top + arm)
            moveTo(right, bottom - arm); lineTo(right, bottom - radius)
            arcTo(Rect(right - d, bottom - d, right, bottom), 0f, 90f, false); lineTo(right - arm, bottom)
            moveTo(left + arm, bottom); lineTo(left + radius, bottom)
            arcTo(Rect(left, bottom - d, left + d, bottom), 90f, 90f, false); lineTo(left, bottom - arm)
        }
        drawPath(corners, cornerColor, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))

        val inset = 18.dp.toPx()
        val y = top + inset + (frameH - inset * 2) * progress
        drawLine(
            color = accent,
            start = Offset(left + inset, y),
            end = Offset(right - inset, y),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

/** Tiến trình vạch quét 0..1; giảm chuyển động thì đứng yên ở giữa và KHÔNG tạo transition vô hạn. */
@Composable
private fun scanProgress(reduce: Boolean): Float {
    if (reduce) return 0.5f
    val transition = rememberInfiniteTransition(label = "scan")
    val value by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(SCAN_LINE_MILLIS, easing = LinearEasing), RepeatMode.Reverse),
        label = "scanLine"
    )
    return value
}
