package com.pos.tax.reconciliation.ui.feature.cashbook.list.components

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.cashbook.Expense
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.account.components.accountTypeLabel
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookBanners
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookSheet
import com.pos.tax.reconciliation.ui.feature.cashbook.components.RetryButton
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SkeletonRows
import com.pos.tax.reconciliation.ui.feature.cashbook.components.VnDateField
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.feature.cashbook.list.*

@Composable
internal fun ListSheets(uiState: ExpenseListUiState, onEvent: (ExpenseListUiEvent) -> Unit) {
    when (uiState.sheet) {
        ListSheet.PERIOD -> PeriodSheet(uiState, onEvent)
        ListSheet.CATEGORY -> CashbookSheet(
            title = stringResource(R.string.m9_list_sheet_category_title),
            onDismiss = { onEvent(ExpenseListUiEvent.OnDismissSheet) }
        ) {
            SheetOptionRow(
                text = stringResource(R.string.m9_list_all_categories),
                selected = uiState.filter.categoryId == null,
                onClick = { onEvent(ExpenseListUiEvent.OnCategorySelected(null)) }
            )
            when (uiState.categoriesState) {
                LoadState.Loading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
                LoadState.Error -> LoadErrorRow { onEvent(ExpenseListUiEvent.OnOpenSheet(ListSheet.CATEGORY)) }
                LoadState.Loaded -> uiState.categories
                    .filter { uiState.filter.type == null || it.type == uiState.filter.type }
                    .forEach { c ->
                        val inactive = if (c.isActive) "" else " · ${stringResource(R.string.m9_list_inactive_suffix)}"
                        SheetOptionRow(
                            text = c.name,
                            supporting = expenseTypeLabel(c.type) + inactive,
                            selected = uiState.filter.categoryId == c.id,
                            onClick = { onEvent(ExpenseListUiEvent.OnCategorySelected(c.id)) }
                        )
                    }
            }
        }
        ListSheet.ACCOUNT -> CashbookSheet(
            title = stringResource(R.string.m9_list_sheet_account_title),
            onDismiss = { onEvent(ExpenseListUiEvent.OnDismissSheet) }
        ) {
            SheetOptionRow(
                text = stringResource(R.string.m9_list_all_accounts),
                selected = uiState.filter.accountId == null,
                onClick = { onEvent(ExpenseListUiEvent.OnAccountSelected(null)) }
            )
            when (uiState.accountsState) {
                LoadState.Loading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
                LoadState.Error -> LoadErrorRow { onEvent(ExpenseListUiEvent.OnOpenSheet(ListSheet.ACCOUNT)) }
                // Chỉ tên và loại, không số dư, với mọi vai trò.
                LoadState.Loaded -> uiState.accountOptions.forEach { a ->
                    val suffix = when (a.status) {
                        AccountStatus.ACTIVE -> ""
                        AccountStatus.INACTIVE -> " · ${stringResource(R.string.m9_list_inactive_suffix)}"
                        AccountStatus.CLOSED -> " · ${stringResource(R.string.m9_list_closed_suffix)}"
                    }
                    SheetOptionRow(
                        text = a.name,
                        supporting = accountTypeLabel(a.accountType) + suffix,
                        selected = uiState.filter.accountId == a.id,
                        onClick = { onEvent(ExpenseListUiEvent.OnAccountSelected(a.id)) }
                    )
                }
            }
        }
        null -> Unit
    }
}

@Composable
internal fun LoadErrorRow(onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.m9_form_load_error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        RetryButton(stringResource(R.string.m9_retry), onRetry, Modifier.padding(top = 8.dp))
    }
}

@Composable
internal fun PeriodSheet(uiState: ExpenseListUiState, onEvent: (ExpenseListUiEvent) -> Unit) {
    var showCustom by remember { mutableStateOf(uiState.filter.period == ListPeriod.CUSTOM) }
    CashbookSheet(
        title = stringResource(R.string.m9_list_sheet_period_title),
        onDismiss = { onEvent(ExpenseListUiEvent.OnDismissSheet) }
    ) {
        val presets = listOf(
            ListPeriod.TODAY to R.string.m9_list_period_today,
            ListPeriod.LAST_7_DAYS to R.string.m9_list_period_7d,
            ListPeriod.THIS_MONTH to R.string.m9_list_period_this_month,
            ListPeriod.LAST_MONTH to R.string.m9_list_period_last_month,
            ListPeriod.ALL to R.string.m9_list_period_all
        )
        presets.forEach { (period, label) ->
            SheetOptionRow(
                text = stringResource(label),
                selected = uiState.filter.period == period,
                onClick = { onEvent(ExpenseListUiEvent.OnPeriodSelected(period)) }
            )
        }
        SheetOptionRow(
            text = stringResource(R.string.m9_list_period_custom),
            selected = uiState.filter.period == ListPeriod.CUSTOM || showCustom,
            onClick = {
                showCustom = true
                onEvent(ExpenseListUiEvent.OnPeriodSelected(ListPeriod.CUSTOM))
            }
        )
        if (showCustom) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                VnDateField(
                    label = stringResource(R.string.m9_list_period_from),
                    value = uiState.draftFrom,
                    minDate = null,
                    maxDate = uiState.today,
                    onPicked = { onEvent(ExpenseListUiEvent.OnDraftFromChanged(it)) }
                )
                VnDateField(
                    label = stringResource(R.string.m9_list_period_to),
                    value = uiState.draftTo,
                    minDate = uiState.draftFrom,
                    maxDate = uiState.today,
                    onPicked = { onEvent(ExpenseListUiEvent.OnDraftToChanged(it)) },
                    error = uiState.draftError?.let { stringResource(it) }
                )
                Button(
                    onClick = { onEvent(ExpenseListUiEvent.OnApplyCustomRange) },
                    enabled = uiState.draftFrom != null && uiState.draftTo != null && uiState.draftError == null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.m9_list_period_apply)) }
            }
        }
    }
}
