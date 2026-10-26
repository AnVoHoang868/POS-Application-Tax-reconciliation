package com.pos.tax.reconciliation.ui.feature.stockcount.form.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.DialogMessage

/** Hỏi trước khi thoát form đang nhập dở (nút bỏ thay đổi màu đỏ). */
@Composable
internal fun DiscardChangesDialog(
    onDiscard: () -> Unit,
    onKeepEditing: () -> Unit
) {
    AppDialog(
        title = stringResource(R.string.stockcount_form_discard_title),
        onDismiss = onKeepEditing,
        confirmLabel = stringResource(R.string.stockcount_form_discard_confirm),
        dismissLabel = stringResource(R.string.stockcount_form_discard_keep),
        destructive = true,
        onConfirm = onDiscard
    ) {
        DialogMessage(stringResource(R.string.stockcount_form_discard_message))
    }
}
