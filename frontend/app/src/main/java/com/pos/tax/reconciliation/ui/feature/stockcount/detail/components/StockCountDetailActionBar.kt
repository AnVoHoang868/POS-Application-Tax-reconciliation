package com.pos.tax.reconciliation.ui.feature.stockcount.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.stockcount.detail.StockCountDetailUiState
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton

/**
 * Thanh nút đáy: Duyệt (người có quyền duyệt, phiếu nháp), Sửa và Hủy (phiếu nháp, người lập hoặc người duyệt).
 * Duyệt và hủy cần có mạng; không có nút nào thì không vẽ thanh.
 */
@Composable
internal fun StockCountDetailActionBar(
    state: StockCountDetailUiState,
    isOnline: Boolean,
    onApprove: () -> Unit,
    onCancel: () -> Unit,
    onEdit: () -> Unit
) {
    if (!state.hasActions) return
    val networkReady = isOnline && !state.isActing
    AppBottomActionBar {
        if (state.canApproveNow) {
            AppPrimaryButton(
                text = stringResource(R.string.stockcount_detail_approve),
                onClick = onApprove,
                enabled = networkReady
            )
        }
        if (state.canEdit || state.canCancel) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.canEdit) {
                    AppOutlinedButton(
                        text = stringResource(R.string.stockcount_detail_edit),
                        onClick = onEdit,
                        enabled = !state.isActing,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (state.canCancel) {
                    AppOutlinedButton(
                        text = stringResource(R.string.stockcount_detail_cancel),
                        onClick = onCancel,
                        enabled = networkReady,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
