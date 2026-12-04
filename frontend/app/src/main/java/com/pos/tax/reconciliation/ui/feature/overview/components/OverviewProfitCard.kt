package com.pos.tax.reconciliation.ui.feature.overview.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.ProfitLoss
import com.pos.tax.reconciliation.ui.common.keepCurrencyTogether
import com.pos.tax.reconciliation.ui.feature.overview.ProfitSplit
import com.pos.tax.reconciliation.ui.feature.overview.ProfitVerdict
import com.pos.tax.reconciliation.ui.feature.overview.isEmptyPeriod
import com.pos.tax.reconciliation.ui.feature.overview.profitSplit
import com.pos.tax.reconciliation.ui.feature.overview.profitVerdict
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.components.charts.compactMoneyText
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import com.pos.tax.reconciliation.ui.theme.chartTransfer
import com.pos.tax.reconciliation.ui.theme.successContent

private val BAR_HEIGHT = PosSpacing.m
private val DOT_SIZE = PosSpacing.s + PosSpacing.xs / 2
private const val PERCENT = 100f
private const val PERCENT_WEIGHT = 0.4f

/**
 * Profit card: the net result as one big number with its margin, then one bar showing where each unit of revenue went
 * (cost of goods, other expenses, profit kept) and a three line legend with amount and share. The full table lives on
 * the Lãi lỗ screen. In a loss the bar turns to what was spent and the part beyond revenue is red.
 */
@Composable
fun OverviewProfitCard(profit: ReportSection<ProfitLoss>, onRetry: () -> Unit, onDetail: () -> Unit, modifier: Modifier = Modifier) {
    OverviewCard(stringResource(R.string.ov_profit_title), tag = "ov_profit", onDetail = onDetail, modifier = modifier) {
        OverviewSectionBody(profit, onRetry) { report ->
            if (report.isEmptyPeriod()) {
                Text(
                    stringResource(R.string.ov_empty_period), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("ov_profit_empty")
                )
            } else {
                ProfitHero(report)
                profitSplit(report)?.let { ProfitBreakdown(it) }
            }
        }
    }
}

@Composable
private fun ProfitHero(report: ProfitLoss) {
    val verdict = profitVerdict(report.netProfit)
    val color = when (verdict) {
        ProfitVerdict.Profit -> successContent()
        ProfitVerdict.Loss -> MaterialTheme.colorScheme.error
        ProfitVerdict.Even -> MaterialTheme.colorScheme.onSurface
    }
    val label = stringResource(
        when (verdict) {
            ProfitVerdict.Profit -> R.string.ov_profit_label_gain
            ProfitVerdict.Loss -> R.string.ov_profit_label_loss
            ProfitVerdict.Even -> R.string.ov_profit_even
        }
    )
    val summary = when (verdict) {
        ProfitVerdict.Profit -> stringResource(R.string.ov_profit_gain, money(report.netProfit))
        ProfitVerdict.Loss -> stringResource(R.string.ov_profit_loss, money(-report.netProfit))
        ProfitVerdict.Even -> label
    }
    val margin = profitSplit(report)?.let { stringResource(R.string.ov_profit_margin, it.marginPercent) }
        ?: stringResource(R.string.ov_profit_margin_none)
    Column(
        verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = summary }.testTag("ov_profit_verdict")
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            compactMoneyText(Math.abs(report.netProfit)).keepCurrencyTogether(),
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = color
        )
        Text(
            stringResource(R.string.ov_profit_revenue_margin, compactMoneyText(report.netRevenue), margin),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ProfitBreakdown(split: ProfitSplit) {
    val costColor = MaterialTheme.colorScheme.outline
    val expenseColor = chartTransfer()
    val profitColor = successContent()
    val lossColor = MaterialTheme.colorScheme.error
    val isLoss = split.profit < 0L
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.m), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(BAR_HEIGHT).clip(RoundedCornerShape(BAR_HEIGHT))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clearAndSetSemantics {}.testTag("ov_profit_bar")
        ) {
            Segment(split.costShare, costColor)
            Segment(split.expenseShare, expenseColor)
            Segment(split.profitShare, profitColor)
            Segment(split.overflowShare, lossColor)
        }
        LegendRow(stringResource(R.string.ov_profit_seg_cost), split.cost, if (isLoss) null else split.costShare, costColor)
        LegendRow(stringResource(R.string.ov_profit_seg_expense), split.expense, if (isLoss) null else split.expenseShare, expenseColor)
        if (isLoss) {
            LegendRow(stringResource(R.string.ov_profit_seg_loss), -split.profit, null, lossColor)
        } else {
            LegendRow(stringResource(R.string.ov_profit_seg_profit), split.profit, split.profitShare, profitColor)
        }
    }
}

@Composable
private fun RowScope.Segment(share: Float, color: Color) {
    if (share > 0f) Box(Modifier.weight(share).height(BAR_HEIGHT).background(color))
}

/** Dot in the segment color, the name, the amount in short form and, when [share] is given, its percent of revenue. */
@Composable
private fun LegendRow(label: String, amount: Long, share: Float?, color: Color) {
    val percent = share?.let { Math.round(it * PERCENT) }
    val amountText = compactMoneyText(amount)
    val description = if (percent != null) stringResource(R.string.ov_profit_legend_desc, label, amountText, percent)
    else stringResource(R.string.ov_profit_legend_desc_plain, label, amountText)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = description }
    ) {
        Box(Modifier.size(DOT_SIZE).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            amountText.keepCurrencyTogether(), style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End
        )
        if (percent != null) {
            Text(
                stringResource(R.string.ov_profit_legend_percent, percent), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(PERCENT_WEIGHT)
            )
        }
    }
}
