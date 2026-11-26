package com.pos.tax.reconciliation.ui.feature.products.components

import com.pos.tax.reconciliation.ui.common.PillChip

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.products.ProductsUiEvent
import com.pos.tax.reconciliation.ui.feature.products.ProductsUiState
import com.pos.tax.reconciliation.ui.feature.products.labelRes

/**
 * Hàng lọc của danh sách sản phẩm:
 *  - nút "Bộ lọc" (kèm số bộ lọc đang bật) mở bảng lọc đầy đủ, cùng hai chip lọc nhanh;
 *  - khi đang lọc: chip từng điều kiện (chạm để bỏ nhanh) và nút "Xóa lọc".
 * Dùng lại đúng các sự kiện lọc cũ của màn hình.
 */
@Composable
internal fun FilterRow(
    uiState: ProductsUiState,
    onEvent: (ProductsUiEvent) -> Unit,
    onOpenFilter: () -> Unit
) {
    val filter = uiState.filter
    val count = listOf(filter.categoryId != null, filter.productType != null, filter.lowStock, filter.nearExpiry).count { it }
    val categoryName = filter.categoryId?.let { id ->
        uiState.categories.firstOrNull { it.id == id }?.name ?: stringResource(R.string.m2_filter_category)
    }

    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PillChip(
            label = stringResource(R.string.prod_ui_filter_title),
            selected = count > 0,
            onClick = onOpenFilter,
            leadingIcon = Icons.Default.Tune,
            badge = count.takeIf { it > 0 }
        )
        PillChip(
            label = stringResource(R.string.m2_filter_low_stock),
            selected = filter.lowStock,
            onClick = { onEvent(ProductsUiEvent.OnToggleLowStock) }
        )
        PillChip(
            label = stringResource(R.string.m2_filter_near_expiry),
            selected = filter.nearExpiry,
            onClick = { onEvent(ProductsUiEvent.OnToggleNearExpiry) }
        )
    }

    if (categoryName != null || filter.productType != null) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (categoryName != null) {
                ActiveFilterChip(categoryName) { onEvent(ProductsUiEvent.OnCategorySelected(null)) }
            }
            filter.productType?.let { type ->
                ActiveFilterChip(stringResource(type.labelRes())) { onEvent(ProductsUiEvent.OnTypeSelected(null)) }
            }
            PillChip(
                label = stringResource(R.string.m2_filter_clear),
                selected = false,
                onClick = { onEvent(ProductsUiEvent.OnClearFilters) },
                height = 32.dp,
                leadingIcon = Icons.Default.Close,
                danger = true
            )
        }
    } else if (count > 0) {
        // chỉ còn chip lọc nhanh đang bật: vẫn cho xóa nhanh ngay hàng đó
        Row(Modifier.fillMaxWidth()) {
            PillChip(
                label = stringResource(R.string.m2_filter_clear),
                selected = false,
                onClick = { onEvent(ProductsUiEvent.OnClearFilters) },
                height = 32.dp,
                leadingIcon = Icons.Default.Close,
                danger = true
            )
        }
    }
}

/** Chip điều kiện đang lọc; chạm để bỏ điều kiện đó. */
@Composable
private fun ActiveFilterChip(label: String, onRemove: () -> Unit) {
    Surface(
        onClick = onRemove,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(32.dp).padding(start = 13.dp, end = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
            Spacer(Modifier.size(5.dp))
            Icon(Icons.Default.Close, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        }
    }
}
