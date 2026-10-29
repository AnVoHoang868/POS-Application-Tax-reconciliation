@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.pos.tax.reconciliation.ui.feature.cashbook.form

import com.pos.tax.reconciliation.ui.feature.cashbook.form.components.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.account.components.accountTypeLabel
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.PostedNotice
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookBanners
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookSheet
import com.pos.tax.reconciliation.ui.feature.cashbook.components.ChoiceField
import com.pos.tax.reconciliation.ui.feature.cashbook.components.RetryButton
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.cashbook.components.VnDatePickerDialog
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatSignedAmount
import kotlinx.coroutines.delay

/** M9-S2: form lập phiếu chi hoặc phiếu thu khác. */
@Composable
fun ExpenseFormScreen(
    onNavigateBack: () -> Unit,
    onCreated: (PostedNotice) -> Unit,
    onNavigateToList: () -> Unit,
    onCreateCategory: (ExpenseType) -> Unit,
    createdCategoryId: String?,
    onCreatedCategoryConsumed: () -> Unit,
    viewModel: ExpenseFormViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val haptics = com.pos.tax.reconciliation.ui.common.rememberCashbookHaptics()
    val amountFocus = remember { FocusRequester() }
    val recipientFocus = remember { FocusRequester() }
    val noteFocus = remember { FocusRequester() }
    val categoryBring = remember { BringIntoViewRequester() }
    val accountBring = remember { BringIntoViewRequester() }
    val timeBring = remember { BringIntoViewRequester() }

    LaunchedEffect(online) { viewModel.onEvent(ExpenseFormUiEvent.OnConnectivityChanged(online)) }
    // Danh mục vừa tạo ở màn danh mục: tải lại và chọn sẵn.
    LaunchedEffect(createdCategoryId) {
        if (createdCategoryId != null) {
            viewModel.onEvent(ExpenseFormUiEvent.OnCategoryCreated(createdCategoryId))
            onCreatedCategoryConsumed()
        }
    }
    // Tiêu điểm tự đặt vào ô Số tiền khi mở màn.
    LaunchedEffect(Unit) {
        delay(300)
        runCatching { amountFocus.requestFocus() }
    }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ExpenseFormUiEffect.Created -> { haptics.confirm(); onCreated(effect.notice) }
                ExpenseFormUiEffect.Close -> onNavigateBack()
                ExpenseFormUiEffect.NavigateToList -> onNavigateToList()
                is ExpenseFormUiEffect.NavigateToCreateCategory -> onCreateCategory(effect.type)
                is ExpenseFormUiEffect.FocusField -> runCatching {
                    when (effect.field) {
                        FormField.AMOUNT -> amountFocus.requestFocus()
                        FormField.CATEGORY -> categoryBring.bringIntoView()
                        FormField.ACCOUNT -> accountBring.bringIntoView()
                        FormField.TIME -> timeBring.bringIntoView()
                        FormField.RECIPIENT -> recipientFocus.requestFocus()
                        FormField.NOTE -> noteFocus.requestFocus()
                    }
                }
            }
        }
    }
    BackHandler(enabled = true) { viewModel.onEvent(ExpenseFormUiEvent.OnBackPressed) }

    ExpenseFormContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onNavigateBack = { viewModel.onEvent(ExpenseFormUiEvent.OnBackPressed) },
        focus = FormFocus(amountFocus, recipientFocus, noteFocus, categoryBring, accountBring, timeBring)
    )
}

/** Các bộ điều khiển tiêu điểm và cuộn tới ô; truyền từ Screen để Content không cần ViewModel. */
@OptIn(ExperimentalFoundationApi::class)
class FormFocus(
    val amount: FocusRequester,
    val recipient: FocusRequester,
    val note: FocusRequester,
    val category: BringIntoViewRequester,
    val account: BringIntoViewRequester,
    val time: BringIntoViewRequester
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExpenseFormContent(
    uiState: ExpenseFormUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (ExpenseFormUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    focus: FormFocus = FormFocus(FocusRequester(), FocusRequester(), FocusRequester(), BringIntoViewRequester(), BringIntoViewRequester(), BringIntoViewRequester())
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { com.pos.tax.reconciliation.ui.common.AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = { FormTopBar(uiState.type, onNavigateBack) },
        bottomBar = { FormBottomBar(uiState, onEvent) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            CashbookBanners(isReadOnly = uiState.isReadOnly, isOnline = uiState.isOnline)
            FormFieldsColumn(uiState, focus, onEvent, Modifier.weight(1f))
        }
    }

    FormSheets(uiState, onEvent)
    FormDialogs(uiState, onEvent)
}
