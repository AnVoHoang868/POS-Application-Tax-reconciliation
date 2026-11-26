package com.pos.tax.reconciliation.ui.feature.reports.components.profit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.ProfitLoss
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportStatRow
import com.pos.tax.reconciliation.ui.feature.reports.components.amountColor
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Net profit as the big figure the screen opens with; the table below shows how it is made. */
@Composable
fun ProfitLossHero(pl: ProfitLoss, modifier: Modifier = Modifier) {
    AppSurfaceCard(modifier = modifier.testTag("rep_pl_hero"), raised = true) {
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
            modifier = Modifier.fillMaxWidth().padding(PosSpacing.l).semantics(mergeDescendants = true) {}
        ) {
            Text(stringResource(R.string.rep_pl_net_profit), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MoneyText(money(pl.netProfit), MoneyTextStyles.large(), amountColor(pl.netProfit), autoSize = true)
        }
    }
}

/**
 * The M11-R4 lines top to bottom: net revenue, cost of goods, gross profit (bold), operating expense, payment fees,
 * shrinkage (noted as provisional) and the bottom line, with the "provisional" note under the table.
 */
@Composable
fun ProfitLossTable(pl: ProfitLoss, modifier: Modifier = Modifier) {
    AppSurfaceCard(modifier = modifier.testTag("rep_profit_loss")) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = Modifier.fillMaxWidth().padding(PosSpacing.l)) {
            ReportStatRow(stringResource(R.string.rep_pl_net_revenue), money(pl.netRevenue))
            ReportStatRow(stringResource(R.string.rep_pl_cogs), money(pl.costOfGoods))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ReportStatRow(stringResource(R.string.rep_pl_gross), money(pl.grossProfit), emphasis = true, valueColor = amountColor(pl.grossProfit))
            ReportStatRow(stringResource(R.string.rep_pl_opex), money(pl.operatingExpense))
            ReportStatRow(stringResource(R.string.rep_pl_fees), money(pl.paymentFees))
            ReportStatRow(stringResource(R.string.rep_pl_shrinkage), money(pl.shrinkage))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ReportStatRow(stringResource(R.string.rep_pl_net_profit), money(pl.netProfit), emphasis = true, valueColor = amountColor(pl.netProfit))
            Text(
                stringResource(R.string.rep_pl_note),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = PosSpacing.s)
            )
        }
    }
}
