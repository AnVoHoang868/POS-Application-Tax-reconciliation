package com.pos.tax.reconciliation.ui.feature.cashbook.categories.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategory
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.CashflowIconTile
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.feature.cashbook.categories.ExpenseCategoriesUiEvent
import com.pos.tax.reconciliation.ui.feature.cashbook.categories.ExpenseCategoriesUiState
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookStatusBadge
import com.pos.tax.reconciliation.ui.feature.cashbook.components.StatusBadgeKind
import com.pos.tax.reconciliation.ui.feature.cashbook.components.toKind
import com.pos.tax.reconciliation.ui.theme.CashflowKind

/** Thẻ nhóm duy nhất chứa mọi hàng danh mục, đường kẻ lùi 68dp. Người chỉ xem: hàng không chạm được. */
@Composable
internal fun CategoryGroupCard(uiState: ExpenseCategoriesUiState, onEvent: (ExpenseCategoriesUiEvent) -> Unit) {
    AppSurfaceCard {
        uiState.items.forEachIndexed { index, c ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant)
            CategoryRow(
                category = c,
                showInactiveBadge = uiState.status == ExpenseCategoryStatus.INACTIVE,
                onClick = if (uiState.canManage) ({ onEvent(ExpenseCategoriesUiEvent.OnItemClicked(c)) }) else null
            )
        }
    }
}

@Composable
internal fun CategoryRow(category: ExpenseCategory, showInactiveBadge: Boolean, onClick: (() -> Unit)?) {
    val scheme = MaterialTheme.colorScheme
    val inactive = !category.isActive
    val taxText = if (category.type == ExpenseType.EXPENSE) {
        stringResource(if (category.isTaxDeductible) R.string.m9_cat_tax_yes else R.string.m9_cat_tax_no)
    } else null
    val description = stringResource(
        R.string.m9_cat_row_desc, category.name, taxText.orEmpty(),
        if (inactive) stringResource(R.string.m9_cat_row_desc_inactive) else ""
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 64.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .alpha(if (inactive) 0.72f else 1f)
            .semantics(mergeDescendants = true) { contentDescription = description }
    ) {
        CashflowIconTile(category.type.toKind(), size = 40.dp, iconOverride = Icons.Default.Label)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(category.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2)
            // Loại thu khác không dùng cờ thuế (BR-M9-08): không hiện dòng thuế.
            if (taxText != null) TaxLine(category.isTaxDeductible, taxText)
            if (inactive && showInactiveBadge) CashbookStatusBadge(StatusBadgeKind.Inactive, Modifier.padding(top = 2.dp))
        }
        if (onClick != null) {
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun TaxLine(deductible: Boolean, text: String) {
    val color = if (deductible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.clearAndSetSemantics {}
    ) {
        Icon(if (deductible) Icons.Default.CheckCircle else Icons.Default.RemoveCircleOutline, null, tint = color, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
internal fun EmptyCategories(uiState: ExpenseCategoriesUiState, onEvent: (ExpenseCategoriesUiEvent) -> Unit) {
    val active = uiState.status == ExpenseCategoryStatus.ACTIVE
    val kind = if (uiState.type == ExpenseType.EXPENSE) CashflowKind.Expense else CashflowKind.Income
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.Label, kind) },
        title = if (active) {
            stringResource(if (uiState.type == ExpenseType.EXPENSE) R.string.m9_cat_empty_expense_title else R.string.m9_cat_empty_income_title)
        } else stringResource(R.string.m9_cat_empty_inactive),
        message = if (active) stringResource(R.string.m9_cat_empty_message) else null,
        modifier = Modifier.fillMaxSize(),
        // Không seed danh mục (D-6): người quản lý thấy nút tạo; người chỉ xem thì không có nút.
        primary = if (active && uiState.canManage) ({
            Button(
                onClick = { onEvent(ExpenseCategoriesUiEvent.OnAddClicked(uiState.type)) },
                enabled = uiState.writeEnabled,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    stringResource(
                        if (uiState.type == ExpenseType.EXPENSE) R.string.m9_cat_empty_cta_expense else R.string.m9_cat_empty_cta_income
                    )
                )
            }
        }) else null
    )
}
