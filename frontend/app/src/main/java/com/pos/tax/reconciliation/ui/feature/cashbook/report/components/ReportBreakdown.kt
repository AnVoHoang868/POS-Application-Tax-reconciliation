package com.pos.tax.reconciliation.ui.feature.cashbook.report.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookReport
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.BarItem
import com.pos.tax.reconciliation.ui.common.BarSegment
import com.pos.tax.reconciliation.ui.common.BreakdownBars
import com.pos.tax.reconciliation.ui.common.CashflowIconTile
import com.pos.tax.reconciliation.ui.common.SplitBar
import com.pos.tax.reconciliation.ui.common.percentSplit
import com.pos.tax.reconciliation.ui.feature.account.components.txnPresentation
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatSignedLedger
import com.pos.tax.reconciliation.ui.feature.cashbook.report.CashbookReportUiEvent
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.cashflowTone

/** Thanh Thu-Chi của kỳ (tổng kỳ, không phải theo ngày) kèm chú thích có phần trăm. */
@Composable
internal fun ReportSplitCard(report: CashbookReport, modifier: Modifier = Modifier) {
    val pct = percentSplit(listOf(report.totalIn, report.totalOut))
    val empty = report.totalIn <= 0 && report.totalOut <= 0
    val description = stringResource(
        R.string.m9_rpt_chart_desc, MoneyInput.format(report.totalIn).removeSuffix(" đ"), pct[0], MoneyInput.format(report.totalOut).removeSuffix(" đ"), pct[1]
    )
    AppSurfaceCard(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.m9_rpt_chart_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            SplitBar(
                listOf(
                    BarSegment(report.totalIn, cashflowTone(CashflowKind.Income).accent),
                    BarSegment(report.totalOut, cashflowTone(CashflowKind.Expense).accent)
                ),
                description = if (empty) stringResource(R.string.m9_rpt_chart_empty) else description,
                height = 14.dp
            )
            if (empty) {
                Text(
                    stringResource(R.string.m9_rpt_chart_empty),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Legend(CashflowKind.Income, stringResource(R.string.m9_rpt_chart_income, pct[0]))
                    Legend(CashflowKind.Expense, stringResource(R.string.m9_rpt_chart_expense, pct[1]))
                }
            }
        }
    }
}

@Composable
private fun Legend(kind: CashflowKind, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CashflowIconTile(kind, size = 16.dp)
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "Theo loại giao dịch": thu gọn mặc định (xem trước số loại), mở ra là thanh ngang vẽ bằng Canvas. */
@Composable
internal fun BreakdownSection(
    report: CashbookReport,
    expanded: Boolean,
    onEvent: (CashbookReportUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    AppSurfaceCard(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable { onEvent(CashbookReportUiEvent.OnToggleBreakdown) }
                .padding(horizontal = 16.dp)
        ) {
            Text(
                stringResource(R.string.m9_rpt_breakdown_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (!expanded) {
                Text(
                    stringResource(R.string.m9_rpt_breakdown_count, report.breakdown.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
            Icon(Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.rotate(rotation).size(24.dp))
        }
        if (expanded) BreakdownContent(report, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
    }
}

@Composable
private fun BreakdownContent(report: CashbookReport, modifier: Modifier) {
    val nets = report.breakdown.map { it.totalIn - it.totalOut }
    val max = nets.maxOfOrNull { kotlin.math.abs(it) }?.takeIf { it > 0 } ?: 1L
    val inColor = cashflowTone(CashflowKind.Income).accent
    val outColor = cashflowTone(CashflowKind.Expense).accent
    val items = report.breakdown.mapIndexed { i, b ->
        val net = nets[i]
        val label = stringResource(txnPresentation(b.txnType, net).labelRes)
        val text = formatSignedLedger(net)
        BarItem(
            label = label,
            valueText = text,
            ratio = kotlin.math.abs(net).toFloat() / max,
            color = if (net >= 0) inColor else outColor,
            description = stringResource(R.string.m9_rpt_breakdown_item_desc, label, text.removeSuffix(" đ"))
        )
    }
    BreakdownBars(items, modifier)
}
