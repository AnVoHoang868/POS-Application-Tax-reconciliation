package com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.DialogMessage

private const val REASON_MAX = 500

/** Xác nhận thủ công đã nhận tiền chuyển khoản; ghi chú tùy chọn. Chỉ người có quyền mới thấy nút mở hộp này. */
@Composable
internal fun ConfirmPaymentDialog(
    isActing: Boolean,
    onConfirm: (note: String) -> Unit,
    onDismiss: () -> Unit
) {
    var note by remember { mutableStateOf("") }
    AppDialog(
        title = stringResource(R.string.pos_detail_confirm_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.common_confirm),
        dismissLabel = stringResource(R.string.common_cancel),
        loading = isActing,
        onConfirm = { onConfirm(note) }
    ) {
        Column {
            DialogMessage(stringResource(R.string.pos_detail_confirm_message))
            AppTextField(
                value = note,
                onValueChange = { note = it },
                label = stringResource(R.string.pos_detail_confirm_note),
                imeAction = ImeAction.Done,
                maxLength = REASON_MAX
            )
        }
    }
}

@Composable
internal fun CancelPaymentDialog(isActing: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AppDialog(
        title = stringResource(R.string.pos_detail_cancel_payment_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.pos_detail_cancel_payment),
        dismissLabel = stringResource(R.string.pos_dialog_keep),
        loading = isActing,
        destructive = true,
        onConfirm = onConfirm
    ) { DialogMessage(stringResource(R.string.pos_detail_cancel_payment_message)) }
}

/** Hủy cả hóa đơn đang chờ: lý do bắt buộc. */
@Composable
internal fun CancelPendingDialog(isActing: Boolean, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var reason by remember { mutableStateOf("") }
    AppDialog(
        title = stringResource(R.string.pos_detail_cancel_invoice_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.pos_detail_cancel_invoice),
        dismissLabel = stringResource(R.string.pos_dialog_keep),
        loading = isActing,
        confirmEnabled = reason.isNotBlank(),
        destructive = true,
        onConfirm = { onConfirm(reason) }
    ) {
        Column {
            DialogMessage(stringResource(R.string.pos_detail_cancel_invoice_message))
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
