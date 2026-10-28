package com.pos.tax.reconciliation.ui.feature.supplier_debts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.supplier_debts.components.DebtFilterRow
import com.pos.tax.reconciliation.ui.feature.supplier_debts.components.DebtHeroSummary
import com.pos.tax.reconciliation.ui.feature.supplier_debts.components.DebtListCard
import com.pos.tax.reconciliation.ui.feature.supplier_debts.components.DebtSupplierFilterRow
import kotlinx.coroutines.launch

private const val LOAD_MORE_THRESHOLD = 4
private const val ENTRANCE_ITEMS = 6
private const val EMPTY_STATE_HEIGHT_FRACTION = 0.5f

/** Sổ nợ nhà cung cấp: route riêng, mở từ menu Thêm. Chạm một khoản nợ để xem chi tiết và trả nợ. */
@Composable
fun SupplierDebtsScreen(
    viewModel: SupplierDebtsViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onOpenDebt: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(SupplierDebtsUiEvent.OnScreenResumed) }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is SupplierDebtsUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
            }
        }
    }

    SupplierDebtsContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onOpenDebt = onOpenDebt,
        snackbarHostState = snackbarHostState
    )
}

@Composable
private fun SupplierDebtsContent(
    uiState: SupplierDebtsUiState,
    onEvent: (SupplierDebtsUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenDebt: (String) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.m7_title),
                    onBack = onNavigateBack,
                    bottomPadding = if (uiState.summary != null) 12.dp else 20.dp
                )
                uiState.summary?.let { DebtHeroSummary(it) }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                uiState.isLoading && uiState.debts.isEmpty() && uiState.summary == null -> LoadingState()
                uiState.loadError != null && uiState.debts.isEmpty() -> ErrorState(
                    message = uiState.loadError,
                    retryLabel = stringResource(R.string.m1_retry),
                    onRetry = { onEvent(SupplierDebtsUiEvent.OnRefresh) }
                )
                else -> DebtList(uiState, rememberLazyListState(), onEvent, onOpenDebt)
            }
        }
    }
}

@Composable
private fun DebtList(
    uiState: SupplierDebtsUiState,
    listState: LazyListState,
    onEvent: (SupplierDebtsUiEvent) -> Unit,
    onOpenDebt: (String) -> Unit
) {
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= listState.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(nearEnd, uiState.nextCursor) {
        if (nearEnd && uiState.nextCursor != null) onEvent(SupplierDebtsUiEvent.OnLoadMore)
    }

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "filters") {
            DebtFilterRow(uiState.quickFilter) { onEvent(SupplierDebtsUiEvent.OnFilterSelected(it)) }
        }
        item(key = "supplier_filters") {
            DebtSupplierFilterRow(
                suppliers = uiState.summary?.topSuppliers.orEmpty(),
                selected = uiState.supplierFilter,
                onSelect = { onEvent(SupplierDebtsUiEvent.OnSupplierSelected(it)) },
                onClear = { onEvent(SupplierDebtsUiEvent.OnClearSupplier) }
            )
        }
        if (uiState.isLoading) {
            item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                }
            }
        } else if (uiState.debts.isEmpty()) {
            item(key = "empty") {
                if (uiState.hasActiveFilter) {
                    EmptyState(
                        Icons.Default.SearchOff,
                        stringResource(R.string.m7_empty_filter),
                        modifier = Modifier.fillParentMaxHeight(EMPTY_STATE_HEIGHT_FRACTION)
                    )
                } else {
                    EmptyState(
                        icon = Icons.Default.AccountBalanceWallet,
                        title = stringResource(R.string.m7_empty_title),
                        message = stringResource(R.string.m7_empty_message),
                        modifier = Modifier.fillParentMaxHeight(EMPTY_STATE_HEIGHT_FRACTION)
                    )
                }
            }
        } else {
            itemsIndexed(uiState.debts, key = { _, d -> d.id }) { index, debt ->
                // Chỉ các thẻ đầu tiên có hiệu ứng xuất hiện, tránh nhấp nháy khi cuộn.
                val entrance = if (index < ENTRANCE_ITEMS) Modifier.entrance(delayMillis = index * 40) else Modifier
                DebtListCard(debt, entrance) { onOpenDebt(debt.id) }
            }
        }
        if (uiState.isLoadingMore) {
            item(key = "loading_more") {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}
