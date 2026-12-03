package com.pos.tax.reconciliation.ui.feature.reports.components.profit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.size
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.ProfitLoss
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.keepCurrencyTogether
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportShareBar
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportStat
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportStatTrio
import com.pos.tax.reconciliation.ui.feature.reports.components.amountColor
import com.pos.tax.reconciliation.ui.feature.reports.components.charts.compactMoneyText
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.feature.reports.percentOfRevenue
import com.pos.tax.reconciliation.ui.feature.reports.profitChange
import com.pos.tax.reconciliation.ui.feature.reports.revenueShare
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import com.pos.tax.reconciliation.ui.theme.chartTransfer
import com.pos.tax.reconciliation.ui.theme.successContent

/**
 * Net profit as the big figure the screen opens with, how it moved against the previous period (when that is known),
 * and the two margins that say whether prices cover costs: gross over net revenue, net over net revenue.
 */
@Composable
fun ProfitLossHero(pl: ProfitLoss, previous: ProfitLoss? = null, modifier: Modifier = Modifier) {
    val grossMargin = percentOfRevenue(pl.grossProfit, pl.netRevenue)
    val netMargin = percentOfRevenue(pl.netProfit, pl.netRevenue)
    val dash = stringResource(R.string.rep_pl_margin_none)
    AppSurfaceCard(modifier = modifier.testTag("rep_pl_hero"), raised = true) {
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxWidth().padding(PosSpacing.l).semantics(mergeDescendants = true) {}
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
                Text(stringResource(R.string.rep_pl_net_profit), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(money(pl.netProfit), MoneyTextStyles.large(), amountColor(pl.netProfit), autoSize = true)
            }
            ProfitChangeLine(pl.netProfit, previous?.netProfit)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ReportStatTrio(
                listOf(
                    ReportStat(stringResource(R.string.rep_pl_gross_margin), grossMargin?.let { stringResource(R.string.rep_pl_percent, it) } ?: dash),
                    ReportStat(stringResource(R.string.rep_pl_net_margin), netMargin?.let { stringResource(R.string.rep_pl_percent, it) } ?: dash)
                )
            )
        }
    }
}

/** "▲ 18% so với kỳ trước (+520 k)"; arrow and words carry the direction, color only backs them up. */
@Composable
private fun ProfitChangeLine(current: Long, previous: Long?) {
    val change = profitChange(current, previous) ?: return
    val (icon, color) = when {
        change.amount > 0L -> Icons.Default.ArrowUpward to successContent()
        change.amount < 0L -> Icons.Default.ArrowDownward to MaterialTheme.colorScheme.error
        else -> Icons.Default.Remove to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val amount = (if (change.amount > 0L) "+" else if (change.amount < 0L) "-" else "") + compactMoneyText(Math.abs(change.amount))
    val text = when {
        change.amount == 0L -> stringResource(R.string.rep_pl_change_flat)
        change.percent != null -> stringResource(R.string.rep_pl_change_percent, Math.abs(change.percent), amount)
        else -> stringResource(R.string.rep_pl_change_amount, amount)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = Modifier.testTag("rep_pl_change")) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(PosSize.iconSmall))
        Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/**
 * The M11-R4 lines as a waterfall: net revenue, minus cost of goods = gross profit, minus operating expense, payment
 * fees and shrinkage = net profit. Every line carries its percent of net revenue and a thin bar; deductions are
 * negative figures. The "provisional" note stays under the table.
 */
@Composable
fun ProfitLossTable(pl: ProfitLoss, modifier: Modifier = Modifier) {
    val revenue = pl.netRevenue
    val neutral = MaterialTheme.colorScheme.outline
    val cost = chartTransfer()
    AppSurfaceCard(modifier = modifier.testTag("rep_profit_loss")) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.m), modifier = Modifier.fillMaxWidth().padding(PosSpacing.l)) {
            ProfitLine(stringResource(R.string.rep_pl_net_revenue), pl.netRevenue, revenue, MaterialTheme.colorScheme.primary, showPercent = false)
            ProfitLine(stringResource(R.string.rep_pl_cogs), -pl.costOfGoods, revenue, neutral)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ProfitLine(stringResource(R.string.rep_pl_gross), pl.grossProfit, revenue, successContent(), emphasis = true)
            ProfitLine(stringResource(R.string.rep_pl_opex), -pl.operatingExpense, revenue, cost)
            ProfitLine(stringResource(R.string.rep_pl_fees), -pl.paymentFees, revenue, cost)
            ProfitLine(stringResource(R.string.rep_pl_shrinkage), -pl.shrinkage, revenue, cost)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ProfitLine(stringResource(R.string.rep_pl_net_profit), pl.netProfit, revenue, successContent(), emphasis = true)
            Text(
                stringResource(R.string.rep_pl_note),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Label with its percent of revenue, the figure on the right, and a bar under both. A loss shows red and no bar. */
@Composable
private fun ProfitLine(label: String, amount: Long, revenue: Long, barColor: Color, emphasis: Boolean = false, showPercent: Boolean = true) {
    val percent = if (showPercent) percentOfRevenue(if (emphasis) amount else Math.abs(amount), revenue) else null
    val valueColor = if (emphasis) amountColor(amount) else Color.Unspecified
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Text(
                label, style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (emphasis) FontWeight.Bold else FontWeight.Normal,
                color = if (emphasis) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (percent != null) {
                Text(
                    stringResource(R.string.rep_pl_percent_of_revenue, percent),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                money(amount).keepCurrencyTogether(), style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (emphasis) FontWeight.Bold else FontWeight.Normal, color = valueColor,
                textAlign = TextAlign.End, modifier = Modifier.weight(1f)
            )
        }
        if (revenue > 0L) ReportShareBar(revenueShare(Math.abs(amount).takeIf { amount >= 0L || !emphasis } ?: 0L, revenue), color = barColor)
    }
}
