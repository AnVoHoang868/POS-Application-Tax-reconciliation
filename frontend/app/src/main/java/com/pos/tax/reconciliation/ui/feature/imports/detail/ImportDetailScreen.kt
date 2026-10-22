package com.pos.tax.reconciliation.ui.feature.imports.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptDetail
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.imports.detail.components.ImportCancelBanner
import com.pos.tax.reconciliation.ui.feature.imports.detail.components.ImportCancelBlockedDialog
import com.pos.tax.reconciliation.ui.feature.imports.detail.components.ImportCancelButton
import com.pos.tax.reconciliation.ui.feature.imports.detail.components.ImportCancelDialog
import com.pos.tax.reconciliation.ui.feature.imports.detail.components.ImportDetailHeader
import com.pos.tax.reconciliation.ui.feature.imports.detail.components.ImportDetailInfoCard
import com.pos.tax.reconciliation.ui.feature.imports.detail.components.ImportDetailLineRow
import com.pos.tax.reconciliation.ui.feature.suppliers.detail.components.SupplierStatTile
import kotlinx.coroutines.launch

/** Chi tiết phiếu nhập: tiền hàng, thanh toán, dòng hàng và nút hủy phiếu. */
@Composable
fun ImportDetailScreen(
    viewModel: ImportDetailViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val cancelledMessage = stringResource(R.string.m3i_cancel_done)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(ImportDetailUiEvent.OnScreenResumed) }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            val message = when (effect) {
                is ImportDetailUiEffect.ShowToast -> effect.message
                ImportDetailUiEffect.Cancelled -> cancelledMessage
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            launch { snackbarHostState.showSnackbar(message) }
        }
    }

    ImportDetailContent(uiState, viewModel::onEvent, onNavigateBack, snackbarHostState)
}

@Composable
private fun ImportDetailContent(
    uiState: ImportDetailUiState,
    onEvent: (ImportDetailUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val detail = uiState.detail
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            Column {
                AppHero {
                    AppHeroTopBar(
                        title = stringResource(R.string.m3i_detail_title),
                        onBack = onNavigateBack,
                        bottomPadding = if (detail != null) 56.dp else 16.dp
                    )
                }
                if (detail != null) {
                    // Biểu tượng phiếu đè lên mép dưới của đầu trang (nửa trong, nửa ngoài).
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val pull = 36.dp.roundToPx()
                                layout(placeable.width, (placeable.height - pull).coerceAtLeast(0)) {
                                    placeable.placeRelative(0, -pull)
                                }
                            }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(4.dp).size(64.dp)
                        ) {
                            Icon(
                                Icons.Default.LocalShipping,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                uiState.isLoading && detail == null -> LoadingState()
                uiState.loadError != null && detail == null -> ErrorState(
                    message = uiState.loadError,
                    retryLabel = stringResource(R.string.m1_retry),
                    onRetry = { onEvent(ImportDetailUiEvent.OnRetry) }
                )
                detail != null -> DetailBody(uiState, detail, onEvent)
            }
        }
    }

    if (uiState.showCancelDialog && detail != null) {
        ImportCancelDialog(
            receiptCode = detail.receipt.receiptCode,
            reason = uiState.cancelReason,
            loading = uiState.isCancelling,
            confirmEnabled = uiState.canConfirmCancel,
            onReasonChange = { onEvent(ImportDetailUiEvent.OnReasonChanged(it)) },
            onConfirm = { onEvent(ImportDetailUiEvent.OnConfirmCancel) },
            onDismiss = { onEvent(ImportDetailUiEvent.OnDismissCancel) }
        )
    }
    uiState.cancelBlock?.let { block ->
        ImportCancelBlockedDialog(block) { onEvent(ImportDetailUiEvent.OnDismissBlocked) }
    }
}

@Composable
private fun DetailBody(
    uiState: ImportDetailUiState,
    detail: ImportReceiptDetail,
    onEvent: (ImportDetailUiEvent) -> Unit
) {
    val receipt = detail.receipt
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { ImportDetailHeader(receipt, Modifier.entrance()) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().entrance(40)) {
                SupplierStatTile(
                    icon = Icons.Default.Inventory,
                    label = stringResource(R.string.m3i_detail_total),
                    value = CurrencyFormatter.formatVnd(receipt.totalAmount),
                    modifier = Modifier.weight(1.5f)
                )
                SupplierStatTile(
                    icon = Icons.Default.AccountBalanceWallet,
                    label = stringResource(R.string.m3i_detail_paid),
                    value = CurrencyFormatter.formatVnd(receipt.paidAmount),
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (receipt.isCancelled) item { ImportCancelBanner(receipt, Modifier.entrance(60)) }
        item { ImportDetailInfoCard(detail, Modifier.entrance(80)) }
        item {
            AppSectionCard(
                title = stringResource(R.string.m3i_detail_lines, detail.lines.size),
                icon = Icons.Default.Inventory,
                modifier = Modifier.entrance(120)
            ) {
                detail.lines.forEachIndexed { index, line ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ImportDetailLineRow(line)
                }
            }
        }
        if (uiState.canShowCancelButton) {
            item { ImportCancelButton({ onEvent(ImportDetailUiEvent.OnCancelClick) }) }
        }
    }
}
