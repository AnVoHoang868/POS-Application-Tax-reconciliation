package com.pos.tax.reconciliation.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Chọn một trong vài lựa chọn ngắn (loại giảm giá...): các ô chia đều chiều ngang, ô đang chọn tô màu.
 *
 * Tham số mở rộng (M9), mặc định giữ đúng hành vi cũ:
 *  - [leadingIcons]: biểu tượng 16dp trước nhãn (null = không có);
 *  - [selectedContentColors]: màu chữ/biểu tượng khi ô được chọn (null = màu primary như cũ);
 *  - [animatedIndicator]: chỉ báo trượt 200 ms thay vì đổi nền từng ô (tắt khi giảm chuyển động).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun <T> AppSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcons: List<ImageVector?>? = null,
    selectedContentColors: List<Color?>? = null,
    animatedIndicator: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val slide = animatedIndicator
    val selectedIndex = options.indexOfFirst { it.first == selected }
    val count = options.size.coerceAtLeast(1)
    val reduce = LocalReduceMotion.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(scheme.surfaceContainerHigh)
            .padding(4.dp)
    ) {
        if (slide && selectedIndex >= 0) {
            BoxWithConstraints(Modifier.matchParentSize()) {
                val segmentWidth = (maxWidth - 4.dp * (count - 1)) / count
                val target = (segmentWidth + 4.dp) * selectedIndex
                val x by animateDpAsState(target, tween(if (reduce) 0 else PosMotion.MEDIUM, easing = FastOutSlowInEasing), label = "segment")
                Box(
                    Modifier
                        .offset(x = x)
                        .width(segmentWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(11.dp))
                        .background(scheme.surface)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (value, label) ->
                val isSelected = value == selected
                val container by animateColorAsState(
                    if (isSelected && !slide) scheme.surface else if (slide) Color.Transparent else scheme.surfaceContainerHigh,
                    label = "segment"
                )
                val accent = selectedContentColors?.getOrNull(index) ?: scheme.primary
                val contentColor = when {
                    !enabled -> scheme.onSurface.copy(alpha = 0.38f)
                    isSelected -> accent
                    else -> scheme.onSurfaceVariant
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(container)
                        .selectable(selected = isSelected, enabled = enabled, role = Role.RadioButton) { onSelect(value) }
                ) {
                    androidx.compose.foundation.layout.FlowRow(
                        verticalArrangement = Arrangement.Center,
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        leadingIcons?.getOrNull(index)?.let { icon ->
                            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(16.dp))
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = contentColor,
                            textAlign = TextAlign.Center,
                            maxLines = 2
                        )
                    }
                }
            }
        }
    }
}
