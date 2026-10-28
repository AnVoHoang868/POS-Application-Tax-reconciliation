package com.pos.tax.reconciliation.ui.feature.supplier_debts.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebt
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.accentColor
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.suppliers.components.formatSupplierDate

/**
 * Một khoản nợ trong sổ nợ: ô biểu tượng tô màu theo trạng thái, tên nhà cung cấp, phiếu nhập và hạn trả,
 * số còn nợ bên phải; khoản đã trả một phần có thanh tiến độ.
 */
@Composable
internal fun DebtListCard(debt: SupplierDebt, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val accent = debtTone(debt).accentColor()
    val due = formatSupplierDate(debt.dueDate)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.13f))
                ) {
                    Icon(Icons.Default.LocalShipping, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = debt.supplier.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.m7_row_receipt, debt.receipt.receiptCode),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Text(
                        text = if (due.isNotEmpty()) stringResource(R.string.m3_debt_due, due) else stringResource(R.string.m3_debt_no_due),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (debt.isOverdue) colors.error else colors.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    DebtStatusChip(debt)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = CurrencyFormatter.formatVnd(debt.remainAmount),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (debt.isOverdue) colors.error else colors.onSurface
                    )
                    Text(
                        text = stringResource(R.string.m7_detail_remain),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            if (debt.paidAmount > 0L && debt.totalAmount > 0L) PaidProgress(debt)
        }
    }
}

/** Thanh tiến độ trả nợ của khoản đã trả một phần: màu xanh thành công vì đó là phần đã trả, không phải cảnh báo. */
@Composable
private fun PaidProgress(debt: SupplierDebt) {
    val fraction = (debt.paidAmount.toFloat() / debt.totalAmount.toFloat()).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LinearProgressIndicator(
            progress = { fraction },
            color = ChipTone.Success.accentColor(),
            drawStopIndicator = {},
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
        )
        Text(
            text = stringResource(
                R.string.m7_row_paid_progress,
                CurrencyFormatter.formatVnd(debt.paidAmount),
                CurrencyFormatter.formatVnd(debt.totalAmount)
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
