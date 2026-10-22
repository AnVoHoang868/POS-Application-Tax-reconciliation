package com.pos.tax.reconciliation.ui.feature.imports.form.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.boldArgText

/** Xác nhận xóa một dòng hàng khỏi phiếu đang soạn (UIRule: không xóa ngay khi chạm). */
@Composable
internal fun ImportRemoveLineDialog(productName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AppDialog(
        title = stringResource(R.string.m3i_remove_title),
        icon = Icons.Default.Delete,
        destructive = true,
        centered = true,
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.m1_btn_delete),
        dismissLabel = stringResource(R.string.m1_btn_cancel),
        onConfirm = onConfirm
    ) {
        DialogMessage(boldArgText(R.string.m3i_remove_message, productName), centered = true)
    }
}
