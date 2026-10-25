package com.pos.tax.reconciliation.ui.feature.pos.cart.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppTextField

private const val MONEY_DIGITS = 12
private const val REASON_MAX = 200

/** Giảm giá thủ công: số tiền và lý do bắt buộc (cần quyền `discount.manual`). */
@Composable
internal fun ManualDiscountDialog(
    initialAmount: Long?,
    initialReason: String?,
    onSet: (Long, String) -> Unit,
    onDismiss: () -> Unit
) {
    var amountText by remember { mutableStateOf(initialAmount?.toString().orEmpty()) }
    var reason by remember { mutableStateOf(initialReason.orEmpty()) }
    val amount = amountText.toLongOrNull() ?: 0L
    AppDialog(
        title = stringResource(R.string.pos_manual_discount_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.common_confirm),
        dismissLabel = stringResource(R.string.common_cancel),
        confirmEnabled = amount > 0 && reason.isNotBlank(),
        onConfirm = { onSet(amount, reason) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppTextField(
                value = amountText,
                onValueChange = { amountText = it.filter { c -> c.isDigit() }.trimStart('0') },
                label = stringResource(R.string.pos_manual_discount_amount),
                keyboardType = KeyboardType.Number,
                maxLength = MONEY_DIGITS,
                suffixText = stringResource(R.string.pos_currency_suffix),
                thousandsSeparator = true
            )
            AppTextField(
                value = reason,
                onValueChange = { reason = it },
                label = stringResource(R.string.pos_reason_label),
                imeAction = ImeAction.Done,
                maxLength = REASON_MAX
            )
        }
    }
}

@Composable
internal fun ConfirmClearDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AppDialog(
        title = stringResource(R.string.pos_clear_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.pos_clear_confirm),
        dismissLabel = stringResource(R.string.common_cancel),
        destructive = true,
        onConfirm = onConfirm
    ) {
        Text(stringResource(R.string.pos_clear_message), style = MaterialTheme.typography.bodyMedium)
    }
}
