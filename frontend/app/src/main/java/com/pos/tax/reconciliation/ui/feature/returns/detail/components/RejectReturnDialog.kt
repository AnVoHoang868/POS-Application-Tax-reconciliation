package com.pos.tax.reconciliation.ui.feature.returns.detail.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppTextField

/** Từ chối phiếu: bắt buộc nhập lý do; nút xác nhận màu đỏ và bị khóa khi chưa có lý do. */
@Composable
internal fun RejectReturnDialog(
    reason: String,
    loading: Boolean,
    onReasonChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AppDialog(
        title = stringResource(R.string.returns_detail_reject_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.returns_detail_reject),
        onConfirm = onConfirm,
        dismissLabel = stringResource(R.string.returns_detail_keep),
        loading = loading,
        confirmEnabled = reason.isNotBlank(),
        destructive = true
    ) {
        Text(stringResource(R.string.returns_detail_reject_message))
        AppTextField(
            value = reason,
            onValueChange = onReasonChange,
            label = stringResource(R.string.returns_detail_reject_reason_label),
            maxLength = 200,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
