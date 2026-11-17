package com.pos.tax.reconciliation.ui.feature.products.components

import com.pos.tax.reconciliation.ui.common.PillChip

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.feature.products.ProductsUiEvent
import com.pos.tax.reconciliation.ui.feature.products.ProductsUiState
import com.pos.tax.reconciliation.ui.feature.products.labelRes

/**
 * Bảng lọc sản phẩm: chọn danh mục (có ô tìm khi danh mục nhiều), loại sản phẩm và tình trạng.
 * Giá trị chọn được giữ tạm trong bảng; bấm "Áp dụng" mới bắn các sự kiện lọc cũ
 * (OnCategorySelected / OnTypeSelected / OnToggleLowStock / OnToggleNearExpiry) cho những mục có đổi.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProductFilterSheet(
    uiState: ProductsUiState,
    onEvent: (ProductsUiEvent) -> Unit,
    onOpenCategories: () -> Unit,
    onDismiss: () -> Unit
) {
    val filter = uiState.filter
    var categoryId by remember { mutableStateOf(filter.categoryId) }
    var type by remember { mutableStateOf(filter.productType) }
    var lowStock by remember { mutableStateOf(filter.lowStock) }
    var nearExpiry by remember { mutableStateOf(filter.nearExpiry) }
    var query by remember { mutableStateOf("") }
    val draftCount = listOf(categoryId != null, type != null, lowStock, nearExpiry).count { it }
    val matches = uiState.categories.filter { it.name.matchesSearch(query) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Text(
                text = stringResource(R.string.prod_ui_filter_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
            )
            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
            ) {
                SectionHeader(stringResource(R.string.prod_ui_filter_category)) {
                    Surface(
                        onClick = { onDismiss(); onOpenCategories() },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.height(36.dp).padding(start = 12.dp, end = 8.dp)
                        ) {
                            Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(R.string.prod_ui_filter_manage),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                if (uiState.categories.size > SEARCH_FROM) {
                    CategorySearchField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = stringResource(R.string.prod_ui_filter_search_cat)
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    if (matches.isEmpty() && query.isNotBlank()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp)
                        ) {
                            Text(
                                stringResource(R.string.prod_ui_filter_none, query.trim()),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            Text(
                                stringResource(R.string.prod_ui_filter_none_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    } else {
                        Column(Modifier.heightIn(max = 232.dp).verticalScroll(rememberScrollState())) {
                            if (query.isBlank()) {
                                CategoryRadioRow(stringResource(R.string.m2_filter_all_categories), categoryId == null) { categoryId = null }
                            }
                            matches.forEach { category ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                CategoryRadioRow(category.name, categoryId == category.id) {
                                    categoryId = if (categoryId == category.id) null else category.id
                                }
                            }
                        }
                    }
                }
                if (uiState.categories.size > SEARCH_FROM) {
                    Text(
                        text = if (query.isBlank()) stringResource(R.string.prod_ui_filter_scroll_more, uiState.categories.size)
                        else stringResource(R.string.prod_ui_filter_results, matches.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                    )
                }

                SectionHeader(stringResource(R.string.prod_ui_filter_type))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    PillChip(
                        label = stringResource(R.string.ux_cat_chip_all),
                        selected = type == null,
                        onClick = { type = null },
                        height = 40.dp
                    )
                    ProductType.entries.forEach { entry ->
                        PillChip(
                            label = stringResource(entry.labelRes()),
                            selected = type == entry,
                            onClick = { type = if (type == entry) null else entry },
                            height = 40.dp
                        )
                    }
                }

                SectionHeader(stringResource(R.string.prod_ui_filter_status))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(Modifier.padding(horizontal = 14.dp)) {
                        SwitchLine(stringResource(R.string.m2_filter_low_stock), lowStock) { lowStock = it }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        SwitchLine(stringResource(R.string.m2_filter_near_expiry), nearExpiry) { nearExpiry = it }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                AppOutlinedButton(
                    text = stringResource(R.string.m2_filter_clear),
                    onClick = { categoryId = null; type = null; lowStock = false; nearExpiry = false; query = "" },
                    enabled = draftCount > 0,
                    modifier = Modifier.width(116.dp)
                )
                AppPrimaryButton(
                    text = if (draftCount > 0) stringResource(R.string.prod_ui_filter_apply_n, draftCount)
                    else stringResource(R.string.prod_ui_filter_apply),
                    onClick = {
                        if (categoryId != filter.categoryId) onEvent(ProductsUiEvent.OnCategorySelected(categoryId))
                        if (type != filter.productType) onEvent(ProductsUiEvent.OnTypeSelected(type))
                        if (lowStock != filter.lowStock) onEvent(ProductsUiEvent.OnToggleLowStock)
                        if (nearExpiry != filter.nearExpiry) onEvent(ProductsUiEvent.OnToggleNearExpiry)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private const val SEARCH_FROM = 6

@Composable
private fun SectionHeader(title: String, trailing: (@Composable () -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().padding(start = 2.dp, top = 16.dp, bottom = 8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
        trailing?.invoke()
    }
}

@Composable
private fun CategoryRadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(2.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
            modifier = Modifier.size(22.dp)
        ) {
            if (selected) {
                Box(contentAlignment = Alignment.Center) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SwitchLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
