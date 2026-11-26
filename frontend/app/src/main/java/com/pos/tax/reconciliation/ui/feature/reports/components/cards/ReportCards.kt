package com.pos.tax.reconciliation.ui.feature.reports.components.cards

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.ReportCard
import com.pos.tax.reconciliation.ui.feature.reports.ReportsUiEvent
import com.pos.tax.reconciliation.ui.feature.reports.ReportsUiState
import com.pos.tax.reconciliation.ui.feature.reports.cardTitleRes
import com.pos.tax.reconciliation.ui.feature.reports.components.amountColor
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.feature.reports.components.rangeText
import com.pos.tax.reconciliation.ui.feature.reports.formatQuantity
import com.pos.tax.reconciliation.ui.feature.reports.hasNoActivity
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import com.pos.tax.reconciliation.ui.theme.successContent

/** The five cards of the Reports tab, in reading order. [onOpen] is called with the tapped card. */
fun LazyListScope.reportCardItems(state: ReportsUiState, onEvent: (ReportsUiEvent) -> Unit, onOpen: (ReportCard) -> Unit) {
    val retry = { card: ReportCard -> onEvent(ReportsUiEvent.OnRetry(card)) }
    val pickRange = { onEvent(ReportsUiEvent.OnPeriod(PeriodEvent.OnOpenPicker)) }

    item(key = "card_revenue") {
        ReportCardFrame(
            title = cardTitleRes(ReportCard.Revenue), section = state.revenue,
            isEmpty = { it.hasNoActivity() },
            emptyMessage = stringResource(R.string.rep_card_empty_period, rangeText(state.period.range)),
            onClick = { onOpen(ReportCard.Revenue) }, onRetry = { retry(ReportCard.Revenue) }, onPickRange = pickRange,
            tag = "rep_card_revenue", modifier = Modifier.cardPadding()
        ) { report ->
            Figure(money(report.totalNetRevenue), amountColor(report.totalNetRevenue))
            SupportLine(stringResource(R.string.rep_rev_orders_count, report.totalOrders))
            state.revenueChangePercent?.let { ChangeLine(it) }
        }
    }
    item(key = "card_profit_loss") {
        ReportCardFrame(
            title = cardTitleRes(ReportCard.ProfitLoss), section = state.profitLoss, isEmpty = { false },
            emptyMessage = "", onClick = { onOpen(ReportCard.ProfitLoss) }, onRetry = { retry(ReportCard.ProfitLoss) },
            onPickRange = pickRange, tag = "rep_card_profit_loss", modifier = Modifier.cardPadding()
        ) { pl ->
            Figure(money(pl.netProfit), amountColor(pl.netProfit))
            SupportLine(stringResource(R.string.rep_card_gross, money(pl.grossProfit)))
        }
    }
    item(key = "card_cashflow") {
        ReportCardFrame(
            title = cardTitleRes(ReportCard.Cashflow), section = state.cashflow,
            isEmpty = { it.hasNoActivity() },
            emptyMessage = stringResource(R.string.rep_card_empty_period, rangeText(state.period.range)),
            onClick = { onOpen(ReportCard.Cashflow) }, onRetry = { retry(ReportCard.Cashflow) }, onPickRange = pickRange,
            tag = "rep_card_cashflow", modifier = Modifier.cardPadding()
        ) { report ->
            Figure(money(report.totalReceived), amountColor(report.totalReceived))
            SupportLine(stringResource(R.string.rep_card_cf_net, money(report.net)))
        }
    }
    item(key = "card_products") {
        ReportCardFrame(
            title = cardTitleRes(ReportCard.Products), section = state.top, isEmpty = { it.isEmpty() },
            emptyMessage = stringResource(R.string.rep_card_empty_period, rangeText(state.period.range)),
            onClick = { onOpen(ReportCard.Products) }, onRetry = { retry(ReportCard.Products) }, onPickRange = pickRange,
            tag = "rep_card_products", modifier = Modifier.cardPadding()
        ) { products ->
            val best = products.first()
            Text(
                best.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            SupportLine(stringResource(R.string.rep_top_figures, formatQuantity(best.quantity), money(best.revenue)))
        }
    }
    item(key = "card_inventory") {
        ReportCardFrame(
            title = cardTitleRes(ReportCard.Inventory), section = state.inventory,
            isEmpty = { it.items.isEmpty() && it.productCount == 0 },
            emptyMessage = stringResource(R.string.rep_card_empty_inventory),
            onClick = { onOpen(ReportCard.Inventory) }, onRetry = { retry(ReportCard.Inventory) }, onPickRange = pickRange,
            tag = "rep_card_inventory", modifier = Modifier.cardPadding()
        ) { page ->
            Figure(money(page.totalValue), MaterialTheme.colorScheme.onSurface)
            SupportLine(stringResource(R.string.rep_card_inv_products, page.productCount))
        }
    }
}

private fun Modifier.cardPadding() = padding(horizontal = PosSpacing.l)

@Composable
private fun Figure(text: String, color: Color) = MoneyText(text, MoneyTextStyles.large(), color, autoSize = true)

@Composable
private fun SupportLine(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Up in the success color, down in the error color, no change in the muted one. */
@Composable
private fun ChangeLine(percent: Int) {
    val (text, color) = when {
        percent > 0 -> stringResource(R.string.rep_card_delta_up, percent) to successContent()
        percent < 0 -> stringResource(R.string.rep_card_delta_down, -percent) to MaterialTheme.colorScheme.error
        else -> stringResource(R.string.rep_card_delta_flat) to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = color)
}
