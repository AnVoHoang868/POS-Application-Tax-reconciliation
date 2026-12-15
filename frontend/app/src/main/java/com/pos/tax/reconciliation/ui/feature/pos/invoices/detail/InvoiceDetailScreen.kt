package com.pos.tax.reconciliation.ui.feature.pos.invoices.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.share.ReceiptFormat
import com.pos.tax.reconciliation.domain.model.pos.Invoice
import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.components.AddPaymentSheet
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.components.CancelPaymentDialog
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.components.CancelPendingDialog
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.components.ConfirmPaymentDialog
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.components.InvoiceHeaderCard
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.components.LinesBlock
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.components.PaymentsBlock
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.components.PendingTransferCard

/**
 * Chi tiết hóa đơn; hóa đơn chờ chuyển khoản hiện QR và tự cập nhật khi tiền về. Ở chế độ chỉ xem (mở từ báo cáo)
 * không có thanh nút và không có thẻ chuyển khoản chờ: màn chỉ để đối chiếu số liệu.
 */
@Composable
fun InvoiceDetailScreen(
    onNavigateBack: () -> Unit,
    /** Lập phiếu trả cho hóa đơn đã hoàn tất: (id, mã hóa đơn). */
    onReturnInvoice: (String, String) -> Unit = { _, _ -> },
    viewModel: InvoiceDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.onEvent(InvoiceDetailUiEvent.OnScreenStarted) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onEvent(InvoiceDetailUiEvent.OnScreenStopped) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is InvoiceDetailUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(effect.message)
                }
                is InvoiceDetailUiEffect.ShowMessageRes -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.resId, *effect.args.toTypedArray()))
                }
                is InvoiceDetailUiEffect.ShareReceipt -> context.startActivity(effect.chooser)
            }
        }
    }

    val invoice = uiState.invoice
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(title = stringResource(R.string.pos_detail_title), onBack = onNavigateBack)
            }
        },
        bottomBar = { if (invoice != null && !uiState.readOnly) ActionBar(invoice, uiState, viewModel::onEvent, onReturnInvoice) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when {
                invoice == null && uiState.isLoading -> LoadingState()
                invoice == null -> ErrorState(
                    message = uiState.loadError ?: "",
                    retryLabel = stringResource(R.string.pos_retry),
                    onRetry = { viewModel.onEvent(InvoiceDetailUiEvent.OnRefresh) }
                )
                else -> DetailBody(invoice, uiState, viewModel::onEvent)
            }
        }
    }
    DetailDialogs(uiState, viewModel::onEvent)
}

@Composable
private fun DetailBody(invoice: Invoice, state: InvoiceDetailUiState, onEvent: (InvoiceDetailUiEvent) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        InvoiceHeaderCard(invoice)
        if (!state.readOnly) invoice.pendingTransfers.forEach { payment ->
            PendingTransferCard(
                payment = payment,
                canConfirmManual = state.canConfirmManual,
                enabled = !state.isActing,
                onConfirm = { onEvent(InvoiceDetailUiEvent.OnConfirmPaymentClick(payment.id)) },
                onCancel = { onEvent(InvoiceDetailUiEvent.OnCancelPaymentClick(payment.id)) }
            )
        }
        PaymentsBlock(invoice)
        LinesBlock(invoice)
    }
}

@Composable
private fun ActionBar(
    invoice: Invoice,
    state: InvoiceDetailUiState,
    onEvent: (InvoiceDetailUiEvent) -> Unit,
    onReturnInvoice: (String, String) -> Unit
) {
    when (invoice.status) {
        InvoiceStatus.PENDING_PAYMENT -> AppBottomActionBar {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppOutlinedButton(
                    text = stringResource(R.string.pos_detail_cancel_invoice),
                    onClick = { onEvent(InvoiceDetailUiEvent.OnCancelPendingClick) },
                    enabled = !state.isActing,
                    modifier = Modifier.weight(1f)
                )
                if (invoice.remainingAmount > 0) {
                    AppPrimaryButton(
                        text = stringResource(R.string.pos_detail_add_payment),
                        onClick = { onEvent(InvoiceDetailUiEvent.OnAddPaymentClick) },
                        enabled = !state.isActing,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        InvoiceStatus.COMPLETED -> AppBottomActionBar {
            AppOutlinedButton(
                text = stringResource(R.string.returns_invoice_action),
                onClick = { onReturnInvoice(invoice.id, invoice.summary.code) },
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppOutlinedButton(
                    text = stringResource(R.string.pos_detail_share_pdf),
                    onClick = { onEvent(InvoiceDetailUiEvent.OnShareReceipt(ReceiptFormat.PDF)) },
                    enabled = !state.isPreparingReceipt,
                    modifier = Modifier.weight(1f)
                )
                AppPrimaryButton(
                    text = stringResource(R.string.pos_detail_share_image),
                    onClick = { onEvent(InvoiceDetailUiEvent.OnShareReceipt(ReceiptFormat.IMAGE)) },
                    loading = state.isPreparingReceipt,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        InvoiceStatus.CANCELLED -> Unit
    }
}

@Composable
private fun DetailDialogs(state: InvoiceDetailUiState, onEvent: (InvoiceDetailUiEvent) -> Unit) {
    val dismiss = { onEvent(InvoiceDetailUiEvent.OnDialogDismiss) }
    when (val dialog = state.dialog) {
        InvoiceDialog.None -> Unit
        is InvoiceDialog.ConfirmPayment -> ConfirmPaymentDialog(
            isActing = state.isActing,
            onConfirm = { onEvent(InvoiceDetailUiEvent.OnConfirmPayment(dialog.paymentId, it)) },
            onDismiss = dismiss
        )
        is InvoiceDialog.CancelPayment -> CancelPaymentDialog(
            isActing = state.isActing,
            onConfirm = { onEvent(InvoiceDetailUiEvent.OnCancelPayment(dialog.paymentId)) },
            onDismiss = dismiss
        )
        InvoiceDialog.CancelPending -> CancelPendingDialog(
            isActing = state.isActing,
            onConfirm = { onEvent(InvoiceDetailUiEvent.OnCancelPending(it)) },
            onDismiss = dismiss
        )
        is InvoiceDialog.AddPayment -> AddPaymentSheet(state, dialog, onEvent)
    }
}
