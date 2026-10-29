package com.pos.tax.reconciliation.ui.feature.cashbook.report.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.cashbook.ReportLine
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.CashflowIconTile
import com.pos.tax.reconciliation.ui.feature.account.components.TxnKind
import com.pos.tax.reconciliation.ui.feature.account.components.txnPresentation
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookStatusBadge
import com.pos.tax.reconciliation.ui.feature.cashbook.components.StatusBadgeKind
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatBalance
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatSignedLedger
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.amountTextColor

/** Các dòng sổ của một ngày (giờ Việt Nam), giữ thứ tự máy chủ. */
internal data class DayGroup(val date: VnDate?, val lines: List<ReportLine>) {
    val key: String get() = "day_${date?.toDisplay()}_${lines.first().id}"
}

internal fun groupLinesByDay(lines: List<ReportLine>): List<DayGroup> {
    val out = ArrayList<DayGroup>()
    var currentDay: VnDate? = null
    var bucket = ArrayList<ReportLine>()
    lines.forEach { l ->
        val day = VnTime.dateOf(l.occurredAt)
        if (bucket.isNotEmpty() && day != currentDay) {
            out += DayGroup(currentDay, bucket)
            bucket = ArrayList()
        }
        currentDay = day
        bucket += l
    }
    if (bucket.isNotEmpty()) out += DayGroup(currentDay, bucket)
    return out
}

/** Thẻ chung của một ngày: mỗi dòng hai tầng, đường kẻ lùi 60dp. */
@Composable
internal fun DayCard(
    group: DayGroup,
    showBalanceAfter: Boolean,
    showAccountName: Boolean,
    modifier: Modifier,
    onOpenExpense: (String) -> Unit
) {
    AppSurfaceCard(modifier) {
        group.lines.forEachIndexed { index, line ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = 60.dp), color = MaterialTheme.colorScheme.outlineVariant)
            LedgerRow(line, showBalanceAfter, showAccountName, onOpenExpense)
        }
    }
}

/**
 * Dòng 1: mô tả (ghi chú, mã phiếu, nhãn loại) + số tiền có dấu. Dòng 2: loại, tài khoản (khi xem tất cả), giờ;
 * "Số dư sau" chỉ khi xem một tài khoản. Chỉ dòng có mã phiếu mới chạm mở chi tiết.
 */
@Composable
internal fun LedgerRow(
    line: ReportLine,
    showBalanceAfter: Boolean,
    showAccountName: Boolean,
    onOpenExpense: (String) -> Unit
) {
    val presentation = txnPresentation(line.txnType, line.signedAmount, line.refType)
    val kind = when (presentation.kind) {
        TxnKind.INCOME_IN -> CashflowKind.Income
        TxnKind.EXPENSE_OUT -> CashflowKind.Expense
        TxnKind.REVERSAL -> CashflowKind.Reversal
        TxnKind.OTHER -> CashflowKind.Neutral
    }
    val typeLabel = stringResource(presentation.labelRes)
    val primary = (line.note?.takeIf { it.isNotBlank() } ?: line.expenseCode)?.takeIf { it.isNotBlank() } ?: typeLabel
    val secondary = buildList {
        if (primary != typeLabel) add(typeLabel)
        if (showAccountName) line.accountName?.takeIf { it.isNotBlank() }?.let { add(it) }
        add(VnTime.formatTime(line.occurredAt))
    }.joinToString(" · ")
    val target = line.refId?.takeIf { line.expenseCode != null }
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (target != null) Modifier.clickable { onOpenExpense(target) } else Modifier)
            .heightIn(min = 60.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        CashflowIconTile(
            kind, size = 36.dp,
            iconOverride = if (kind == CashflowKind.Neutral) {
                if (line.signedAmount < 0) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward
            } else null
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(primary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (kind == CashflowKind.Reversal) CashbookStatusBadge(StatusBadgeKind.Reversal)
            Text(secondary, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatSignedLedger(line.signedAmount).replace(" đ", " đ"),
                    style = MoneyTextStyles.row(),
                    color = amountTextColor(if (line.signedAmount >= 0) CashflowKind.Income else CashflowKind.Expense)
                )
                if (target != null) {
                    Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
            if (showBalanceAfter) line.balanceAfter?.let {
                Text(
                    stringResource(R.string.m9_rpt_line_balance_after, formatBalance(it)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
