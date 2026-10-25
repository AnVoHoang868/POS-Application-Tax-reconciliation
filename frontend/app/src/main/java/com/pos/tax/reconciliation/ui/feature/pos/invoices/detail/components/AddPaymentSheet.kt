package com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.pos.checkout.components.PaymentDraftCard
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.InvoiceDetailUiEvent
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.InvoiceDetailUiState
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.InvoiceDialog

/** Bảng thêm khoản thanh toán cho phần còn thiếu (ví dụ đổi từ chuyển khoản sang tiền mặt). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddPaymentSheet(
    state: InvoiceDetailUiState,
    dialog: InvoiceDialog.AddPayment,
    onEvent: (InvoiceDetailUiEvent) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = { onEvent(InvoiceDetailUiEvent.OnDialogDismiss) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.pos_detail_add_payment_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                text = stringResource(
                    R.string.pos_detail_add_payment_remaining,
                    CurrencyFormatter.formatVnd(state.invoice?.remainingAmount ?: 0L)
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val draft = dialog.draft
            if (dialog.isLoading || draft == null) {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            } else {
                PaymentDraftCard(
                    draft = draft,
                    methods = state.addPaymentMethods,
                    accounts = state.addPaymentAccounts(draft.method),
                    canRemove = false,
                    onMethodChange = { onEvent(InvoiceDetailUiEvent.OnAddMethodChanged(it)) },
                    onAccountChange = { onEvent(InvoiceDetailUiEvent.OnAddAccountChanged(it)) },
                    onAmountChange = { onEvent(InvoiceDetailUiEvent.OnAddAmountChanged(it)) },
                    onFillRemaining = { onEvent(InvoiceDetailUiEvent.OnAddFillRemaining) },
                    onTenderedChange = { onEvent(InvoiceDetailUiEvent.OnAddTenderedChanged(it)) },
                    onRemove = {},
                    fillAmount = null
                )
                AppPrimaryButton(
                    text = stringResource(R.string.pos_detail_add_payment_submit),
                    onClick = { onEvent(InvoiceDetailUiEvent.OnAddPaymentSubmit) },
                    enabled = state.canSubmitAddPayment(),
                    loading = state.isActing,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
