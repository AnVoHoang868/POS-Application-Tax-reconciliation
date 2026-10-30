package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.theme.PosRadius

/**
 * Biên lai dạng vé: nền bo 20dp; mỗi [ReceiptDivider] khoét hai bán nguyệt bán kính 10dp ở hai mép
 * (BlendMode.Clear trên lớp offscreen) và vẽ đường đứt nét. Không dùng ảnh.
 */
@Composable
fun ReceiptCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val fill = if (dark) scheme.surfaceContainerHigh else scheme.surface
    val stroke = scheme.outlineVariant
    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawBehind {
                val r = CornerRadius(PosRadius.card.toPx())
                drawRoundRect(fill, cornerRadius = r)
                if (!dark) drawRoundRect(stroke, cornerRadius = r, style = Stroke(1.dp.toPx()))
            },
        content = content
    )
}

/** Đường đứt nét có khuyết hai mép; đặt trực tiếp trong [ReceiptCard] (không có lề ngang). */
@Composable
fun ReceiptDivider(modifier: Modifier = Modifier) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier
            .fillMaxWidth()
            .height(20.dp)
            .drawBehind {
                val radius = 10.dp.toPx()
                val cy = size.height / 2
                drawCircle(androidx.compose.ui.graphics.Color.Black, radius, Offset(0f, cy), blendMode = BlendMode.Clear)
                drawCircle(androidx.compose.ui.graphics.Color.Black, radius, Offset(size.width, cy), blendMode = BlendMode.Clear)
                drawLine(
                    line, Offset(20.dp.toPx(), cy), Offset(size.width - 20.dp.toPx(), cy), strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()))
                )
            }
    )
}

/**
 * Hàng nhãn - giá trị: ngang khi font < 1,3 (nhãn rộng tối đa 120dp, giá trị căn phải), xếp dọc khi font lớn.
 * Giá trị tối đa 3 dòng.
 */
@Composable
fun DetailRow(label: String, value: String, modifier: Modifier = Modifier) {
    val stacked = LocalDensity.current.fontScale >= 1.3f
    if (stacked) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    } else {
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(max = 120.dp).weight(0.36f, fill = false)
            )
            Text(
                value,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.End,
                maxLines = 3,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** Đường đứt nét thường (không khuyết mép), dùng trong hộp thoại hoặc thẻ không phải [ReceiptCard]. */
@Composable
fun DashedDivider(modifier: Modifier = Modifier) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier.fillMaxWidth().height(1.dp).drawBehind {
            drawLine(
                line, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()))
            )
        }
    )
}
