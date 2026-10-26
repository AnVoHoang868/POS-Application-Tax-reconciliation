package com.pos.tax.reconciliation.ui.feature.supplier_debts.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtStatus
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtSummary
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebt
import com.pos.tax.reconciliation.domain.model.supplierdebt.TopSupplierDebt
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.feature.supplier_debts.DebtQuickFilter
import com.pos.tax.reconciliation.ui.feature.suppliers.components.formatSupplierDate

/** Trạng thái hiển thị của khoản nợ; quá hạn nổi bật hơn trạng thái thường. */
@Composable
internal fun DebtStatusChip(debt: SupplierDebt, modifier: Modifier = Modifier) {
    when {
        debt.isOverdue -> AppStatusChip(
            text = if (debt.overdueDays > 0) stringResource(R.string.m7_row_overdue, debt.overdueDays)
            else stringResource(R.string.m7_row_overdue_today),
            tone = ChipTone.Error,
            modifier = modifier
        )
        else -> {
            val (res, tone) = when (debt.status) {
                DebtStatus.UNPAID -> R.string.m3_debt_status_unpaid to ChipTone.Warning
                DebtStatus.PARTIAL -> R.string.m3_debt_status_partial to ChipTone.Info
                DebtStatus.PAID -> R.string.m3_debt_status_paid to ChipTone.Success
                DebtStatus.CANCELLED -> R.string.m7_status_cancelled to ChipTone.Neutral
                DebtStatus.UNKNOWN -> R.string.m3_status_other to ChipTone.Neutral
            }
            AppStatusChip(stringResource(res), tone, modifier)
        }
    }
}

/** Tổng quan: tổng còn nợ, phần quá hạn và số khoản / nhà cung cấp đang nợ. */
@Composable
internal fun DebtSummaryCard(summary: DebtSummary, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.m7_summary_total),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                CurrencyFormatter.formatVnd(summary.totalRemain),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                stringResource(R.string.m7_summary_open_count, summary.openDebtCount, summary.supplierCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (summary.overdueRemain > 0L) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppStatusChip(
                        stringResource(R.string.m7_summary_overdue_chip, summary.overdueDebtCount),
                        ChipTone.Error
                    )
                    Text(
                        CurrencyFormatter.formatVnd(summary.overdueRemain),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

/** Nhà cung cấp nợ nhiều nhất; chạm để lọc sổ nợ theo nhà cung cấp đó. */
@Composable
internal fun TopSuppliersRow(
    suppliers: List<TopSupplierDebt>,
    selected: TopSupplierDebt?,
    onSelect: (TopSupplierDebt) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (suppliers.isEmpty() && selected == null) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.m7_top_title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            if (selected != null) {
                PillChip(
                    label = selected.name,
                    selected = true,
                    onClick = onClear,
                    leadingIcon = Icons.Default.Close
                )
            }
            suppliers.filter { it.supplierId != selected?.supplierId }.forEach { top ->
                PillChip(
                    label = stringResource(R.string.m7_top_item, top.name, CurrencyFormatter.formatVnd(top.remainAmount)),
                    selected = false,
                    onClick = { onSelect(top) }
                )
            }
        }
    }
}

@Composable
internal fun DebtFilterRow(selected: DebtQuickFilter, onSelect: (DebtQuickFilter) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
    ) {
        DebtQuickFilter.entries.forEach { filter ->
            val label = when (filter) {
                DebtQuickFilter.ALL -> R.string.m7_filter_all
                DebtQuickFilter.OVERDUE -> R.string.m7_filter_overdue
                DebtQuickFilter.UNPAID -> R.string.m7_filter_unpaid
                DebtQuickFilter.PARTIAL -> R.string.m7_filter_partial
                DebtQuickFilter.PAID -> R.string.m7_filter_paid
            }
            PillChip(stringResource(label), selected == filter, { onSelect(filter) })
        }
    }
}

/** Một khoản nợ trong danh sách: nhà cung cấp, phiếu nhập, hạn trả và số còn nợ. */
@Composable
internal fun DebtListCard(debt: SupplierDebt, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val due = formatSupplierDate(debt.dueDate)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    debt.supplier.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                DebtStatusChip(debt)
            }
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.m7_row_receipt, debt.receipt.receiptCode),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        if (due.isNotEmpty()) stringResource(R.string.m3_debt_due, due) else stringResource(R.string.m3_debt_no_due),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (debt.isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    CurrencyFormatter.formatVnd(debt.remainAmount),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (debt.isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

internal fun formatDebtTime(iso: String?): String = IsoDate.formatDateTime(iso)
