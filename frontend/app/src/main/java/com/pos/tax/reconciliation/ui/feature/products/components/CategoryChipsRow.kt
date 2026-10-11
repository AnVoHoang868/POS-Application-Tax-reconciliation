package com.pos.tax.reconciliation.ui.feature.products.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.products.ProductsUiEvent
import com.pos.tax.reconciliation.ui.feature.products.ProductsUiState

/**
 * Hàng chip danh mục: "Tất cả", từng danh mục (chạm lại để bỏ chọn) và nút "Quản lý danh mục"
 * luôn nằm cuối hàng, có chữ rõ ràng để dễ tìm lối vào màn danh mục.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryChipsRow(
    uiState: ProductsUiState,
    onEvent: (ProductsUiEvent) -> Unit,
    onOpenCategories: () -> Unit
) {
    val selectedId = uiState.filter.categoryId
    val check: @Composable () -> Unit = { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = selectedId == null,
            onClick = { onEvent(ProductsUiEvent.OnCategorySelected(null)) },
            label = { Text(stringResource(R.string.ux_cat_chip_all)) },
            leadingIcon = if (selectedId == null) check else null
        )
        uiState.categories.forEach { category ->
            val selected = category.id == selectedId
            FilterChip(
                selected = selected,
                onClick = { onEvent(ProductsUiEvent.OnCategorySelected(if (selected) null else category.id)) },
                label = { Text(category.name) },
                leadingIcon = if (selected) check else null
            )
        }
        AssistChip(
            onClick = onOpenCategories,
            label = { Text(stringResource(R.string.ux_cat_chip_manage)) },
            leadingIcon = { Icon(Icons.Default.Tune, null, Modifier.size(18.dp)) },
            colors = AssistChipDefaults.assistChipColors(
                labelColor = MaterialTheme.colorScheme.primary,
                leadingIconContentColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}
