package com.pos.tax.reconciliation.ui.feature.cashbook.categories.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.ReceiptLong
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.SwitchRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategory
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookBanners
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookSheet
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SkeletonRows
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.feature.cashbook.categories.*


@Composable
internal fun DeactivateDialog(
    category: ExpenseCategory,
    uiState: ExpenseCategoriesUiState,
    onEvent: (ExpenseCategoriesUiEvent) -> Unit
) {
    AppDialog(
        title = stringResource(R.string.m9_cat_deactivate_title, category.name),
        onDismiss = { onEvent(ExpenseCategoriesUiEvent.OnDeactivateDismiss) },
        confirmLabel = stringResource(R.string.m9_cat_deactivate_ok),
        onConfirm = { onEvent(ExpenseCategoriesUiEvent.OnDeactivateConfirm) },
        dismissLabel = stringResource(R.string.m9_cat_deactivate_keep),
        loading = uiState.isDeactivating,
        confirmEnabled = uiState.writeEnabled,
        icon = Icons.Default.Warning,
        destructive = true
    ) {
        Text(stringResource(R.string.m9_cat_deactivate_message), style = MaterialTheme.typography.bodyMedium)
        uiState.deactivateErrorRes?.let {
            Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Bảng thêm hoặc sửa danh mục; lỗi hiện TRONG bảng. */
@Composable
internal fun CategorySheet(
    sheet: CategorySheetState,
    uiState: ExpenseCategoriesUiState,
    onEvent: (ExpenseCategoriesUiEvent) -> Unit
) {
    val editable = uiState.writeEnabled && !sheet.isSaving
    CashbookSheet(
        title = stringResource(if (sheet.isEdit) R.string.m9_cat_sheet_edit_title else R.string.m9_cat_sheet_add_title),
        onDismiss = { onEvent(ExpenseCategoriesUiEvent.OnSheetDismiss) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CategoryTypeSection(sheet, editable, onEvent)
            CategoryNameField(sheet, editable, onEvent)
            if (sheet.type == ExpenseType.EXPENSE) CategoryTaxToggle(sheet, editable, onEvent)
            // Lỗi cấp bảng hiện TRONG bảng (Snackbar nằm sau bảng nên người dùng không thấy).
            sheet.errorRes?.let {
                Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            CategorySheetActions(sheet, uiState, onEvent)
        }
    }
}

@Composable
private fun CategoryTypeSection(sheet: CategorySheetState, editable: Boolean, onEvent: (ExpenseCategoriesUiEvent) -> Unit) {
    if (sheet.isEdit) {
        Text(
            "${stringResource(R.string.m9_cat_field_type)}: " +
                stringResource(if (sheet.type == ExpenseType.EXPENSE) R.string.m9_type_expense else R.string.m9_type_income),
            style = MaterialTheme.typography.bodyLarge
        )
        return
    }
    AppSegmentedControl(
        options = listOf(
            ExpenseType.EXPENSE to stringResource(R.string.m9_cat_tab_expense),
            ExpenseType.OTHER_INCOME to stringResource(R.string.m9_cat_tab_income)
        ),
        selected = sheet.type,
        onSelect = { onEvent(ExpenseCategoriesUiEvent.OnSheetTypeChanged(it)) },
        enabled = editable
    )
    Text(
        stringResource(R.string.m9_cat_type_fixed_helper),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
internal fun CategoryNameField(sheet: CategorySheetState, editable: Boolean, onEvent: (ExpenseCategoriesUiEvent) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AppTextField(
        value = sheet.name,
        onValueChange = { onEvent(ExpenseCategoriesUiEvent.OnNameChanged(it)) },
        label = stringResource(R.string.m9_cat_field_name),
        placeholder = stringResource(R.string.m9_cat_name_hint),
        helper = if (sheet.name.length >= 200) stringResource(R.string.m9_form_counter, sheet.name.length, 255) else null,
        error = sheet.nameError?.let { stringResource(it) },
        enabled = editable,
        maxLength = 255,
        imeAction = ImeAction.Done,
        onImeAction = { onEvent(ExpenseCategoriesUiEvent.OnSave) },
        modifier = Modifier.focusRequester(focus)
    )
}

@Composable
internal fun CategoryTaxToggle(sheet: CategorySheetState, editable: Boolean, onEvent: (ExpenseCategoriesUiEvent) -> Unit) {
    AppSurfaceCard {
        SwitchRow(
            title = stringResource(R.string.m9_cat_switch_tax),
            supporting = stringResource(R.string.m9_cat_switch_tax_helper),
            checked = sheet.isTaxDeductible,
            onCheckedChange = { onEvent(ExpenseCategoriesUiEvent.OnTaxChanged(it)) },
            leadingIcon = Icons.Default.ReceiptLong,
            enabled = editable,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
    }
}

/** Nút Lưu và thao tác phụ (ngừng dùng, dùng lại) cách nhau để khỏi bấm nhầm. */
@Composable
internal fun CategorySheetActions(
    sheet: CategorySheetState,
    uiState: ExpenseCategoriesUiState,
    onEvent: (ExpenseCategoriesUiEvent) -> Unit
) {
    Button(
        onClick = { onEvent(ExpenseCategoriesUiEvent.OnSave) },
        enabled = sheet.canSave && uiState.writeEnabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    ) {
        if (sheet.isSaving) {
            CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        } else {
            Text(stringResource(R.string.m9_cat_save), style = MaterialTheme.typography.titleMedium)
        }
    }
    val editing = sheet.editing ?: return
    Column(Modifier.padding(top = 8.dp)) {
        val enabled = uiState.writeEnabled && !sheet.isSaving
        if (editing.isActive) {
            TextButton(
                onClick = { onEvent(ExpenseCategoriesUiEvent.OnDeactivateClicked) },
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.m9_cat_deactivate), color = MaterialTheme.colorScheme.error) }
        } else {
            TextButton(
                onClick = { onEvent(ExpenseCategoriesUiEvent.OnReactivate) },
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.m9_cat_reactivate)) }
        }
    }
}
