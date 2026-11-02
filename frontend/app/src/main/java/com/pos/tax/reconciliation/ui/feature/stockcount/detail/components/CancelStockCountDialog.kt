package com.pos.tax.reconciliation.ui.feature.stockcount.detail.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.DialogMessage

private const val REASON_MAX_LENGTH = 500

/** Hủy phiếu nháp: hộp thoại đỏ, lý do không bắt buộc. */
@Composable
internal fun CancelStockCountDialog(
    isActing: Boolean,
    onConfirm: (reason: String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by rememberSaveable { mutableStateOf("") }
    AppDialog(
        title = stringResource(R.string.stockcount_detail_cancel_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.stockcount_detail_cancel),
        dismissLabel = stringResource(R.string.stockcount_detail_keep),
        loading = isActing,
        destructive = true,
        onConfirm = { onConfirm(reason) }
    ) {
        DialogMessage(stringResource(R.string.stockcount_detail_cancel_message))
        AppTextField(
            value = reason,
            onValueChange = { reason = it },
            label = stringResource(R.string.stockcount_detail_cancel_reason_label),
            imeAction = ImeAction.Done,
            maxLength = REASON_MAX_LENGTH
        )
    }
}
