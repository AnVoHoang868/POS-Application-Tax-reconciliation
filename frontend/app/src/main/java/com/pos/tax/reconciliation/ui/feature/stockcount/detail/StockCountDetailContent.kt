package com.pos.tax.reconciliation.ui.feature.stockcount.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.stockcount.detail.components.ApproveStockCountDialog
import com.pos.tax.reconciliation.ui.feature.stockcount.detail.components.CancelStockCountDialog
import com.pos.tax.reconciliation.ui.feature.stockcount.detail.components.StockCountDetailActionBar
import com.pos.tax.reconciliation.ui.feature.stockcount.detail.components.StockCountDetailBody
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.OfflineBanner

/** Giao diện thuần của chi tiết phiếu kiểm kê: mọi thao tác đi qua [onEvent], chuyển màn qua [onEdit]. */
@Composable
internal fun StockCountDetailContent(
    state: StockCountDetailUiState,
    isOnline: Boolean,
    snackbarHostState: SnackbarHostState,
    onEvent: (StockCountDetailUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onEdit: (String) -> Unit
) {
    val adjustment = state.adjustment
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            Column {
                AppHero {
                    AppHeroTopBar(title = stringResource(R.string.stockcount_detail_title), onBack = onNavigateBack)
                }
                if (!isOnline) OfflineBanner(stringResource(R.string.stockcount_offline_banner))
            }
        },
        bottomBar = {
            if (adjustment != null) {
                StockCountDetailActionBar(
                    state = state,
                    isOnline = isOnline,
                    onApprove = { onEvent(StockCountDetailUiEvent.OnApproveClick) },
                    onCancel = { onEvent(StockCountDetailUiEvent.OnCancelClick) },
                    onEdit = { onEdit(adjustment.id) }
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                adjustment == null && state.isLoading -> LoadingState()
                adjustment == null -> ErrorState(
                    message = state.loadError.orEmpty(),
                    retryLabel = stringResource(R.string.stockcount_retry),
                    onRetry = { onEvent(StockCountDetailUiEvent.OnRefresh) }
                )
                else -> StockCountDetailBody(
                    adjustment = adjustment,
                    showDiff = state.showDiff,
                    hasDiffData = state.hasDiffData,
                    totalSurplus = state.totalSurplus,
                    totalDeficit = state.totalDeficit
                )
            }
        }
    }

    when (state.dialog) {
        StockCountDetailDialog.None -> Unit
        StockCountDetailDialog.Approve -> ApproveStockCountDialog(
            isActing = state.isActing,
            onConfirm = { onEvent(StockCountDetailUiEvent.OnConfirmApprove) },
            onDismiss = { onEvent(StockCountDetailUiEvent.OnDialogDismiss) }
        )
        StockCountDetailDialog.Cancel -> CancelStockCountDialog(
            isActing = state.isActing,
            onConfirm = { onEvent(StockCountDetailUiEvent.OnConfirmCancel(it)) },
            onDismiss = { onEvent(StockCountDetailUiEvent.OnDialogDismiss) }
        )
    }
}
