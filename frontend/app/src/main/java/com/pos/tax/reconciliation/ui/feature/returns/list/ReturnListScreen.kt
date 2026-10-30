package com.pos.tax.reconciliation.ui.feature.returns.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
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
import com.pos.tax.reconciliation.ui.feature.returns.list.components.ReturnCard
import com.pos.tax.reconciliation.ui.feature.returns.list.components.ReturnStatusFilterRow

private const val LOAD_MORE_THRESHOLD = 4
private const val ENTRANCE_ITEMS = 8

/** Danh sách phiếu trả hàng: lọc theo trạng thái, mở chi tiết, lập phiếu mới. */
@Composable
fun ReturnListScreen(
    onNavigateBack: () -> Unit,
    onOpenReturn: (String) -> Unit,
    onCreateReturn: () -> Unit,
    viewModel: ReturnListViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(ReturnListUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ReturnListUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(effect.message)
                }
            }
        }
    }

    ReturnListContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onOpenReturn = onOpenReturn,
        onCreateReturn = onCreateReturn
    )
}

@Composable
private fun ReturnListContent(
    uiState: ReturnListUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (ReturnListUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenReturn: (String) -> Unit,
    onCreateReturn: () -> Unit
) {
    val listState = rememberLazyListState()
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.returns_list_title),
                    subtitle = stringResource(R.string.returns_list_subtitle),
                    onBack = onNavigateBack
                )
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onCreateReturn,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.returns_list_create)) }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            ReturnStatusFilterRow(
                selected = uiState.status,
                canApprove = uiState.canApprove,
                onSelect = { onEvent(ReturnListUiEvent.OnStatusSelected(it)) },
                modifier = Modifier.padding(top = 12.dp)
            )
            Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
                when {
                    uiState.isLoading && uiState.returns.isEmpty() -> LoadingState()
                    uiState.loadError != null && uiState.returns.isEmpty() -> ErrorState(
                        message = uiState.loadError.orEmpty(),
                        retryLabel = stringResource(R.string.returns_retry),
                        onRetry = { onEvent(ReturnListUiEvent.OnRefresh) }
                    )
                    uiState.returns.isEmpty() -> if (uiState.status != null) {
                        EmptyState(Icons.Default.Receipt, stringResource(R.string.returns_list_empty_filter))
                    } else {
                        EmptyState(
                            Icons.Default.Receipt,
                            stringResource(R.string.returns_list_empty),
                            message = stringResource(R.string.returns_list_empty_hint)
                        )
                    }
                    else -> ReturnList(uiState, listState, onEvent, onOpenReturn)
                }
            }
        }
    }
}

@Composable
private fun ReturnList(
    state: ReturnListUiState,
    listState: LazyListState,
    onEvent: (ReturnListUiEvent) -> Unit,
    onOpenReturn: (String) -> Unit
) {
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= listState.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(nearEnd, state.nextCursor) {
        if (nearEnd && state.nextCursor != null) onEvent(ReturnListUiEvent.OnLoadMore)
    }
    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        // chừa chỗ cho nút nổi để không che thẻ cuối
        contentPadding = PaddingValues(top = 2.dp, bottom = 96.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(state.returns, key = { _, r -> r.id }) { index, item ->
            val entrance = if (index < ENTRANCE_ITEMS) Modifier.entrance(delayMillis = index * 40) else Modifier
            ReturnCard(item, entrance) { onOpenReturn(item.id) }
        }
        if (state.isLoadingMore) {
            item(key = "loading_more") {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}
