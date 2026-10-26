package com.pos.tax.reconciliation.ui.feature.stockcount.detail.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.DialogMessage

/** Xác nhận duyệt: nêu rõ duyệt chỉ ghi bút toán chênh lệch tại thời điểm đếm, không ghi đè tồn kho. */
@Composable
internal fun ApproveStockCountDialog(
    isActing: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AppDialog(
        title = stringResource(R.string.stockcount_detail_approve_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.stockcount_detail_approve),
        dismissLabel = stringResource(R.string.stockcount_detail_keep),
        loading = isActing,
        onConfirm = onConfirm
    ) {
        DialogMessage(stringResource(R.string.stockcount_detail_approve_message))
    }
}
