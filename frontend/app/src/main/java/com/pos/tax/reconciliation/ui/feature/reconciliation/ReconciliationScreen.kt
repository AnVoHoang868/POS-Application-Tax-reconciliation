package com.pos.tax.reconciliation.ui.feature.reconciliation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Block
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.BankTransaction
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppStatusBanners
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.LoadMoreOnNearEnd
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.LocalContentBottomInset
import com.pos.tax.reconciliation.ui.common.SkeletonRows
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.common.rememberSnackMessage
import com.pos.tax.reconciliation.ui.feature.reconciliation.components.BankTransactionRow
import com.pos.tax.reconciliation.ui.feature.reconciliation.components.ReconHeaderRow
import com.pos.tax.reconciliation.ui.feature.reconciliation.components.ReconInlineError
import com.pos.tax.reconciliation.ui.feature.reconciliation.components.ReconListFooter
import com.pos.tax.reconciliation.ui.feature.reconciliation.components.ReconSummaryStrip
import com.pos.tax.reconciliation.ui.feature.reconciliation.components.ReconTabs
import com.pos.tax.reconciliation.ui.feature.reconciliation.components.UnverifiedPaymentRow
import com.pos.tax.reconciliation.ui.feature.reconciliation.components.UnverifiedTotalLine
import com.pos.tax.reconciliation.ui.feature.reconciliation.detail.ReconDetailSheet
import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.StatementImportDialog
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * M10 tab "Đối soát" of the Dashboard. Collects state, shows messages, and hosts the detail sheet and the import
 * screen (both open from the state, so the Dashboard needs no extra navigation).
 */
@Composable
fun ReconciliationScreen(viewModel: ReconciliationViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val showMessage = rememberSnackMessage()
    val resolvedText = stringResource(R.string.m10_rec_resolved_done)

    LaunchedEffect(online) { viewModel.onEvent(ReconciliationUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ReconciliationUiEffect.ShowMessage -> when (effect.message) {
                    ReconMessage.Resolved -> showMessage(resolvedText)
                }
            }
        }
    }

    ReconciliationContent(uiState, viewModel::onEvent)

    uiState.detailId?.let { id ->
        ReconDetailSheet(
            id = id,
            isOnline = uiState.isOnline,
            onDismiss = { viewModel.onEvent(ReconciliationUiEvent.OnCloseDetail) },
            onResolved = {
                viewModel.onEvent(ReconciliationUiEvent.OnCloseDetail)
                viewModel.onEvent(ReconciliationUiEvent.OnDataChanged)
                viewModel.showMessage(ReconMessage.Resolved)
            },
            onStale = { viewModel.onEvent(ReconciliationUiEvent.OnDataChanged) }
        )
    }
    if (uiState.showImport) {
        StatementImportDialog(
            isOnline = uiState.isOnline,
            onClose = { viewModel.onEvent(ReconciliationUiEvent.OnCloseImport) },
            onImported = { viewModel.onEvent(ReconciliationUiEvent.OnDataChanged) }
        )
    }
}

/** Stateless body of the tab. No Scaffold of its own: the Dashboard already provides it (and the snackbar host). */
@Composable
fun ReconciliationContent(uiState: ReconciliationUiState, onEvent: (ReconciliationUiEvent) -> Unit) {
    when {
        !uiState.permissionsLoaded -> LoadingState()
        uiState.noPermission -> ArtEmptyState(
            art = { EmptyArt(Icons.Default.Block, CashflowKind.Neutral, badges = false) },
            title = stringResource(R.string.m10_rec_no_permission_title),
            message = stringResource(R.string.m10_rec_no_permission_message),
            modifier = Modifier.fillMaxSize().testTag("recon_no_permission")
        )
        else -> Column(Modifier.fillMaxSize()) {
            AppStatusBanners(
                isReadOnly = uiState.isReadOnly,
                isOnline = uiState.isOnline,
                readOnlyText = stringResource(R.string.m10_rec_banner_read_only),
                offlineText = stringResource(R.string.m10_rec_banner_offline)
            )
            ReconBody(uiState, onEvent)
        }
    }
}

