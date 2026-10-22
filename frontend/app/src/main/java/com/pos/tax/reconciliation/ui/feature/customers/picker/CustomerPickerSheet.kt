package com.pos.tax.reconciliation.ui.feature.customers.picker

import com.pos.tax.reconciliation.ui.common.clearFocusOnTapOutside
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.customer.Customer
import com.pos.tax.reconciliation.ui.common.AppSearchField
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.feature.customers.CustomerCard

private const val LOAD_MORE_THRESHOLD = 4

/**
 * Bảng chọn khách hàng cho màn bán hàng. [onPick] nhận khách được chọn, hoặc null khi chọn "Khách lẻ".
 * Chưa gắn vào màn POS (M5 dựng lại màn đó).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerPickerSheet(
    onDismiss: () -> Unit,
    onPick: (Customer?) -> Unit,
    viewModel: CustomerPickerViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onEvent(CustomerPickerUiEvent.OnShown) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.clearFocusOnTapOutside().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.m4_picker_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            AppSearchField(
                query = uiState.query,
                onQueryChange = { viewModel.onEvent(CustomerPickerUiEvent.OnQueryChanged(it)) },
                placeholder = stringResource(R.string.m4_picker_search_hint),
                clearDescription = stringResource(R.string.m4_customers_search_clear),
                modifier = Modifier.fillMaxWidth()
            )
            // Khách lẻ: bán không gắn khách hàng.
            WalkInRow(onClick = { onPick(null) })
            Box(Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 480.dp)) {
                when {
                    uiState.isLoading && uiState.customers.isEmpty() -> LoadingState()
                    uiState.loadError != null && uiState.customers.isEmpty() -> ErrorState(
                        message = uiState.loadError!!,
                        retryLabel = stringResource(R.string.m1_retry),
                        onRetry = { viewModel.onEvent(CustomerPickerUiEvent.OnShown) }
                    )
                    uiState.customers.isEmpty() -> EmptyState(
                        Icons.Default.SearchOff,
                        stringResource(R.string.m4_picker_empty)
                    )
                    else -> PickerList(uiState, viewModel::onEvent, onPick)
                }
            }
        }
    }
}

@Composable
private fun WalkInRow(onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp)
    ) {
        Icon(Icons.Default.PersonOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.m4_picker_none), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun PickerList(
    uiState: CustomerPickerUiState,
    onEvent: (CustomerPickerUiEvent) -> Unit,
    onPick: (Customer?) -> Unit
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= listState.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(nearEnd, uiState.nextCursor) {
        if (nearEnd && uiState.nextCursor != null) onEvent(CustomerPickerUiEvent.OnLoadMore)
    }
    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(uiState.customers, key = { it.id }) { customer ->
            CustomerCard(customer, showPoints = false) { onPick(customer) }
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
