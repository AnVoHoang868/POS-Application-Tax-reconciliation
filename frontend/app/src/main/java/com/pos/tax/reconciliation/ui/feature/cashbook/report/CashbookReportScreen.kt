package com.pos.tax.reconciliation.ui.feature.cashbook.report

import com.pos.tax.reconciliation.ui.feature.cashbook.report.components.*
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookReport
import com.pos.tax.reconciliation.domain.model.cashbook.ReportLine
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.account.components.TxnTone
import com.pos.tax.reconciliation.ui.feature.account.components.accountTypeLabel
import com.pos.tax.reconciliation.ui.feature.account.components.txnPresentation
import com.pos.tax.reconciliation.ui.feature.account.components.txnStyle
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookBanners
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookSheet
import com.pos.tax.reconciliation.ui.feature.cashbook.components.ChoiceField
import com.pos.tax.reconciliation.ui.feature.cashbook.components.RetryButton
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SkeletonRows
import com.pos.tax.reconciliation.ui.feature.cashbook.components.VnDateField
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatBalance
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatSignedLedger
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip


/** M9-S6: báo cáo sổ quỹ (chỉ xem). */
@Composable
fun CashbookReportScreen(
    onNavigateBack: () -> Unit,
    onOpenExpense: (String) -> Unit,
    viewModel: CashbookReportViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(online) { viewModel.onEvent(CashbookReportUiEvent.OnConnectivityChanged(online)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(CashbookReportUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is CashbookReportUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
            }
        }
    }

    CashbookReportContent(uiState, snackbarHostState, viewModel::onEvent, onNavigateBack, onOpenExpense)
}

@Composable
fun CashbookReportContent(
    uiState: CashbookReportUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (CashbookReportUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenExpense: (String) -> Unit
) {
    val listState = rememberLazyListState()
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.m9_rpt_title),
                    subtitle = if (uiState.noPermission) null else "${uiState.from.toDisplay()} – ${uiState.to.toDisplay()}",
                    onBack = onNavigateBack
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // Báo cáo xem được cả khi gói hết hạn nên không có biểu ngữ chỉ đọc; chỉ có biểu ngữ cần mạng.
            CashbookBanners(isReadOnly = false, isOnline = uiState.isOnline)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    // Không đủ quyền: màn "không có quyền", không có request nào được gửi.
                    uiState.noPermission -> EmptyState(
                        icon = Icons.Default.Block,
                        title = stringResource(R.string.m9_no_permission_title),
                        message = stringResource(R.string.m9_rpt_no_permission)
                    )
                    // Lỗi: THAY cả thẻ và danh sách, không để số của lần tải trước trông như số hiện hành.
                    uiState.loadErrorRes != null && uiState.report == null -> Column(Modifier.fillMaxSize()) {
                        ReportFilters(uiState, onEvent)
                        ErrorState(
                            message = stringResource(uiState.loadErrorRes),
                            retryLabel = stringResource(R.string.m9_retry),
                            onRetry = { onEvent(CashbookReportUiEvent.OnRetry) }
                        )
                    }
                    else -> ReportBody(uiState, listState, onEvent, onOpenExpense)
                }
            }
        }
    }
    if (!uiState.noPermission) ReportSheets(uiState, onEvent)
}

