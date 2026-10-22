package com.pos.tax.reconciliation.ui.feature.products.combo.components

import com.pos.tax.reconciliation.ui.common.clearFocusOnTapOutside
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppSearchField
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.feature.products.combo.ComboEditorUiEvent
import com.pos.tax.reconciliation.ui.feature.products.combo.ComboEditorUiState

/** Bảng chọn thành phần trượt từ dưới lên: ô tìm kiếm cố định ở trên, danh sách cuộn bên dưới. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComboPickerSheet(uiState: ComboEditorUiState, onEvent: (ComboEditorUiEvent) -> Unit) {
    val addedIds = uiState.rows.map { it.productId }.toSet()
    ModalBottomSheet(
        onDismissRequest = { onEvent(ComboEditorUiEvent.OnClosePicker) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            Modifier.clearFocusOnTapOutside().navigationBarsPadding().imePadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                stringResource(R.string.m2_combo_pick_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                stringResource(R.string.ux_combo_pick_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppSearchField(
                query = uiState.pickerQuery,
                onQueryChange = { onEvent(ComboEditorUiEvent.OnPickerQueryChanged(it)) },
                placeholder = stringResource(R.string.m2_search_hint),
                clearDescription = stringResource(R.string.m2_search_clear),
                modifier = Modifier.fillMaxWidth()
            )
            Box(Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 520.dp)) {
                when {
                    uiState.pickerLoading && uiState.pickerResults.isEmpty() ->
                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                    uiState.pickerResults.isEmpty() ->
                        EmptyState(Icons.Default.SearchOff, stringResource(R.string.m2_combo_pick_none))
                    else -> LazyColumn(
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(uiState.pickerResults, key = { it.id }) { product ->
                            ComboPickerRow(
                                product = product,
                                added = product.id in addedIds,
                                onPick = { onEvent(ComboEditorUiEvent.OnPickProduct(product)) }
                            )
                        }
                    }
                }
            }
        }
    }
}
