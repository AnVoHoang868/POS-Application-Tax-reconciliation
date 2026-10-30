package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles

/** Một đoạn của thanh tỉ lệ: giá trị (>= 0) và màu. */
data class BarSegment(val value: Long, val color: Color)

/**
 * Chia [values] thành phần trăm nguyên có tổng đúng 100 (phần dư lớn nhất được cộng trước).
 * Tổng bằng 0 thì trả toàn 0.
 */
fun percentSplit(values: List<Long>): List<Int> {
    val total = values.sumOf { it.coerceAtLeast(0) }
    if (total <= 0L) return values.map { 0 }
    val exact = values.map { it.coerceAtLeast(0) * 100.0 / total }
    val floors = exact.map { it.toInt() }.toMutableList()
    var left = 100 - floors.sum()
    exact.indices.sortedByDescending { exact[it] - floors[it] }.forEach { i ->
        if (left > 0) { floors[i] += 1; left-- }
    }
    return floors
}

/**
 * Thanh Thu - Chi vẽ bằng Canvas: độ rộng theo tỉ lệ, khe 2dp giữa các đoạn, đoạn khác 0 tối thiểu 6dp.
 * Mọi giá trị 0 thì chỉ có thanh nền. [description] là mô tả cho trình đọc màn hình (không dựa vào màu).
 */
@Composable
fun SplitBar(
    segments: List<BarSegment>,
    description: String?,
    modifier: Modifier = Modifier,
    height: Dp = 10.dp
) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(
        modifier.fillMaxWidth().height(height).then(
            if (description != null) Modifier.semantics { contentDescription = description; role = Role.Image } else Modifier
        )
    ) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, size = size, cornerRadius = r)
        val nonZero = segments.filter { it.value > 0 }
        if (nonZero.isEmpty()) return@Canvas
        val gap = 2.dp.toPx()
        val minW = 6.dp.toPx()
        val usable = size.width - gap * (nonZero.size - 1)
        val total = nonZero.sumOf { it.value }.toFloat()
        var widths = nonZero.map { (it.value / total * usable).coerceAtLeast(minW) }
        val over = widths.sum() - usable
        if (over > 0f) {
            val big = widths.indices.maxBy { widths[it] }
            widths = widths.mapIndexed { i, w -> if (i == big) w - over else w }
        }
        var x = 0f
        nonZero.forEachIndexed { i, seg ->
            val w = widths[i]
            val first = i == 0
            val last = i == nonZero.lastIndex
            // Đầu thanh bo tròn hết cỡ; chỗ tiếp giáp giữa hai đoạn bo nhỏ để khe vẫn đọc được.
            drawRoundRect(
                seg.color, Offset(x, 0f), Size(w, size.height),
                cornerRadius = CornerRadius(if (first || last) size.height / 2 else 2.dp.toPx())
            )
            x += w + gap
        }
    }
}

/** Một dòng của thanh phân rã: nhãn, số tiền đã định dạng có dấu, tỉ lệ 0..1 so với mục lớn nhất, màu, mô tả. */
data class BarItem(val label: String, val valueText: String, val ratio: Float, val color: Color, val description: String)

/** Thanh phân rã theo loại giao dịch: mỗi mục hai dòng (nhãn + số có dấu; thanh ngang 8dp), vẽ bằng Canvas. */
@Composable
fun BreakdownBars(items: List<BarItem>, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { item ->
            Column(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = item.description },
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.Top) {
                    Text(item.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(item.valueText.keepCurrencyTogether(), style = MoneyTextStyles.row(), modifier = Modifier.padding(start = 8.dp))
                }
                Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                    val r = CornerRadius(size.height / 2)
                    drawRoundRect(track, size = size, cornerRadius = r)
                    if (item.ratio > 0f) {
                        val w = (size.width * item.ratio).coerceAtLeast(4.dp.toPx()).coerceAtMost(size.width)
                        drawRoundRect(item.color, size = Size(w, size.height), cornerRadius = r)
                    }
                }
            }
        }
    }
}

