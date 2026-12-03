package com.pos.tax.reconciliation.ui.feature.overview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.ui.common.AppPullRefresh
import com.pos.tax.reconciliation.ui.common.AppStatusBanners
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.LocalContentBottomInset
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.common.rememberSnackMessage
import com.pos.tax.reconciliation.ui.feature.overview.components.OverviewAttentionStrip
import com.pos.tax.reconciliation.ui.feature.overview.components.OverviewCashCard
import com.pos.tax.reconciliation.ui.feature.overview.components.OverviewDebtCard
import com.pos.tax.reconciliation.ui.feature.overview.components.OverviewInventoryCard
import com.pos.tax.reconciliation.ui.feature.overview.components.OverviewPeriodBar
import com.pos.tax.reconciliation.ui.feature.overview.components.OverviewProfitCard
import com.pos.tax.reconciliation.ui.feature.overview.components.OverviewRevenueCard
import com.pos.tax.reconciliation.ui.feature.overview.components.OverviewTopCard
import com.pos.tax.reconciliation.ui.feature.reports.ReportCard
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportRangeDialog
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Tab "Tổng quan" of the Dashboard. Collects state, maps navigation effects to the Dashboard's callbacks and tells the
 * ViewModel when the tab is shown again or the connectivity changes.
 */
@Composable
fun OverviewScreen(
    viewModel: OverviewViewModel = hiltViewModel(),
    onNavigateToReport: (ReportCard, ReportRange) -> Unit = { _, _ -> },
    onNavigateToReconciliation: () -> Unit = {},
    onNavigateToInvoices: () -> Unit = {},
    onNavigateToEinvoices: () -> Unit = {},
    onNavigateToProducts: () -> Unit = {},
    onNavigateToSupplierDebts: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val showMessage = rememberSnackMessage()
    val refreshFailedText = stringResource(R.string.ov_refresh_failed)

    // Back from another screen, and the first time the tab is composed (also on every switch back to this tab).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(OverviewUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) { viewModel.onEvent(OverviewUiEvent.OnScreenResumed) }
    LaunchedEffect(online) { viewModel.onEvent(OverviewUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                OverviewUiEffect.ShowRefreshFailed -> showMessage(refreshFailedText)
                is OverviewUiEffect.Navigate -> when (val target = effect.target) {
                    is OverviewTarget.Report -> onNavigateToReport(target.card, target.range)
                    OverviewTarget.Reconciliation -> onNavigateToReconciliation()
                    OverviewTarget.PendingInvoices -> onNavigateToInvoices()
                    OverviewTarget.FailedEinvoices -> onNavigateToEinvoices()
                    OverviewTarget.Products -> onNavigateToProducts()
                    OverviewTarget.SupplierDebts -> onNavigateToSupplierDebts()
                }
            }
        }
    }

    OverviewContent(uiState, viewModel::onEvent)
}

/** Stateless body. No Scaffold of its own: the Dashboard already provides it (and the snackbar host). */
@Composable
fun OverviewContent(uiState: OverviewUiState, onEvent: (OverviewUiEvent) -> Unit) {
    if (!uiState.access.loaded) {
        LoadingState(Modifier.fillMaxSize().testTag("ov_permission_loading"))
        return
    }
    val onOpen = { target: OverviewTarget -> onEvent(OverviewUiEvent.OnOpen(target)) }
    Column(Modifier.fillMaxSize()) {
        AppStatusBanners(isOnline = uiState.isOnline, offlineText = stringResource(R.string.ov_banner_offline))
        if (uiState.isReloading) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("ov_reloading"))
        AppPullRefresh(isLoading = uiState.isReloading, onRefresh = { onEvent(OverviewUiEvent.OnRefresh) }) {
            // No side padding here: the "needs attention" strip scrolls edge to edge, every other block pads itself.
            Column(
                verticalArrangement = Arrangement.spacedBy(PosSpacing.l),
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = PosSpacing.l, bottom = PosSpacing.l + LocalContentBottomInset.current)
                    .testTag("ov_list")
            ) {
                if (uiState.access.canViewReport) ReportBlocks(uiState, onEvent, onOpen)
                if (uiState.showDebtCard) {
                    OverviewDebtCard(uiState.debtTotal, onClick = { onOpen(OverviewTarget.SupplierDebts) }, modifier = Modifier.padding(horizontal = PosSpacing.l))
                }
                if (!uiState.access.canViewReport && !uiState.showDebtCard) NoActionsState()
            }
        }
    }
    if (uiState.showRangePicker) {
        ReportRangeDialog(
            initial = uiState.range, today = uiState.today,
            onApply = { from, to -> onEvent(OverviewUiEvent.OnCustomRange(from, to)) },
            onDismiss = { onEvent(OverviewUiEvent.OnCloseRangePicker) }
        )
    }
}

/**
 * Period chips, the "needs attention" strip, then one card per topic. Every card has its own skeleton, error with retry
 * and empty state, so one slow or failing request never blanks the rest of the screen.
 */
@Composable
private fun ReportBlocks(uiState: OverviewUiState, onEvent: (OverviewUiEvent) -> Unit, onOpen: (OverviewTarget) -> Unit) {
    val side = Modifier.padding(horizontal = PosSpacing.l)
    val openReport = { card: ReportCard -> onOpen(OverviewTarget.Report(card, uiState.range)) }
    val retry = { block: OverviewBlock -> onEvent(OverviewUiEvent.OnRetryBlock(block)) }
    OverviewPeriodBar(
        uiState.quick, uiState.range, onSelect = { onEvent(OverviewUiEvent.OnPeriodSelected(it)) },
        onPickCustom = { onEvent(OverviewUiEvent.OnOpenRangePicker) }, modifier = side
    )
    // While the counters load or failed the strip stays out (the cards below show the failure with a retry).
    uiState.overview.data?.let { OverviewAttentionStrip(it.attentionItems(uiState.access), onOpen) }
    OverviewRevenueCard(
        uiState.quick, uiState.range, uiState.trend, uiState.prevTrend,
        onRetry = { retry(OverviewBlock.Revenue) }, onDetail = { openReport(ReportCard.Revenue) }, modifier = side
    )
    OverviewProfitCard(uiState.profit, onRetry = { retry(OverviewBlock.Profit) }, onDetail = { openReport(ReportCard.ProfitLoss) }, modifier = side)
    OverviewCashCard(uiState.overview, onRetry = { retry(OverviewBlock.Overview) }, onDetail = { openReport(ReportCard.Cashflow) }, modifier = side)
    OverviewTopCard(uiState.top, onRetry = { retry(OverviewBlock.Top) }, onDetail = { openReport(ReportCard.Products) }, modifier = side)
    OverviewInventoryCard(
        uiState.overview, onRetry = { retry(OverviewBlock.Overview) },
        onOpenValue = { openReport(ReportCard.Inventory) }, onOpenProducts = { onOpen(OverviewTarget.Products) }, modifier = side
    )
}

@Composable
private fun NoActionsState() {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.Block, CashflowKind.Neutral, badges = false) },
        title = stringResource(R.string.ov_no_actions_title),
        message = stringResource(R.string.ov_no_actions_message),
        modifier = Modifier.padding(horizontal = PosSpacing.l).testTag("ov_no_actions")
    )
}
