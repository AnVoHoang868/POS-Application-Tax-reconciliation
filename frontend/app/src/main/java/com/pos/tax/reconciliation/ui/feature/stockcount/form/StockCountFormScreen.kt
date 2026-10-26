package com.pos.tax.reconciliation.ui.feature.stockcount.form

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import kotlinx.coroutines.launch

/**
 * Lập phiếu kiểm kê mới hoặc sửa phiếu nháp (khi có đối số [com.pos.tax.reconciliation.ui.feature.stockcount.ARG_ADJUSTMENT_ID]).
 * Mã vạch quét về qua [scannedBarcode]; dùng xong gọi [onScannedConsumed] để màn gọi xóa kết quả.
 */
@Composable
fun StockCountFormScreen(
    onNavigateBack: () -> Unit,
    onSaved: (String) -> Unit,
    onScanBarcode: () -> Unit,
    scannedBarcode: String?,
    onScannedConsumed: () -> Unit,
    viewModel: StockCountFormViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isOnline by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val currentOnSaved by rememberUpdatedState(onSaved)

    LaunchedEffect(scannedBarcode) {
        scannedBarcode?.let {
            viewModel.onEvent(StockCountFormUiEvent.OnBarcodeScanned(it))
            onScannedConsumed()
        }
    }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is StockCountFormUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
                is StockCountFormUiEffect.ShowMessageRes -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(context.getString(effect.resId)) }
                }
                is StockCountFormUiEffect.Saved -> currentOnSaved(effect.adjustmentId)
            }
        }
    }

    StockCountFormContent(
        state = uiState,
        isOnline = isOnline,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onScanBarcode = onScanBarcode
    )
}
