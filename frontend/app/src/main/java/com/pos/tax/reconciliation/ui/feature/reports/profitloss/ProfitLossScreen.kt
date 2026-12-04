package com.pos.tax.reconciliation.ui.feature.reports.profitloss

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportDetailScaffold
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportScreenEffects
import com.pos.tax.reconciliation.ui.feature.reports.components.profit.ProfitLossHero
import com.pos.tax.reconciliation.ui.feature.reports.components.profit.ProfitLossTable
import com.pos.tax.reconciliation.ui.feature.reports.components.sectionItems

/** Profit and loss sub screen (route `report_profit_loss`). */
@Composable
fun ProfitLossScreen(onNavigateBack: () -> Unit, viewModel: ProfitLossViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    ReportScreenEffects(viewModel.uiEffect, snackbarHostState) { viewModel.onEvent(ProfitLossUiEvent.OnConnectivityChanged(it)) }
    ProfitLossContent(uiState, viewModel::onEvent, onNavigateBack, snackbarHostState)
}

@Composable
fun ProfitLossContent(
    uiState: ProfitLossUiState,
    onEvent: (ProfitLossUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    ReportDetailScaffold(
        title = stringResource(R.string.rep_card_profit_loss),
        access = uiState.access, isOnline = uiState.isOnline, isReloading = uiState.profitLoss.isReloading,
        onBack = onNavigateBack, snackbarHostState = snackbarHostState,
        period = uiState.period, onPeriod = { onEvent(ProfitLossUiEvent.OnPeriod(it)) }
    ) {
        sectionItems(
            key = "profit_loss", section = uiState.profitLoss,
            onRetry = { onEvent(ProfitLossUiEvent.OnRetry) }, onPickRange = { onEvent(ProfitLossUiEvent.OnPeriod(PeriodEvent.OnOpenPicker)) },
            isEmpty = { false }, emptyTitle = R.string.rep_empty_revenue_title
        ) { pl ->
            item(key = "pl_hero") { ProfitLossHero(pl, uiState.previous) }
            item(key = "pl_table") { ProfitLossTable(pl) }
        }
    }
}
