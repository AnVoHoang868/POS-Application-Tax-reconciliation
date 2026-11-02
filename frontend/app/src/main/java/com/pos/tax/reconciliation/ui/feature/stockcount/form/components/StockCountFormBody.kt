package com.pos.tax.reconciliation.ui.feature.stockcount.form.components

import com.pos.tax.reconciliation.ui.common.entrance
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.feature.stockcount.form.StockCountFormUiEvent
import com.pos.tax.reconciliation.ui.feature.stockcount.form.StockCountFormUiState

/** Thân form lập phiếu: loại phiếu, lý do, rồi danh sách dòng đếm (LazyColumn có key theo sản phẩm + lô). */
@Composable
internal fun StockCountFormBody(
    state: StockCountFormUiState,
    onEvent: (StockCountFormUiEvent) -> Unit,
    onScanBarcode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val enabled = !state.isSaving
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "type") {
            CountTypeSection(
                selected = state.type,
                enabled = enabled && !state.isEditing,
                onSelect = { onEvent(StockCountFormUiEvent.OnTypeSelected(it)) }
            )
        }
        item(key = "reason") {
            CountReasonField(
                value = state.reason,
                enabled = enabled,
                onValueChange = { onEvent(StockCountFormUiEvent.OnReasonChanged(it)) }
            )
        }
        item(key = "lines_header") {
            CountLinesHeader(
                lineCount = state.lines.size,
                enabled = enabled,
                onAdd = { onEvent(StockCountFormUiEvent.OnAddProductClick) },
                onScan = onScanBarcode
            )
        }
        if (state.lines.isEmpty()) {
            item(key = "lines_empty") { CountLinesEmpty(enabled = enabled, onAdd = { onEvent(StockCountFormUiEvent.OnAddProductClick) }) }
        } else {
            items(state.lines, key = { "${it.productId}:${it.batchId.orEmpty()}" }) { line ->
                CountLineCard(
                    modifier = Modifier.entrance(),
                    line = line,
                    enabled = enabled,
                    onEdit = { onEvent(StockCountFormUiEvent.OnEditLine(line.key)) },
                    onRemove = { onEvent(StockCountFormUiEvent.OnRemoveLineClick(line.key)) }
                )
            }
        }
    }
}
