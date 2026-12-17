package com.pos.tax.reconciliation.ui.feature.tax.einvoice.reconcile

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.PillChip
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxBanners
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxDetailSkeleton
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxLoadErrorState
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxNoPermission
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.reconcile.components.MismatchRow
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.reconcile.components.ReconcileSummaryCard
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** M11 SePay: màn đối chiếu theo quý. */
@Composable
fun TaxEinvoiceReconcileScreen(
    onNavigateBack: () -> Unit,
    onOpenEinvoice: (String) -> Unit,
    viewModel: TaxEinvoiceReconcileViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(online) { viewModel.onEvent(TaxEinvoiceReconcileUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                TaxEinvoiceReconcileUiEffect.NavigateBack -> onNavigateBack()
                is TaxEinvoiceReconcileUiEffect.NavigateToEinvoice -> onOpenEinvoice(effect.id)
            }
        }
    }
    TaxEinvoiceReconcileContent(uiState, snackbarHostState, viewModel::onEvent)
}

@Composable
fun TaxEinvoiceReconcileContent(
    uiState: TaxEinvoiceReconcileUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (TaxEinvoiceReconcileUiEvent) -> Unit
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.m11_recon_title),
                    subtitle = stringResource(R.string.m11_recon_subtitle, uiState.quarter, uiState.year),
                    onBack = { onEvent(TaxEinvoiceReconcileUiEvent.OnBack) }
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (uiState.noPermission) {
                TaxNoPermission()
                return@Column
            }
            TaxBanners(isReadOnly = false, isOnline = uiState.isOnline)
            PeriodRow(uiState, onEvent)
            Box(Modifier.weight(1f).fillMaxWidth()) { Body(uiState, onEvent) }
        }
    }
}

/** Hàng chọn năm rồi quý, cuộn ngang trên màn hẹp. */
@Composable
private fun PeriodRow(uiState: TaxEinvoiceReconcileUiState, onEvent: (TaxEinvoiceReconcileUiEvent) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = PosSpacing.l, vertical = PosSpacing.s)
    ) {
        uiState.years.forEach { year ->
            PillChip(year.toString(), uiState.year == year, { onEvent(TaxEinvoiceReconcileUiEvent.OnSelectYear(year)) }, height = PosSize.touch)
        }
        (1..QUARTERS).forEach { q ->
            PillChip(
                stringResource(R.string.m11_recon_quarter_chip, q), uiState.quarter == q,
                { onEvent(TaxEinvoiceReconcileUiEvent.OnSelectQuarter(q)) }, height = PosSize.touch
            )
        }
    }
}

/** Bốn trạng thái: tải, lỗi chặn có thử lại, khớp hoàn toàn (rỗng), có dòng lệch. */
@Composable
private fun Body(uiState: TaxEinvoiceReconcileUiState, onEvent: (TaxEinvoiceReconcileUiEvent) -> Unit) {
    val report = uiState.report
    when {
        uiState.isLoading -> TaxDetailSkeleton(Modifier.testTag("recon_loading"))
        uiState.loadError != null -> TaxLoadErrorState(
            error = uiState.loadError,
            title = stringResource(R.string.m11_recon_load_error),
            onRetry = { onEvent(TaxEinvoiceReconcileUiEvent.OnRetryLoad) }
        )
        report != null -> LazyColumn(
            contentPadding = PaddingValues(PosSpacing.l),
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxSize().testTag("recon_list")
        ) {
            item(key = "summary") { ReconcileSummaryCard(report) }
            if (report.items.isEmpty()) {
                item(key = "empty") {
                    ArtEmptyState(
                        art = { EmptyArt(Icons.Default.CheckCircle, CashflowKind.Neutral, badges = false) },
                        title = stringResource(R.string.m11_recon_empty_title),
                        message = stringResource(R.string.m11_recon_empty_msg),
                        modifier = Modifier.fillMaxWidth().testTag("recon_empty")
                    )
                }
            } else {
                items(count = report.items.size, key = { "item_$it" }) { index -> MismatchRow(
                    report.items[index], uiState.providerCode,
                    onOpen = report.items[index].einvoiceId?.let { id -> { onEvent(TaxEinvoiceReconcileUiEvent.OnOpenEinvoice(id)) } }
                )
            }
            }
        }
    }
}

private const val QUARTERS = 4