@Composable
private fun ReconBody(uiState: ReconciliationUiState, onEvent: (ReconciliationUiEvent) -> Unit) {
    val listState = rememberLazyListState()
    val itemCount = when (uiState.tab) {
        ReconTab.Pending -> uiState.pending.items.size
        ReconTab.Done -> uiState.done.items.size
        ReconTab.Unverified -> uiState.unverified.items.size
    }
    val hasMore = when (uiState.tab) {
        ReconTab.Pending -> uiState.pending.hasMore
        ReconTab.Done -> uiState.done.hasMore
        ReconTab.Unverified -> uiState.unverified.hasMore
    }
    LoadMoreOnNearEnd(listState, hasMore = hasMore, key = itemCount) { onEvent(ReconciliationUiEvent.OnLoadMore) }

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
        contentPadding = PaddingValues(
            start = PosSpacing.l, end = PosSpacing.l, top = PosSpacing.l, bottom = PosSpacing.l + LocalContentBottomInset.current
        ),
        modifier = Modifier.fillMaxSize().testTag("recon_list")
    ) {
        item(key = "header") {
            ReconHeaderRow(canImport = uiState.canWrite, onImport = { onEvent(ReconciliationUiEvent.OnOpenImport) }, onRefresh = { onEvent(ReconciliationUiEvent.OnRefresh) })
        }
        item(key = "summary") {
            ReconSummaryStrip(uiState.dashboard, uiState.dashboardLoading, uiState.dashboardError, onRetry = { onEvent(ReconciliationUiEvent.OnRetryDashboard) })
        }
        item(key = "tabs") { ReconTabs(uiState.tab, onSelect = { onEvent(ReconciliationUiEvent.OnTabSelected(it)) }) }
        when (uiState.tab) {
            ReconTab.Pending -> transactionItems(uiState.pending, uiState, ReconTab.Pending, onEvent)
            ReconTab.Done -> transactionItems(uiState.done, uiState, ReconTab.Done, onEvent)
            ReconTab.Unverified -> unverifiedItems(uiState, onEvent)
        }
    }
}

private fun LazyListScope.transactionItems(
    list: PagedList<BankTransaction>,
    uiState: ReconciliationUiState,
    tab: ReconTab,
    onEvent: (ReconciliationUiEvent) -> Unit
) {
    val isPending = tab == ReconTab.Pending
    when {
        list.isLoading || (!list.loaded && list.error == null) -> item(key = "loading") { ListSkeleton() }
        list.blockingError != null -> item(key = "error") {
            list.blockingError?.let { ReconInlineError(it, onRetry = { onEvent(ReconciliationUiEvent.OnRetryList) }) }
        }
        list.isEmpty -> item(key = "empty") {
            ReconEmpty(
                title = stringResource(if (isPending) R.string.m10_rec_empty_pending_title else R.string.m10_rec_empty_done_title),
                message = stringResource(if (isPending) R.string.m10_rec_empty_pending_message else R.string.m10_rec_empty_done_message),
                showImport = uiState.canWrite,
                onImport = { onEvent(ReconciliationUiEvent.OnOpenImport) }
            )
        }
        else -> {
            items(list.items, key = { it.id }) { item ->
                BankTransactionRow(item, onClick = { onEvent(ReconciliationUiEvent.OnOpenDetail(item.id)) })
            }
            item(key = "footer") {
                ReconListFooter(list.isLoadingMore, list.error != null, onRetry = { onEvent(ReconciliationUiEvent.OnLoadMore) })
            }
        }
    }
}

private fun LazyListScope.unverifiedItems(uiState: ReconciliationUiState, onEvent: (ReconciliationUiEvent) -> Unit) {
    val list = uiState.unverified
    when {
        list.isLoading || (!list.loaded && list.error == null) -> item(key = "loading") { ListSkeleton() }
        list.blockingError != null -> item(key = "error") {
            list.blockingError?.let { ReconInlineError(it, onRetry = { onEvent(ReconciliationUiEvent.OnRetryList) }) }
        }
        list.isEmpty -> item(key = "empty") {
            ReconEmpty(
                title = stringResource(R.string.m10_rec_empty_unverified_title),
                message = stringResource(R.string.m10_rec_empty_unverified_message),
                showImport = uiState.canWrite,
                onImport = { onEvent(ReconciliationUiEvent.OnOpenImport) }
            )
        }
        else -> {
            item(key = "unverified_total") { UnverifiedTotalLine(uiState.unverifiedTotal, uiState.unverifiedTotalAmount) }
            items(list.items, key = { it.paymentId }) { UnverifiedPaymentRow(it) }
            item(key = "footer") {
                ReconListFooter(list.isLoadingMore, list.error != null, onRetry = { onEvent(ReconciliationUiEvent.OnLoadMore) })
            }
        }
    }
}

@Composable
private fun ListSkeleton() {
    SkeletonRows(4, tag = "recon_list_skeleton", description = stringResource(R.string.m10_rec_list_loading))
}

/** Empty list: what it means and, when allowed, the next step (import a statement). */
@Composable
private fun ReconEmpty(title: String, message: String, showImport: Boolean, onImport: () -> Unit) {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.AccountBalance, CashflowKind.Neutral, badges = false) },
        title = title,
        message = message,
        modifier = Modifier.testTag("recon_empty"),
        primary = if (showImport) ({ AppPrimaryButton(stringResource(R.string.m10_rec_import_button), onImport) }) else null
    )
}
