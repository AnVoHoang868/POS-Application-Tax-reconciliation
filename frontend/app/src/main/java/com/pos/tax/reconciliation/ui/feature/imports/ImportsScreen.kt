package com.pos.tax.reconciliation.ui.feature.imports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppHeroSearchHeader
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.imports.components.ImportReceiptCard
import com.pos.tax.reconciliation.ui.feature.imports.list.ImportFilterRow
import com.pos.tax.reconciliation.ui.feature.imports.list.ImportListUiEffect
import com.pos.tax.reconciliation.ui.feature.imports.list.ImportListUiEvent
import com.pos.tax.reconciliation.ui.feature.imports.list.ImportListUiState
import com.pos.tax.reconciliation.ui.feature.imports.list.ImportListViewModel
import kotlinx.coroutines.launch

private const val LOAD_MORE_THRESHOLD = 4
private const val ENTRANCE_ITEMS = 8

/** Danh sách phiếu nhập: route riêng, mở từ menu Thêm; mở chi tiết hoặc lập phiếu mới. */
@Composable
fun ImportsScreen(
    viewModel: ImportListViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit = {},
    onOpenReceipt: (String) -> Unit = {},
    onCreateReceipt: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(ImportListUiEvent.OnScreenResumed) }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ImportListUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
            }
        }
    }

    ImportsContent(uiState, viewModel::onEvent, onNavigateBack, onOpenReceipt, onCreateReceipt, snackbarHostState)
}

@Composable
private fun ImportsContent(
    uiState: ImportListUiState,
    onEvent: (ImportListUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenReceipt: (String) -> Unit,
    onCreateReceipt: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val listState = rememberLazyListState()

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHeroSearchHeader(
                title = stringResource(R.string.m3i_list_title),
                subtitle = stringResource(R.string.m3i_list_subtitle),
                onBack = onNavigateBack,
                query = uiState.query,
                onQueryChange = { onEvent(ImportListUiEvent.OnQueryChanged(it)) },
                placeholder = stringResource(R.string.m3i_search_hint),
                clearDescription = stringResource(R.string.m3i_search_clear)
            )
        },
        floatingActionButton = {
            if (uiState.canCreate && uiState.receipts.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onCreateReceipt,
                    shape = RoundedCornerShape(20.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.m3i_btn_create)) }
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            ImportFilterRow(uiState.quickFilter) { onEvent(ImportListUiEvent.OnFilterSelected(it)) }
            uiState.total?.let {
                Text(
                    text = stringResource(R.string.m3i_total_count, it.toInt()),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                )
            } ?: Spacer(Modifier.height(8.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    uiState.isLoading && uiState.receipts.isEmpty() -> LoadingState()
                    uiState.loadError != null && uiState.receipts.isEmpty() -> ErrorState(
                        message = uiState.loadError,
                        retryLabel = stringResource(R.string.m1_retry),
                        onRetry = { onEvent(ImportListUiEvent.OnRefresh) }
                    )
                    uiState.receipts.isEmpty() -> if (uiState.hasActiveFilter) {
                        EmptyState(Icons.Default.SearchOff, stringResource(R.string.m3i_empty_search))
                    } else {
                        EmptyState(
                            icon = Icons.Default.LocalShipping,
                            title = stringResource(R.string.m3i_empty_title),
                            message = stringResource(R.string.m3i_empty_message),
                            actionLabel = if (uiState.canCreate) stringResource(R.string.m3i_btn_create) else null,
                            onAction = if (uiState.canCreate) onCreateReceipt else null
                        )
                    }
                    else -> ReceiptList(uiState, listState, onEvent, onOpenReceipt)
                }
            }
        }
    }
}

@Composable
private fun ReceiptList(
    uiState: ImportListUiState,
    listState: LazyListState,
    onEvent: (ImportListUiEvent) -> Unit,
    onOpenReceipt: (String) -> Unit
) {
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= listState.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(nearEnd, uiState.nextCursor) {
        if (nearEnd && uiState.nextCursor != null) onEvent(ImportListUiEvent.OnLoadMore)
    }

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = 2.dp, bottom = 88.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(uiState.receipts, key = { _, r -> r.id }) { index, receipt ->
            val entrance = if (index < ENTRANCE_ITEMS) Modifier.entrance(delayMillis = index * 40) else Modifier
            ImportReceiptCard(receipt, entrance) { onOpenReceipt(receipt.id) }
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
