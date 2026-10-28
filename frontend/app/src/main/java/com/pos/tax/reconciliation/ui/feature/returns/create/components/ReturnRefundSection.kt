package com.pos.tax.reconciliation.ui.feature.returns.create.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.pos.PaymentOption
import com.pos.tax.reconciliation.domain.model.returns.RefundMethod
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.returns.labelRes

/** Khối hoàn tiền: hình thức, tài khoản chi và lý do chung của phiếu. */
@Composable
internal fun ReturnRefundSection(
    method: RefundMethod,
    accounts: List<PaymentOption>,
    accountId: String?,
    reason: String,
    onMethodSelect: (RefundMethod) -> Unit,
    onAccountSelect: (String) -> Unit,
    onReasonChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = RefundMethod.entries.map { it to stringResource(it.labelRes()) }
    AppSectionCard(
        title = stringResource(R.string.returns_create_refund_title),
        icon = Icons.Default.Payments,
        modifier = modifier
    ) {
        Text(
            text = stringResource(R.string.returns_create_method_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AppSegmentedControl(options = options, selected = method, onSelect = onMethodSelect)
        if (method == RefundMethod.BANK_TRANSFER) {
            Text(
                text = stringResource(R.string.returns_create_method_bank_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ReturnAccountPicker(accounts = accounts, selectedId = accountId, onSelect = onAccountSelect)
        AppTextField(
            value = reason,
            onValueChange = onReasonChange,
            label = stringResource(R.string.returns_create_reason_label),
            maxLength = 200,
            imeAction = ImeAction.Done,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
