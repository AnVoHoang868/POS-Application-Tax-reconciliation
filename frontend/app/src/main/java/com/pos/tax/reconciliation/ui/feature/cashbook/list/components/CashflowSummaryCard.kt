package com.pos.tax.reconciliation.ui.feature.cashbook.list.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseSummary
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.BarSegment
import com.pos.tax.reconciliation.ui.common.CashflowIconTile
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.SplitBar
import com.pos.tax.reconciliation.ui.common.rememberCountUp
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatBalance
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.cashflowTone
import com.pos.tax.reconciliation.ui.theme.successContent

/**
 * Thẻ tổng S1 (nổi): chênh lệch lớn (đếm lên), thanh tỉ lệ Chi : Thu theo `summary` của máy chủ (không tự cộng các trang),
 * hai số Chi và Thu khác, chú thích "Không tính phiếu đã hủy". Trình đọc màn hình nghe một câu gộp.
 */
@Composable
internal fun CashflowSummaryCard(summary: ExpenseSummary, modifier: Modifier = Modifier, compact: Boolean = isLowScreen()) {
    val scheme = MaterialTheme.colorScheme
    val net = rememberCountUp(summary.net)
    val netText = (if (summary.net > 0) "+" else "") + formatBalance(net)
    val description = stringResource(
        R.string.m9_list_summary_desc, summary.count.toInt(),
        MoneyInput.format(summary.totalExpense).removeSuffix(" đ"),
        MoneyInput.format(summary.totalOtherIncome).removeSuffix(" đ"),
        (if (summary.net < 0) "âm " else "") + MoneyInput.format(kotlin.math.abs(summary.net)).removeSuffix(" đ")
    )
    val expenseTone = cashflowTone(CashflowKind.Expense)
    val incomeTone = cashflowTone(CashflowKind.Income)
    if (compact) {
        CompactSummary(summary, netText, description, modifier)
        return
    }
    AppSurfaceCard(raised = true, modifier = modifier.testTag("m9_summary")) {
        Column(
            Modifier.padding(16.dp).semantics(mergeDescendants = true) { contentDescription = description },
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.m9_list_summary_title), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                Text(
                    stringResource(R.string.m9_list_summary_count, summary.count.toInt()),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(scheme.surfaceContainerHighest).padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            MoneyText(
                text = netText,
                style = MoneyTextStyles.large(),
                color = if (summary.net > 0) successContent() else scheme.onSurface,
                autoSize = true,
                semanticsText = netText
            )
            SplitBar(
                segments = listOf(BarSegment(summary.totalExpense, expenseTone.accent), BarSegment(summary.totalOtherIncome, incomeTone.accent)),
                description = null
            )
            val stacked = LocalDensity.current.fontScale >= 1.3f
            if (stacked) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryHalf(CashflowKind.Expense, stringResource(R.string.m9_type_expense), summary.totalExpense)
                    SummaryHalf(CashflowKind.Income, stringResource(R.string.m9_type_income), summary.totalOtherIncome)
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SummaryHalf(CashflowKind.Expense, stringResource(R.string.m9_type_expense), summary.totalExpense, Modifier.weight(1f))
                    SummaryHalf(CashflowKind.Income, stringResource(R.string.m9_type_income), summary.totalOtherIncome, Modifier.weight(1f))
                }
            }
            Text(stringResource(R.string.m9_list_summary_note), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SummaryHalf(kind: CashflowKind, label: String, amount: Long, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CashflowIconTile(kind, size = 24.dp)
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MoneyText(
                MoneyInput.format(amount),
                style = MoneyTextStyles.medium(),
                color = if (kind == CashflowKind.Income) successContent() else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/** Màn thấp (< 700dp): thẻ tổng thu gọn còn chênh lệch, thanh tỉ lệ nhỏ và một dòng Chi · Thu để chừa chỗ cho danh sách. */
@Composable
internal fun isLowScreen(): Boolean = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 700

@Composable
private fun CompactSummary(summary: ExpenseSummary, netText: String, description: String, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    AppSurfaceCard(raised = true, modifier = modifier.testTag("m9_summary")) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp).semantics(mergeDescendants = true) { contentDescription = description },
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.m9_list_summary_title), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                MoneyText(
                    netText, MoneyTextStyles.row(),
                    if (summary.net > 0) successContent() else scheme.onSurface,
                    modifier = Modifier.weight(1f), autoSize = true, textAlign = androidx.compose.ui.text.style.TextAlign.End, fillWidth = true
                )
            }
            SplitBar(
                segments = listOf(
                    BarSegment(summary.totalExpense, cashflowTone(CashflowKind.Expense).accent),
                    BarSegment(summary.totalOtherIncome, cashflowTone(CashflowKind.Income).accent)
                ),
                description = null,
                height = 6.dp
            )
            Text(
                stringResource(R.string.m9_list_summary_line, MoneyInput.format(summary.totalExpense), MoneyInput.format(summary.totalOtherIncome)),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant
            )
        }
    }
}
