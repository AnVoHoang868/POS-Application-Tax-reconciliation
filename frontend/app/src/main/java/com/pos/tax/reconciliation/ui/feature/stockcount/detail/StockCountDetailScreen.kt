package com.pos.tax.reconciliation.ui.feature.stockcount.detail

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.ui.common.rememberIsOnline

/** Chi tiết phiếu kiểm kê; mở form sửa qua [onEdit] (phiếu nháp). */
@Composable
fun StockCountDetailScreen(
    onNavigateBack: () -> Unit,
    onEdit: (String) -> Unit,
    viewModel: StockCountDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isOnline by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(StockCountDetailUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            val message = when (effect) {
                is StockCountDetailUiEffect.ShowMessage -> effect.message
                is StockCountDetailUiEffect.ShowMessageRes -> context.getString(effect.resId)
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    StockCountDetailContent(
        state = uiState,
        isOnline = isOnline,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onEdit = onEdit
    )
}
