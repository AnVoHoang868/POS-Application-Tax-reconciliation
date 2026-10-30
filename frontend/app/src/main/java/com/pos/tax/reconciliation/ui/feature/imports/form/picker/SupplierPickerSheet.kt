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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocalShipping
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
import com.pos.tax.reconciliation.domain.model.supplier.Supplier
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppSearchField
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState

private const val LOAD_MORE_THRESHOLD = 4

/** Bảng chọn nhà cung cấp khi lập phiếu nhập; có lối thêm nhà cung cấp mới nếu chưa có. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierPickerSheet(
    onDismiss: () -> Unit,
    onPick: (Supplier) -> Unit,
    onAddSupplier: (() -> Unit)?,
    selectedId: String? = null,
    viewModel: SupplierPickerViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onEvent(SupplierPickerUiEvent.OnShown) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.clearFocusOnTapOutside().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.m3i_pick_supplier_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            AppSearchField(
                query = uiState.query,
                onQueryChange = { viewModel.onEvent(SupplierPickerUiEvent.OnQueryChanged(it)) },
                placeholder = stringResource(R.string.m3_suppliers_search_hint),
                clearDescription = stringResource(R.string.m3_suppliers_search_clear),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                stringResource(R.string.m3i_pick_supplier_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 440.dp)) {
                when {
                    uiState.isLoading && uiState.suppliers.isEmpty() -> LoadingState()
                    uiState.loadError != null && uiState.suppliers.isEmpty() -> ErrorState(
                        message = uiState.loadError!!,
                        retryLabel = stringResource(R.string.m1_retry),
                        onRetry = { viewModel.onEvent(SupplierPickerUiEvent.OnShown) }
                    )
                    uiState.suppliers.isEmpty() -> EmptyState(
                        if (uiState.query.isBlank()) Icons.Default.LocalShipping else Icons.Default.SearchOff,
                        stringResource(R.string.m3_suppliers_empty_search)
                    )
                    else -> SupplierPickList(uiState, selectedId, viewModel::onEvent, onPick)
                }
            }
            if (onAddSupplier != null) {
                AppOutlinedButton(
                    text = stringResource(R.string.m3i_pick_supplier_add),
                    onClick = onAddSupplier,
                    leadingIcon = Icons.Default.Add,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun SupplierPickList(
    uiState: SupplierPickerUiState,
    selectedId: String?,
    onEvent: (SupplierPickerUiEvent) -> Unit,
    onPick: (Supplier) -> Unit
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= listState.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(nearEnd, uiState.nextCursor) {
        if (nearEnd && uiState.nextCursor != null) onEvent(SupplierPickerUiEvent.OnLoadMore)
    }
    LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        items(uiState.suppliers, key = { it.id }) { supplier -> SupplierPickRow(supplier, selected = supplier.id == selectedId) { onPick(supplier) } }
        if (uiState.isLoadingMore) {
            item(key = "loading_more") {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}
