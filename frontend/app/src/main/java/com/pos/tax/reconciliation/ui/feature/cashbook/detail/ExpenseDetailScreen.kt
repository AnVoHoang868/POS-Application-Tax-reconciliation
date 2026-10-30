package com.pos.tax.reconciliation.ui.feature.cashbook.detail

import com.pos.tax.reconciliation.ui.feature.cashbook.detail.components.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.cashbook.Expense
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroChip
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.account.components.accountTypeLabel
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookBanners
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatSignedAmount
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatSignedLedger
import com.pos.tax.reconciliation.ui.feature.cashbook.components.HeroStatusBadge
import com.pos.tax.reconciliation.ui.feature.cashbook.components.StatusBadgeKind

/** M9-S3 (chi tiết phiếu) và M9-S4 (hộp hủy phiếu). */
@Composable
fun ExpenseDetailScreen(
    onNavigateBack: () -> Unit,
    viewModel: ExpenseDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(online) { viewModel.onEvent(ExpenseDetailUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            snackbarHostState.currentSnackbarData?.dismiss()
            when (effect) {
                is ExpenseDetailUiEffect.ShowVoided ->
                    snackbarHostState.showSnackbar(context.getString(R.string.m9_detail_voided_ok, effect.code))
                is ExpenseDetailUiEffect.ShowMessage ->
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
            }
        }
    }

    ExpenseDetailContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack
    )
}

@Composable
fun ExpenseDetailContent(
    uiState: ExpenseDetailUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (ExpenseDetailUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    val expense = uiState.expense
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = expense?.code ?: stringResource(R.string.m9_detail_title),
                    onBack = onNavigateBack,
                    bottomPadding = if (expense != null) 8.dp else 16.dp
                )
                if (expense != null) {
                    Box(Modifier.fillMaxWidth().padding(bottom = 16.dp), contentAlignment = Alignment.Center) {
                        HeroStatusBadge(if (expense.isVoided) StatusBadgeKind.Voided else StatusBadgeKind.Active)
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            CashbookBanners(isReadOnly = uiState.isReadOnly, isOnline = uiState.isOnline)
            Box(Modifier.weight(1f).fillMaxWidth()) { DetailStateBody(uiState, onEvent, onNavigateBack) }
        }
    }

    if (expense != null) uiState.voidDialog?.let { VoidDialog(expense, it, uiState, onEvent) }
}
