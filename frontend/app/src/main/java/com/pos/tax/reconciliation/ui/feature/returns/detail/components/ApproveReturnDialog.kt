package com.pos.tax.reconciliation.ui.feature.returns.detail.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog

/** Xác nhận duyệt: sau khi duyệt hệ thống ghi kho và chi quỹ ngay, không hoàn tác. */
@Composable
internal fun ApproveReturnDialog(loading: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AppDialog(
        title = stringResource(R.string.returns_detail_approve_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.returns_detail_approve),
        onConfirm = onConfirm,
        dismissLabel = stringResource(R.string.common_cancel),
        loading = loading
    ) {
        Text(stringResource(R.string.returns_detail_approve_message))
    }
}
