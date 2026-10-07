package com.pos.tax.reconciliation.ui.feature.products.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.ui.feature.products.ProductsUiEvent
import com.pos.tax.reconciliation.ui.feature.products.ProductsUiState
import com.pos.tax.reconciliation.ui.feature.products.labelRes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterRow(
    uiState: ProductsUiState,
    onEvent: (ProductsUiEvent) -> Unit,
    onOpenCategories: () -> Unit
) {
    val filter = uiState.filter
    val selectedCategory = uiState.categories.firstOrNull { it.id == filter.categoryId }
    val hasChipFilter = filter.categoryId != null || filter.productType != null || filter.lowStock || filter.nearExpiry
    val check: @Composable () -> Unit = { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }

    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (hasChipFilter) {
            AssistChip(
                onClick = { onEvent(ProductsUiEvent.OnClearFilters) },
                label = { Text(stringResource(R.string.m2_filter_clear)) },
                leadingIcon = { Icon(Icons.Default.Close, null, Modifier.size(18.dp)) }
            )
        }
        FilterDropdownChip(
            label = selectedCategory?.name ?: stringResource(R.string.m2_filter_category),
            selected = selectedCategory != null
        ) { dismiss ->
            DropdownMenuItem(
                text = { Text(stringResource(R.string.m2_filter_all_categories)) },
                trailingIcon = if (filter.categoryId == null) check else null,
                onClick = { dismiss(); onEvent(ProductsUiEvent.OnCategorySelected(null)) }
            )
            uiState.categories.forEach { category ->
                DropdownMenuItem(
                    text = { Text(category.name) },
                    trailingIcon = if (category.id == filter.categoryId) check else null,
                    onClick = { dismiss(); onEvent(ProductsUiEvent.OnCategorySelected(category.id)) }
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.m2_btn_categories), color = MaterialTheme.colorScheme.primary) },
                onClick = { dismiss(); onOpenCategories() }
            )
        }
        FilterDropdownChip(
            label = filter.productType?.let { stringResource(it.labelRes()) } ?: stringResource(R.string.m2_filter_type),
            selected = filter.productType != null
        ) { dismiss ->
            DropdownMenuItem(
                text = { Text(stringResource(R.string.m2_filter_all_types)) },
                trailingIcon = if (filter.productType == null) check else null,
                onClick = { dismiss(); onEvent(ProductsUiEvent.OnTypeSelected(null)) }
            )
            ProductType.entries.forEach { type ->
                DropdownMenuItem(
                    text = { Text(stringResource(type.labelRes())) },
                    trailingIcon = if (filter.productType == type) check else null,
                    onClick = { dismiss(); onEvent(ProductsUiEvent.OnTypeSelected(type)) }
                )
            }
        }
        FilterChip(
            selected = filter.lowStock,
            onClick = { onEvent(ProductsUiEvent.OnToggleLowStock) },
            label = { Text(stringResource(R.string.m2_filter_low_stock)) },
            leadingIcon = if (filter.lowStock) check else null
        )
        FilterChip(
            selected = filter.nearExpiry,
            onClick = { onEvent(ProductsUiEvent.OnToggleNearExpiry) },
            label = { Text(stringResource(R.string.m2_filter_near_expiry)) },
            leadingIcon = if (filter.nearExpiry) check else null
        )
    }
}
