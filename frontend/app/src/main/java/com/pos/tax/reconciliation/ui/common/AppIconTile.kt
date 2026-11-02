package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.cashflowTone

/**
 * Ô biểu tượng hình vuông bo (khác avatar tròn). Biểu tượng chiếm nửa ô; trang trí (không contentDescription),
 * ý nghĩa nằm ở nhãn chữ và dấu trong cùng hàng.
 */
@Composable
fun AppIconTile(
    icon: ImageVector,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    shape: Shape = RoundedCornerShape(if (size <= 24.dp) 8.dp else if (size >= 56.dp) 16.dp else PosRadius.tile)
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size).clip(shape).background(container)
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(size / 2))
    }
}

/** Biểu tượng mặc định theo loại: Chi lên, Thu xuống, Đối ứng Undo, Neutral gạch ngang. */
fun cashflowIcon(kind: CashflowKind): ImageVector = when (kind) {
    CashflowKind.Expense -> Icons.Default.ArrowUpward
    CashflowKind.Income -> Icons.Default.ArrowDownward
    CashflowKind.Reversal -> Icons.Default.Undo
    CashflowKind.Neutral -> Icons.Default.Remove
}

/** Ô biểu tượng tông theo loại dòng tiền (Chi chàm, Thu xanh, Đối ứng cảnh báo). */
@Composable
fun CashflowIconTile(
    kind: CashflowKind,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconOverride: ImageVector? = null
) {
    val tone = cashflowTone(kind)
    AppIconTile(iconOverride ?: cashflowIcon(kind), tone.container, tone.onContainer, modifier, size)
}
