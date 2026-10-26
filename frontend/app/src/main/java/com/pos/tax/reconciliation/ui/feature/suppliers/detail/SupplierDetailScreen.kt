package com.pos.tax.reconciliation.ui.feature.suppliers.detail

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.supplier.SupplierDetail
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.boldArgText
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.suppliers.detail.components.SupplierDebtRow
import com.pos.tax.reconciliation.ui.feature.suppliers.detail.components.SupplierDeleteButton
import com.pos.tax.reconciliation.ui.feature.suppliers.detail.components.SupplierHeroCard
import com.pos.tax.reconciliation.ui.feature.suppliers.detail.components.SupplierInfoCard
import com.pos.tax.reconciliation.ui.feature.suppliers.detail.components.SupplierReceiptRow
import com.pos.tax.reconciliation.ui.feature.suppliers.detail.components.SupplierSectionEmpty
import com.pos.tax.reconciliation.ui.feature.suppliers.detail.components.SupplierSectionTitle
import com.pos.tax.reconciliation.ui.feature.suppliers.detail.components.SupplierStatTile
import com.pos.tax.reconciliation.ui.theme.SemanticWarning
import kotlinx.coroutines.launch

/** Chi tiết nhà cung cấp: liên hệ, công nợ đang mở và phiếu nhập gần đây. */
@Composable
fun SupplierDetailScreen(
    viewModel: SupplierDetailViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenDebt: (String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(SupplierDetailUiEvent.OnScreenResumed) }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is SupplierDetailUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
                SupplierDetailUiEffect.Deleted -> onNavigateBack()
            }
        }
    }

    SupplierDetailContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onEdit = onEdit,
        onOpenDebt = onOpenDebt,
        onShowMessage = { message ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message)
            }
        },
        snackbarHostState = snackbarHostState
    )
}

@Composable
private fun SupplierDetailContent(
    uiState: SupplierDetailUiState,
    onEvent: (SupplierDetailUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenDebt: (String) -> Unit,
    onShowMessage: (String) -> Unit,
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
                        title = stringResource(R.string.m3_supplier_detail_title),
                        onBack = onNavigateBack,
                        bottomPadding = if (detail != null) 72.dp else 16.dp
                    )
                }
                if (detail != null) {
                    // Ảnh lớn đè lên mép dưới của đầu trang (một nửa trong, một nửa ngoài).
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val pull = 52.dp.roundToPx()
                                layout(placeable.width, (placeable.height - pull).coerceAtLeast(0)) {
                                    placeable.placeRelative(0, -pull)
                                }
                            }
                    ) {
                        AppAvatar(
                            name = detail.supplier.name,
                            size = 100.dp,
                            muted = !detail.supplier.isActive,
                            modifier = Modifier.padding(4.dp)
                        )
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
                    onRetry = { onEvent(SupplierDetailUiEvent.OnRetry) }
                )
                detail != null -> DetailBody(uiState, detail, onEvent, onEdit, onOpenDebt, onShowMessage)
            }
        }
    }

    if (uiState.confirmDelete && detail != null) {
        AppDialog(
            title = stringResource(R.string.m3_supplier_delete_title),
            icon = Icons.Default.Delete,
            destructive = true,
            centered = true,
            onDismiss = { onEvent(SupplierDetailUiEvent.OnDismissDialog) },
            confirmLabel = stringResource(R.string.m1_btn_delete),
            dismissLabel = stringResource(R.string.m1_btn_cancel),
            onConfirm = { onEvent(SupplierDetailUiEvent.OnConfirmDelete) },
            loading = uiState.isDeleting
        ) {
            DialogMessage(boldArgText(R.string.m3_supplier_delete_message, detail.supplier.name), centered = true)
        }
    }
}

@Composable
private fun DetailBody(
    uiState: SupplierDetailUiState,
    detail: SupplierDetail,
    onEvent: (SupplierDetailUiEvent) -> Unit,
    onEdit: (String) -> Unit,
    onOpenDebt: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val supplier = detail.supplier
    val context = LocalContext.current
    val unavailable = stringResource(R.string.m4_action_unavailable)
    val open: (Intent) -> Unit = { intent -> context.startSafely(intent, onFailure = { onShowMessage(unavailable) }) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "hero") {
            SupplierHeroCard(
                supplier = supplier,
                canEdit = uiState.canEdit,
                onCall = { supplier.phone?.let { open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", it, null))) } },
                onEmail = { supplier.email?.let { open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", it, null))) } },
                onEdit = { onEdit(supplier.id) },
                modifier = Modifier.entrance()
            )
        }
        item(key = "stats") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().entrance(delayMillis = 60)
            ) {
                SupplierStatTile(
                    icon = Icons.Default.AccountBalanceWallet,
                    label = stringResource(R.string.m3_supplier_stat_debt),
                    value = CurrencyFormatter.formatVnd(supplier.currentDebt),
                    accent = if (supplier.hasDebt) SemanticWarning else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1.5f)
                )
                SupplierStatTile(
                    icon = Icons.Default.Inventory,
                    label = stringResource(R.string.m3_supplier_stat_receipts),
                    value = detail.recentReceipts.size.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item(key = "info") { SupplierInfoCard(supplier, Modifier.entrance(delayMillis = 100)) }

        if (detail.openDebts.isNotEmpty()) {
            item(key = "debts_title") {
                SupplierSectionTitle(
                    stringResource(R.string.m3_supplier_debts_title),
                    stringResource(R.string.m3_supplier_debts_subtitle)
                )
            }
            items(detail.openDebts, key = { "debt_" + it.id }) { SupplierDebtRow(it, onClick = if (uiState.canOpenDebt) ({ onOpenDebt(it.id) }) else null) }
        }

        item(key = "receipts_title") {
            SupplierSectionTitle(
                stringResource(R.string.m3_supplier_receipts_title),
                stringResource(R.string.m3_supplier_receipts_subtitle)
            )
        }
        if (detail.recentReceipts.isEmpty()) {
            item(key = "receipts_empty") { SupplierSectionEmpty(stringResource(R.string.m3_supplier_receipts_empty)) }
        }
        items(detail.recentReceipts, key = { "receipt_" + it.id }) { SupplierReceiptRow(it) }

        if (uiState.canDelete) {
            item(key = "delete") {
                SupplierDeleteButton(onClick = { onEvent(SupplierDetailUiEvent.OnDeleteClick) })
            }
        }
    }
}

private inline fun Context.startSafely(intent: Intent, onFailure: () -> Unit) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        onFailure()
    }
}
