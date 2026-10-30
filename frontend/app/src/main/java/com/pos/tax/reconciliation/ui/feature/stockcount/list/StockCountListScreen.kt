package com.pos.tax.reconciliation.ui.feature.stockcount.list

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Danh sách phiếu kiểm kê: lọc theo trạng thái, mở chi tiết, lập phiếu mới. */
@Composable
fun StockCountListScreen(
    onNavigateBack: () -> Unit,
    onOpenAdjustment: (String) -> Unit,
    onCreateAdjustment: () -> Unit,
    viewModel: StockCountListViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(StockCountListUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is StockCountListUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(effect.message)
                }
            }
        }
    }

    StockCountListContent(
        state = uiState,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onOpenAdjustment = onOpenAdjustment,
        onCreateAdjustment = onCreateAdjustment
    )
}
