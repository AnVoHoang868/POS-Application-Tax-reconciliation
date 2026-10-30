package com.pos.tax.reconciliation.ui.feature.cashbook.categories.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn

import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import com.pos.tax.reconciliation.ui.feature.cashbook.components.toKind
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.cashflowTone
import com.pos.tax.reconciliation.ui.theme.successContent
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.feature.cashbook.categories.ExpenseCategoriesUiEvent
import com.pos.tax.reconciliation.ui.feature.cashbook.categories.ExpenseCategoriesUiState
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SkeletonRows
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip

/** Nút nổi "Thêm danh mục"; mờ khi gói chỉ đọc hoặc mất mạng. */
@Composable
internal fun CategoryAddFab(enabled: Boolean, type: ExpenseType, onEvent: (ExpenseCategoriesUiEvent) -> Unit) {
    ExtendedFloatingActionButton(
        onClick = { if (enabled) onEvent(ExpenseCategoriesUiEvent.OnAddClicked()) },
        icon = { Icon(Icons.Default.Add, contentDescription = null) },
        text = { Text(stringResource(R.string.m9_cat_fab_add)) },
        containerColor = if (enabled) cashflowTone(type.toKind()).accent
        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
        contentColor = if (enabled) cashflowTone(type.toKind()).onAccent
        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        modifier = Modifier.semantics { if (!enabled) disabled() }
    )
}

@Composable
internal fun CategoryFilters(uiState: ExpenseCategoriesUiState, onEvent: (ExpenseCategoriesUiEvent) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppSegmentedControl(
            options = listOf(
                ExpenseType.EXPENSE to stringResource(R.string.m9_cat_tab_expense),
                ExpenseType.OTHER_INCOME to stringResource(R.string.m9_cat_tab_income)
            ),
            selected = uiState.type,
            onSelect = { onEvent(ExpenseCategoriesUiEvent.OnTypeSelected(it)) },
            leadingIcons = listOf(Icons.Default.ArrowUpward, Icons.Default.ArrowDownward),
            selectedContentColors = listOf(cashflowTone(CashflowKind.Expense).accent, successContent()),
            animatedIndicator = true
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            PillChip(
                label = stringResource(R.string.m9_cat_filter_active),
                selected = uiState.status == ExpenseCategoryStatus.ACTIVE,
                onClick = { onEvent(ExpenseCategoriesUiEvent.OnStatusSelected(ExpenseCategoryStatus.ACTIVE)) }
            )
            PillChip(
                label = stringResource(R.string.m9_cat_filter_inactive),
                selected = uiState.status == ExpenseCategoryStatus.INACTIVE,
                onClick = { onEvent(ExpenseCategoriesUiEvent.OnStatusSelected(ExpenseCategoryStatus.INACTIVE)) }
            )
        }
    }
}

/** Tải, lỗi, rỗng hoặc danh sách. Người không quản lý được danh mục chỉ xem: thẻ không bấm được. */
@Composable
internal fun CategoryListBody(uiState: ExpenseCategoriesUiState, onEvent: (ExpenseCategoriesUiEvent) -> Unit) {
    when {
        uiState.isLoading && uiState.items.isEmpty() -> SkeletonRows(5, Modifier.padding(horizontal = 16.dp))
        uiState.loadErrorRes != null && uiState.items.isEmpty() -> ErrorState(
            message = stringResource(uiState.loadErrorRes),
            retryLabel = stringResource(R.string.m9_retry),
            onRetry = { onEvent(ExpenseCategoriesUiEvent.OnRetry) }
        )
        uiState.items.isEmpty() -> EmptyCategories(uiState, onEvent)
        else -> LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            // chừa chỗ cho nút nổi để không che thẻ cuối
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item { CategoryGroupCard(uiState, onEvent) }
        }
    }
}
