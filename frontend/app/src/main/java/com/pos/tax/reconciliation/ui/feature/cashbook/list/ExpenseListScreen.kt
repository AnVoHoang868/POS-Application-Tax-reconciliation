@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.pos.tax.reconciliation.ui.feature.cashbook.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Category
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.CashflowActionButton
import com.pos.tax.reconciliation.ui.common.rememberCashbookHaptics
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.cashbook.PostedNotice
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookBanners
import com.pos.tax.reconciliation.ui.feature.cashbook.list.components.EmptyUnfiltered
import com.pos.tax.reconciliation.ui.feature.cashbook.list.components.ExpenseFilters
import com.pos.tax.reconciliation.ui.feature.cashbook.list.components.ExpenseListBody
import com.pos.tax.reconciliation.ui.feature.cashbook.list.components.ListErrorState
import com.pos.tax.reconciliation.ui.feature.cashbook.list.components.ListSheets
import com.pos.tax.reconciliation.ui.theme.AppWhite
import com.pos.tax.reconciliation.ui.theme.CashflowKind

/** M9-S1: danh sách phiếu thu chi. */
@Composable
fun ExpenseListScreen(
    onNavigateBack: () -> Unit,
    onOpenExpense: (String) -> Unit,
    onCreateExpense: (ExpenseType) -> Unit,
    onOpenReport: () -> Unit,
    onOpenCategories: () -> Unit,
    postedNotice: PostedNotice? = null,
    onPostedNoticeConsumed: () -> Unit = {},
    viewModel: ExpenseListViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val haptics = rememberCashbookHaptics()
    val viewLabel = stringResource(R.string.m9_list_action_view)

    LaunchedEffect(online) { viewModel.onEvent(ExpenseListUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(postedNotice) {
        if (postedNotice != null) {
            viewModel.onEvent(ExpenseListUiEvent.OnPostedNotice(postedNotice))
            onPostedNoticeConsumed()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(ExpenseListUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ExpenseListUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
                is ExpenseListUiEffect.ShowPosted -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    haptics.confirm()
                    val message = context.getString(R.string.m9_list_posted_ok, effect.code, MoneyInput.format(effect.amount))
                    val result = snackbarHostState.showSnackbar(
                        com.pos.tax.reconciliation.ui.common.ToastVisuals(message, viewLabel, context.getString(R.string.m9_toast_view_desc, effect.code))
                    )
                    if (result == SnackbarResult.ActionPerformed) onOpenExpense(effect.expenseId)
                }
                ExpenseListUiEffect.Close -> onNavigateBack()
            }
        }
    }

    ExpenseListContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onOpenExpense = onOpenExpense,
        onCreateExpense = onCreateExpense,
        onOpenReport = onOpenReport,
        onOpenCategories = onOpenCategories
    )
}

@Composable
fun ExpenseListContent(
    uiState: ExpenseListUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (ExpenseListUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenExpense: (String) -> Unit,
    onCreateExpense: (ExpenseType) -> Unit,
    onOpenReport: () -> Unit,
    onOpenCategories: () -> Unit
) {
    val listState = rememberLazyListState()
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = { ListHero(uiState.canReport, onNavigateBack, onOpenReport, onOpenCategories) },
        bottomBar = { if (uiState.showBottomBar) ListBottomBar(uiState, onCreateExpense) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            CashbookBanners(isReadOnly = uiState.isReadOnly, isOnline = uiState.isOnline)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    uiState.isEmptyUnfiltered && !uiState.isLoading && uiState.loadErrorRes == null ->
                        EmptyUnfiltered(uiState, onCreateExpense, onOpenCategories)
                    uiState.loadErrorRes != null && uiState.items.isEmpty() -> Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        ExpenseFilters(uiState, onEvent)
                        ListErrorState(uiState.loadErrorRes, { onEvent(ExpenseListUiEvent.OnRetry) })
                    }
                    else -> ExpenseListBody(uiState, listState, onEvent, onOpenExpense, bottomPadding = 16.dp)
                }
            }
        }
    }
    ListSheets(uiState, onEvent)
}

/** Hero: Back, tiêu đề, và hai nút biểu tượng Báo cáo / Danh mục (Báo cáo ẩn khi không có quyền). */
@Composable
private fun ListHero(canReport: Boolean, onBack: () -> Unit, onOpenReport: () -> Unit, onOpenCategories: () -> Unit) {
    AppHero {
        AppHeroTopBar(
            title = stringResource(R.string.m9_list_title),
            subtitle = stringResource(R.string.m9_list_subtitle),
            onBack = onBack,
            trailingSlots = 2,
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canReport) {
                        HeroIconButton(Icons.Default.BarChart, stringResource(R.string.m9_list_shortcut_report), onOpenReport)
                    }
                    HeroIconButton(Icons.Default.Category, stringResource(R.string.m9_list_shortcut_categories), onOpenCategories)
                }
            }
        )
    }
}

/** Nút biểu tượng 48x48 trong hero: contentDescription là nhãn chữ, nhấn giữ hiện gợi ý. */
@Composable
private fun HeroIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState()
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
            Icon(icon, contentDescription = label, tint = AppWhite)
        }
    }
}

/** Thanh nút đáy: Chi (trái) và Thu (phải) cùng độ nổi (cả hai Solid), mờ khi chỉ đọc hoặc mất mạng. */
@Composable
private fun ListBottomBar(uiState: ExpenseListUiState, onCreateExpense: (ExpenseType) -> Unit) {
    AppBottomActionBar {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            CashflowActionButton(
                CashflowKind.Expense, stringResource(R.string.m9_list_btn_expense), { onCreateExpense(ExpenseType.EXPENSE) },
                Modifier.weight(1f), enabled = uiState.writeEnabled
            )
            CashflowActionButton(
                CashflowKind.Income, stringResource(R.string.m9_list_btn_income), { onCreateExpense(ExpenseType.OTHER_INCOME) },
                Modifier.weight(1f), enabled = uiState.writeEnabled
            )
        }
    }
}
