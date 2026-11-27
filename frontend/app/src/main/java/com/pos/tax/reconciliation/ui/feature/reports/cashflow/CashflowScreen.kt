package com.pos.tax.reconciliation.ui.feature.reports.cashflow

import androidx.compose.foundation.lazy.items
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
import com.pos.tax.reconciliation.domain.model.reports.CashflowDay
import com.pos.tax.reconciliation.domain.model.reports.CashflowReport
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportDetailScaffold
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportScreenEffects
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportSummaryCard
import com.pos.tax.reconciliation.ui.feature.reports.components.amountColor
import com.pos.tax.reconciliation.ui.feature.reports.components.cashflow.CashflowChartCard
import com.pos.tax.reconciliation.ui.feature.reports.components.cashflow.CashflowDayRow
import com.pos.tax.reconciliation.ui.feature.reports.components.cashflow.CashflowSplitCard
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.feature.reports.components.rangeText
import com.pos.tax.reconciliation.ui.feature.reports.components.reportBlockStart
import com.pos.tax.reconciliation.ui.feature.reports.components.sectionItems
import com.pos.tax.reconciliation.ui.feature.reports.hasNoActivity
import com.pos.tax.reconciliation.ui.feature.reports.valueShare

/** Cash flow sub screen (route `report_cashflow`). */
@Composable
fun CashflowScreen(onNavigateBack: () -> Unit, viewModel: CashflowViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    ReportScreenEffects(viewModel.uiEffect, snackbarHostState) { viewModel.onEvent(CashflowUiEvent.OnConnectivityChanged(it)) }
    CashflowContent(uiState, viewModel::onEvent, onNavigateBack, snackbarHostState)
}

/** Received, fees, refunds and net; the cash/transfer split; stacked chart per day; list of active days. */
@Composable
fun CashflowContent(
    uiState: CashflowUiState,
    onEvent: (CashflowUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    ReportDetailScaffold(
        title = stringResource(R.string.rep_card_cashflow),
        access = uiState.access, isOnline = uiState.isOnline, isReloading = uiState.cashflow.isReloading,
        onBack = onNavigateBack, snackbarHostState = snackbarHostState,
        period = uiState.period, onPeriod = { onEvent(CashflowUiEvent.OnPeriod(it)) }
    ) {
        sectionItems(
            key = "cashflow", section = uiState.cashflow,
            onRetry = { onEvent(CashflowUiEvent.OnRetry) }, onPickRange = { onEvent(CashflowUiEvent.OnPeriod(PeriodEvent.OnOpenPicker)) },
            isEmpty = { it.hasNoActivity() },
            emptyTitle = R.string.rep_empty_cashflow_title,
            emptyMessage = { stringResource(R.string.rep_empty_cashflow_message, rangeText(uiState.period.range)) }
        ) { report ->
            item(key = "cf_summary") { CashflowSummary(report) }
            item(key = "cf_split") { CashflowSplitCard(report) }
            item(key = "cf_chart") { CashflowChartCard(report.byDay) }
            item(key = "cf_list_title") {
                Text(
                    stringResource(R.string.rep_cf_list_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.reportBlockStart()
                )
            }
            val activeDays = report.byDay.filter { it.hasActivity() }
            val busiest = activeDays.maxOfOrNull { it.cash + it.transfer } ?: 0L
            items(activeDays.asReversed(), key = { "cf_${it.date}" }) { day ->
                CashflowDayRow(day, share = valueShare(day.cash + day.transfer, busiest))
            }
        }
    }
}

private fun CashflowDay.hasActivity(): Boolean = cash != 0L || transfer != 0L || fees != 0L || refunded != 0L

@Composable
private fun CashflowSummary(report: CashflowReport) {
    ReportSummaryCard(
        caption = stringResource(R.string.rep_cf_received),
        hero = money(report.totalReceived),
        heroColor = amountColor(report.totalReceived),
        rows = listOf(
            stringResource(R.string.rep_cf_fees) to money(report.totalFees),
            stringResource(R.string.rep_cf_refunded) to money(report.totalRefunded),
            stringResource(R.string.rep_cf_net) to money(report.net)
        ),
        modifier = Modifier.testTag("rep_cashflow_summary")
    )
}
