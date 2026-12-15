package com.pos.tax.reconciliation.ui.feature.pos.picker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.pos.StockLevel
import com.pos.tax.reconciliation.domain.model.product.CatalogProduct
import com.pos.tax.reconciliation.ui.common.AppSearchField
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.clearFocusOnTapOutside

/** Bảng chọn sản phẩm bán hàng. [onScan] mở camera quét mã vạch. [onPick] nhận kèm tồn bán được nếu đã biết. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosProductPickerSheet(
    onDismiss: () -> Unit,
    onPick: (CatalogProduct, StockLevel?) -> Unit,
    onScan: () -> Unit,
    viewModel: PosProductPickerViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onEvent(PosProductPickerUiEvent.OnShown) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier.clearFocusOnTapOutside().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.pos_picker_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { viewModel.onEvent(PosProductPickerUiEvent.OnRefresh) }, enabled = !uiState.isRefreshing) {
                    Icon(Icons.Default.Refresh, stringResource(R.string.pos_picker_refresh))
                }
            }
            if (uiState.isRefreshing || uiState.isSearchingRemote) LinearProgressIndicator(Modifier.fillMaxWidth())
            AppSearchField(
                query = uiState.query,
                onQueryChange = { viewModel.onEvent(PosProductPickerUiEvent.OnQueryChanged(it)) },
                placeholder = stringResource(R.string.pos_picker_search),
                clearDescription = stringResource(R.string.pos_picker_clear),
                onScan = onScan,
                scanDescription = stringResource(R.string.pos_picker_scan),
                modifier = Modifier.fillMaxWidth()
            )
            Box(Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 460.dp)) {
                if (uiState.products.isEmpty()) {
                    EmptyState(
                        icon = Icons.Default.SearchOff,
                        title = stringResource(R.string.pos_picker_empty),
                        message = uiState.syncError ?: stringResource(R.string.pos_picker_empty_hint)
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        items(uiState.products, key = { it.id }) { product ->
                            val stock = uiState.stock[product.id]
                            PosProductRow(product, stock, onClick = { onPick(product, stock) })
                        }
                    }
                }
            }
        }
    }
}
