package com.pos.tax.reconciliation.ui.feature.reports.revenue

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.RevenueReport
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportDetailScaffold
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportScreenEffects
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportPaging
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportSummaryCard
import com.pos.tax.reconciliation.ui.feature.reports.components.amountColor
import com.pos.tax.reconciliation.ui.feature.reports.components.invoices.InvoiceSearchRow
import com.pos.tax.reconciliation.ui.feature.reports.components.invoices.PaymentFilterSheet
import com.pos.tax.reconciliation.ui.feature.reports.components.invoices.invoiceItems
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.feature.reports.components.rangeText
import com.pos.tax.reconciliation.ui.feature.reports.components.reportBlockStart
import com.pos.tax.reconciliation.ui.feature.reports.components.revenue.RevenueChartCard
import com.pos.tax.reconciliation.ui.feature.reports.components.sectionItems
import com.pos.tax.reconciliation.ui.feature.reports.hasNoActivity

/** Revenue sub screen (route `report_revenue`): figure, chart and the completed invoices behind it; a tap opens one read-only. */
@Composable
fun RevenueScreen(onNavigateBack: () -> Unit, onOpenInvoice: (String) -> Unit, viewModel: RevenueViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    ReportScreenEffects(viewModel.uiEffect, snackbarHostState) { viewModel.onEvent(RevenueUiEvent.OnConnectivityChanged(it)) }
    RevenueContent(uiState, viewModel::onEvent, onNavigateBack, onOpenInvoice, snackbarHostState)
}

@Composable
fun RevenueContent(
    uiState: RevenueUiState,
    onEvent: (RevenueUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenInvoice: (String) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val pickRange = { onEvent(RevenueUiEvent.OnPeriod(PeriodEvent.OnOpenPicker)) }
    ReportDetailScaffold(
        title = stringResource(R.string.rep_card_revenue),
        access = uiState.access, isOnline = uiState.isOnline, isReloading = uiState.revenue.isReloading,
        onBack = onNavigateBack, snackbarHostState = snackbarHostState,
        period = uiState.period, onPeriod = { onEvent(RevenueUiEvent.OnPeriod(it)) },
        paging = ReportPaging(uiState.invoices.hasMore, uiState.invoices.items.size) { onEvent(RevenueUiEvent.OnLoadMoreInvoices) }
    ) {
        sectionItems(
            key = "revenue", section = uiState.revenue,
            onRetry = { onEvent(RevenueUiEvent.OnRetryRevenue) }, onPickRange = pickRange,
            isEmpty = { false }, emptyTitle = R.string.rep_empty_revenue_title
        ) { report ->
            item(key = "rev_summary") { RevenueSummary(report) }
            if (!report.hasNoActivity()) {
                item(key = "rev_chart") {
                    RevenueChartCard(report, uiState.groupBy, onGroupBy = { onEvent(RevenueUiEvent.OnGroupBySelected(it)) })
                }
            }
        }
        item(key = "inv_title") {
            Text(
                stringResource(R.string.rep_inv_list_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.reportBlockStart()
            )
        }
        item(key = "inv_controls") {
            InvoiceSearchRow(
                query = uiState.query, onQueryChange = { onEvent(RevenueUiEvent.OnQueryChanged(it)) },
                filterActive = uiState.filterActive, onOpenFilter = { onEvent(RevenueUiEvent.OnOpenFilter) }
            )
        }
        if (uiState.filterActive) {
            item(key = "inv_pay_note") {
                Text(
                    stringResource(R.string.rep_pay_note), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("rep_pay_note")
                )
            }
        }
        invoiceItems(
            uiState.invoices,
            emptyMessage = {
                if (uiState.query.isBlank()) stringResource(R.string.rep_inv_empty_message, rangeText(uiState.period.range))
                else stringResource(R.string.rep_inv_search_empty, uiState.query.trim())
            },
            onRetry = { onEvent(RevenueUiEvent.OnRetryInvoices) }, onPickRange = pickRange, onOpen = onOpenInvoice
        )
    }
    if (uiState.showFilterSheet) {
        PaymentFilterSheet(
            selected = uiState.payment,
            onSelect = { onEvent(RevenueUiEvent.OnPaymentSelected(it)) },
            onDismiss = { onEvent(RevenueUiEvent.OnCloseFilter) }
        )
    }
}

/** Net revenue, then the three numbers it is made of: orders, invoice total and refunds (net = total − refunds). */
@Composable
private fun RevenueSummary(report: RevenueReport) {
    ReportSummaryCard(
        caption = stringResource(R.string.rep_rev_net),
        hero = money(report.totalNetRevenue),
        heroColor = amountColor(report.totalNetRevenue),
        rows = listOf(
            stringResource(R.string.rep_rev_orders) to report.totalOrders.toString(),
            stringResource(R.string.rep_rev_total) to money(report.totalRevenue),
            stringResource(R.string.rep_rev_refund) to money(-report.totalRefundAmount)
        ),
        modifier = Modifier.testTag("rep_revenue_summary")
    )
}
