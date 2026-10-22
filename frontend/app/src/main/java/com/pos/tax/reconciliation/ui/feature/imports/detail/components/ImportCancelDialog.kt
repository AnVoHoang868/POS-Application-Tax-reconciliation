package com.pos.tax.reconciliation.ui.feature.imports.detail.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Description
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.boldArgText
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_CANCEL_REASON_MAX_LENGTH

/** Hộp thoại xác nhận hủy phiếu: bắt buộc nhập lý do (UIRule: hành động nguy hiểm phải xác nhận). */
@Composable
internal fun ImportCancelDialog(
    receiptCode: String,
    reason: String,
    loading: Boolean,
    confirmEnabled: Boolean,
    onReasonChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AppDialog(
        title = stringResource(R.string.m3i_cancel_title, receiptCode),
        icon = Icons.Default.Cancel,
        destructive = true,
        centered = true,
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.m3i_cancel_confirm),
        dismissLabel = stringResource(R.string.m3i_cancel_keep),
        onConfirm = onConfirm,
        loading = loading,
        confirmEnabled = confirmEnabled
    ) {
        DialogMessage(stringResource(R.string.m3i_cancel_message), centered = true)
        AppTextField(
            value = reason,
            onValueChange = onReasonChange,
            label = stringResource(R.string.m3i_cancel_reason_label),
            placeholder = stringResource(R.string.m3i_cancel_reason_hint),
            leadingIcon = Icons.Default.Description,
            maxLength = IMPORT_CANCEL_REASON_MAX_LENGTH,
            singleLine = false,
            capitalization = KeyboardCapitalization.Sentences,
            enabled = !loading
        )
    }
}
