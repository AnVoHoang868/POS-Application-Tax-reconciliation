package com.pos.tax.reconciliation.ui.feature.cashbook.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.theme.CashflowKind

/** Ánh xạ loại phiếu sang ngôn ngữ thị giác (Chi chàm, Thu xanh). */
fun ExpenseType.toKind(): CashflowKind =
    if (this == ExpenseType.EXPENSE) CashflowKind.Expense else CashflowKind.Income

enum class StatusBadgeKind { Active, Voided, Reversal, Inactive }

/**
 * Huy hiệu trạng thái có biểu tượng và chữ (không chỉ dựa vào màu): ĐÃ GHI, ĐÃ HỦY, ĐỐI ỨNG, NGỪNG DÙNG.
 */
@Composable
fun CashbookStatusBadge(kind: StatusBadgeKind, modifier: Modifier = Modifier) {
    val (text, tone, icon) = when (kind) {
        StatusBadgeKind.Active -> Triple(R.string.m9_status_active, ChipTone.Success, Icons.Default.CheckCircle)
        StatusBadgeKind.Voided -> Triple(R.string.m9_status_voided, ChipTone.Error, Icons.Default.Block)
        StatusBadgeKind.Reversal -> Triple(R.string.m9_status_reversal, ChipTone.Warning, Icons.Default.Undo)
        StatusBadgeKind.Inactive -> Triple(R.string.m9_cat_status_inactive, ChipTone.Neutral, Icons.Default.PauseCircle)
    }
    AppStatusChip(stringResource(text), tone, modifier, icon)
}

/** Huy hiệu trên nền hero teal: trắng alpha 0,20, biểu tượng và chữ trắng (không chìm). */
@Composable
fun HeroStatusBadge(kind: StatusBadgeKind, modifier: Modifier = Modifier) {
    val (text, icon) = when (kind) {
        StatusBadgeKind.Active -> R.string.m9_status_active to Icons.Default.CheckCircle
        StatusBadgeKind.Voided -> R.string.m9_status_voided to Icons.Default.Block
        StatusBadgeKind.Reversal -> R.string.m9_status_reversal to Icons.Default.Undo
        StatusBadgeKind.Inactive -> R.string.m9_cat_status_inactive to Icons.Default.PauseCircle
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.20f))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
        Text(stringResource(text), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White)
    }
}
