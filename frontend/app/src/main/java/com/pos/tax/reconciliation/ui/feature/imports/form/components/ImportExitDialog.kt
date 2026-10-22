package com.pos.tax.reconciliation.ui.feature.imports.form.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.DialogMessage

/** Hỏi lại khi thoát giữa chừng lúc lập phiếu để khỏi mất nội dung đã nhập do chạm nhầm nút quay lại. */
@Composable
internal fun ImportExitDialog(onConfirmExit: () -> Unit, onStay: () -> Unit) {
    AppDialog(
        title = stringResource(R.string.m3i_exit_title),
        destructive = true,
        centered = true,
        onDismiss = onStay,
        confirmLabel = stringResource(R.string.m3i_exit_confirm),
        dismissLabel = stringResource(R.string.m3i_exit_stay),
        onConfirm = onConfirmExit
    ) {
        DialogMessage(stringResource(R.string.m3i_exit_message), centered = true)
    }
}
