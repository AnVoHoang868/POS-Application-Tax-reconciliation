package com.pos.tax.reconciliation.ui.feature.reports.components.cashflow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.CashflowDay
import com.pos.tax.reconciliation.domain.model.reports.CashflowReport
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.BarSegment
import com.pos.tax.reconciliation.ui.common.SplitBar
import com.pos.tax.reconciliation.ui.common.keepCurrencyTogether
import com.pos.tax.reconciliation.ui.common.percentSplit
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportShareBar
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportStatRow
import com.pos.tax.reconciliation.ui.feature.reports.components.amountColor
import com.pos.tax.reconciliation.ui.feature.reports.components.charts.StackedBarChart
import com.pos.tax.reconciliation.ui.feature.reports.components.charts.StackedValue
import com.pos.tax.reconciliation.ui.feature.reports.components.charts.extremeIndices
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.feature.reports.fullDayLabel
import com.pos.tax.reconciliation.ui.feature.reports.shortDayLabel
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Cash against transfers: one proportion bar and a legend row with the amount of each. */
@Composable
fun CashflowSplitCard(report: CashflowReport) {
    val cashColor = MaterialTheme.colorScheme.primary
    val transferColor = MaterialTheme.colorScheme.tertiary
    val (cashPercent, transferPercent) = percentSplit(listOf(report.totalCash, report.totalTransfer))
    val description = stringResource(R.string.rep_cf_split_desc, cashPercent, transferPercent)
    AppSurfaceCard(modifier = Modifier.testTag("rep_cashflow_split")) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = Modifier.fillMaxWidth().padding(PosSpacing.l)) {
            SplitBar(listOf(BarSegment(report.totalCash, cashColor), BarSegment(report.totalTransfer, transferColor)), description)
            LegendRow(cashColor, stringResource(R.string.rep_cf_cash), money(report.totalCash))
            LegendRow(transferColor, stringResource(R.string.rep_cf_transfer), money(report.totalTransfer))
        }
    }
}

@Composable
private fun LegendRow(color: Color, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
        Box(Modifier.size(PosSize.reportLegendDot).background(color, CircleShape))
        ReportStatRow(label, value, Modifier.weight(1f))
    }
}

/** Received money per day, cash under transfers; touching a day shows its split under the chart. */
@Composable
fun CashflowChartCard(days: List<CashflowDay>) {
    var selected by remember(days) { mutableStateOf<Int?>(null) }
    val values = days.map { StackedValue(it.cash, it.transfer) }
    val peak = extremeIndices(values.map { it.total })?.first
    val description = peak?.let {
        stringResource(R.string.rep_cf_chart_desc, days.size, money(values[it].total), fullDayLabel(days[it].date))
    }.orEmpty()
    val tooltip = selected?.let { days[it] }?.let {
        listOf(
            fullDayLabel(it.date),
            stringResource(R.string.rep_cf_tooltip_cash, money(it.cash)),
            stringResource(R.string.rep_cf_tooltip_transfer, money(it.transfer))
        )
    }.orEmpty()
    AppSurfaceCard(modifier = Modifier.testTag("rep_cashflow_chart")) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = Modifier.fillMaxWidth().padding(PosSpacing.l)) {
            Text(stringResource(R.string.rep_cf_chart_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            StackedBarChart(
                values = values, xLabels = days.map { shortDayLabel(it.date) },
                selected = selected, onSelect = { selected = it }, description = description, tooltip = tooltip
            )
        }
    }
}

/** One active day: date, how it was paid, the net after fees and refunds, and a bar of the day's takings against the busiest day. */
@Composable
fun CashflowDayRow(day: CashflowDay, share: Float, modifier: Modifier = Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
        modifier = modifier.fillMaxWidth().heightIn(min = PosSize.rowMin).padding(vertical = PosSpacing.xs)
            .semantics(mergeDescendants = true) {}.testTag("rep_cf_day_${day.date}")
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            Column(Modifier.weight(1f)) {
                Text(fullDayLabel(day.date), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.rep_cf_row_split, money(day.cash), money(day.transfer)),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    money(day.net).keepCurrencyTogether(),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    color = amountColor(day.net), textAlign = TextAlign.End
                )
                if (day.fees != 0L || day.refunded != 0L) {
                    Text(
                        stringResource(R.string.rep_cf_row_costs, money(day.fees), money(day.refunded)).keepCurrencyTogether(),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        ReportShareBar(share)
    }
}
