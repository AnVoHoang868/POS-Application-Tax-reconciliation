package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import com.pos.tax.reconciliation.ui.common.clearFocusOnTapOutside
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextAlign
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
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.ui.common.AppSearchField
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState

private const val LOAD_MORE_THRESHOLD = 4

/**
 * Bảng chọn hàng nhập. [onQuickAdd] khác null khi người dùng có quyền tạo sản phẩm: hiện nút
 * "Thêm sản phẩm mới" để tạo nhanh ngay trong phiếu mà không phải rời màn hình.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductPickerSheet(
    onDismiss: () -> Unit,
    onPick: (Product) -> Unit,
    onQuickAdd: (() -> Unit)?,
    onScan: (() -> Unit)? = null,
    viewModel: ProductPickerViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onEvent(ProductPickerUiEvent.OnShown) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.clearFocusOnTapOutside().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.m3i_pick_product_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            AppSearchField(
                query = uiState.query,
                onQueryChange = { viewModel.onEvent(ProductPickerUiEvent.OnQueryChanged(it)) },
                placeholder = stringResource(R.string.m3i_pick_product_search),
                clearDescription = stringResource(R.string.m3i_search_clear),
                onScan = onScan,
                scanDescription = stringResource(R.string.m3i_pick_scan),
                modifier = Modifier.fillMaxWidth()
            )
            if (onQuickAdd != null) {
                ImportQuickAddBanner(stringResource(R.string.m3i_quick_add_btn), onClick = onQuickAdd)
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 460.dp)) {
                when {
                    uiState.isLoading && uiState.products.isEmpty() -> LoadingState()
                    uiState.loadError != null && uiState.products.isEmpty() -> ErrorState(
                        message = uiState.loadError!!,
                        retryLabel = stringResource(R.string.m1_retry),
                        onRetry = { viewModel.onEvent(ProductPickerUiEvent.OnShown) }
                    )
                    uiState.products.isEmpty() -> EmptyState(
                        icon = Icons.Default.SearchOff,
                        title = stringResource(R.string.m3i_pick_product_empty),
                        message = if (onQuickAdd != null) stringResource(R.string.m3i_pick_product_empty_hint) else null
                    )
                    else -> ProductPickList(uiState, viewModel::onEvent, onPick)
                }
            }
        }
    }
}

@Composable
private fun ProductPickList(
    uiState: ProductPickerUiState,
    onEvent: (ProductPickerUiEvent) -> Unit,
    onPick: (Product) -> Unit
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= listState.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(nearEnd, uiState.nextCursor) {
        if (nearEnd && uiState.nextCursor != null) onEvent(ProductPickerUiEvent.OnLoadMore)
    }
    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(uiState.products, key = { it.id }) { product -> ImportProductRow(product) { onPick(product) } }
        if (uiState.isLoadingMore) {
            item(key = "loading_more") {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}
