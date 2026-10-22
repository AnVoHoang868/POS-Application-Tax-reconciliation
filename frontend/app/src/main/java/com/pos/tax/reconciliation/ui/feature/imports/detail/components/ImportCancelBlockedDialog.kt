package com.pos.tax.reconciliation.ui.feature.imports.detail.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.feature.imports.components.ImportNoticeBox
import com.pos.tax.reconciliation.ui.feature.imports.components.ImportNoticeTone
import com.pos.tax.reconciliation.ui.feature.imports.detail.ImportCancelBlock

/** Giải thích vì sao chưa hủy được phiếu (đã trả nợ, hàng đã bán, tài khoản đã đóng...). */
@Composable
internal fun ImportCancelBlockedDialog(block: ImportCancelBlock, onDismiss: () -> Unit) {
    AppDialog(
        title = stringResource(R.string.m3i_block_title),
        centered = true,
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.m3i_block_ok),
        onConfirm = onDismiss
    ) {
        ImportNoticeBox(stringResource(block.messageRes), ImportNoticeTone.Info)
    }
}
