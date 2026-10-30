package com.pos.tax.reconciliation.ui.feature.cashbook.categories

import com.pos.tax.reconciliation.ui.feature.cashbook.categories.components.*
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
import androidx.compose.material3.Switch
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

/** M9-S5: danh mục thu chi (thêm, sửa, ngừng dùng; không xóa). */
@Composable
fun ExpenseCategoriesScreen(
    onNavigateBack: () -> Unit,
    onReturnCreated: (categoryId: String) -> Unit,
    viewModel: ExpenseCategoriesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(online) { viewModel.onEvent(ExpenseCategoriesUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ExpenseCategoriesUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val text = if (effect.arg != null) context.getString(effect.messageRes, effect.arg) else context.getString(effect.messageRes)
                    snackbarHostState.showSnackbar(text)
                }
                is ExpenseCategoriesUiEffect.ReturnCreated -> onReturnCreated(effect.categoryId)
                ExpenseCategoriesUiEffect.Close -> onNavigateBack()
            }
        }
    }

    ExpenseCategoriesContent(uiState, snackbarHostState, viewModel::onEvent, onNavigateBack)
}

@Composable
fun ExpenseCategoriesContent(
    uiState: ExpenseCategoriesUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (ExpenseCategoriesUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = { AppHero { AppHeroTopBar(title = stringResource(R.string.m9_cat_title), onBack = onNavigateBack) } },
        // Chỉ người có quyền quản lý danh mục mới thấy nút Thêm.
        floatingActionButton = { if (uiState.canManage) CategoryAddFab(uiState.writeEnabled, uiState.type, onEvent) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            CashbookBanners(isReadOnly = uiState.isReadOnly, isOnline = uiState.isOnline)
            CategoryFilters(uiState, onEvent)
            Box(Modifier.weight(1f).fillMaxWidth()) { CategoryListBody(uiState, onEvent) }
        }
    }

    uiState.sheet?.let { CategorySheet(it, uiState, onEvent) }
    uiState.deactivating?.let { DeactivateDialog(it, uiState, onEvent) }
}
