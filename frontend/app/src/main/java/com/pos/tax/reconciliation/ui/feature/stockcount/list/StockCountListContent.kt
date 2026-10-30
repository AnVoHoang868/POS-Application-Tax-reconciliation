package com.pos.tax.reconciliation.ui.feature.stockcount.list

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.stockcount.list.components.StockCountListBody
import com.pos.tax.reconciliation.ui.feature.stockcount.list.components.StockCountStatusFilterRow
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState

/** Giao diện thuần của danh sách kiểm kê: không giữ trạng thái, mọi thao tác đi qua [onEvent]. */
@Composable
internal fun StockCountListContent(
    state: StockCountListUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (StockCountListUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenAdjustment: (String) -> Unit,
    onCreateAdjustment: () -> Unit
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.stockcount_list_title),
                    subtitle = stringResource(R.string.stockcount_list_subtitle),
                    onBack = onNavigateBack
                )
            }
        },
        bottomBar = {
            if (state.canCreate) {
                AppBottomActionBar {
                    AppPrimaryButton(
                        text = stringResource(R.string.stockcount_list_create),
                        onClick = onCreateAdjustment
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            StockCountStatusFilterRow(
                selected = state.status,
                onSelect = { onEvent(StockCountListUiEvent.OnStatusSelected(it)) },
                modifier = Modifier.padding(top = 10.dp)
            )
            Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
                when {
                    state.isLoading && state.items.isEmpty() -> LoadingState()
                    state.loadError != null && state.items.isEmpty() -> ErrorState(
                        message = state.loadError,
                        retryLabel = stringResource(R.string.stockcount_retry),
                        onRetry = { onEvent(StockCountListUiEvent.OnRefresh) }
                    )
                    state.items.isEmpty() -> if (state.status != null) {
                        EmptyState(Icons.Default.SearchOff, stringResource(R.string.stockcount_list_empty_filter))
                    } else {
                        EmptyState(
                            icon = Icons.Default.Inventory2,
                            title = stringResource(R.string.stockcount_list_empty),
                            message = stringResource(R.string.stockcount_list_empty_hint)
                        )
                    }
                    else -> StockCountListBody(state, onEvent, onOpenAdjustment)
                }
            }
        }
    }
}
