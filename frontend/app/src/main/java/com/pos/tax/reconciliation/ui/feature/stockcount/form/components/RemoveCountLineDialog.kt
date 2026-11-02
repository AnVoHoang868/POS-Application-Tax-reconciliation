package com.pos.tax.reconciliation.ui.feature.stockcount.form.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.boldArgText

/** Xác nhận (nút đỏ) trước khi gỡ một dòng đã đếm khỏi phiếu. */
@Composable
internal fun RemoveCountLineDialog(
    productName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AppDialog(
        title = stringResource(R.string.stockcount_form_remove_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.stockcount_form_line_remove),
        dismissLabel = stringResource(R.string.stockcount_detail_keep),
        icon = Icons.Default.Delete,
        destructive = true,
        onConfirm = onConfirm
    ) {
        DialogMessage(boldArgText(R.string.stockcount_form_remove_message, productName))
    }
}
