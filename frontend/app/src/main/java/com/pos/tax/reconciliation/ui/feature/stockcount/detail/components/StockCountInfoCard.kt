package com.pos.tax.reconciliation.ui.feature.stockcount.detail.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment
import com.pos.tax.reconciliation.ui.feature.stockcount.labelRes
import com.pos.tax.reconciliation.ui.feature.stockcount.tone
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppStatusChip

/** Thông tin chung của phiếu: mã, loại, trạng thái, người lập, thời gian, lý do. Dòng nào không có dữ liệu thì ẩn. */
@Composable
internal fun StockCountInfoCard(adjustment: StockAdjustment, modifier: Modifier = Modifier) {
    val summary = adjustment.summary
    AppSectionCard(
        title = stringResource(R.string.stockcount_detail_info_title),
        icon = Icons.Default.Description,
        modifier = modifier
    ) {
        StockCountInfoRow(stringResource(R.string.stockcount_detail_code), value = summary.adjustmentCode)
        StockCountInfoRow(stringResource(R.string.stockcount_detail_type), value = stringResource(summary.adjustmentType.labelRes()))
        StockCountInfoRow(
            label = stringResource(R.string.stockcount_detail_status),
            trailing = { AppStatusChip(stringResource(summary.status.labelRes()), summary.status.tone()) }
        )
        summary.createdByName?.takeIf { it.isNotBlank() }?.let {
            StockCountInfoRow(stringResource(R.string.stockcount_detail_creator), value = it)
        }
        IsoDate.formatDateTime(summary.adjustmentTime).takeIf { it.isNotBlank() }?.let {
            StockCountInfoRow(stringResource(R.string.stockcount_detail_time), value = it)
        }
        IsoDate.formatDateTime(summary.approvedAt).takeIf { it.isNotBlank() }?.let {
            StockCountInfoRow(stringResource(R.string.stockcount_detail_approved_at), value = it)
        }
        IsoDate.formatDateTime(adjustment.cancelledAt).takeIf { it.isNotBlank() }?.let {
            StockCountInfoRow(stringResource(R.string.stockcount_detail_cancelled_at), value = it)
        }
        summary.reason?.takeIf { it.isNotBlank() }?.let {
            StockCountInfoRow(stringResource(R.string.stockcount_detail_reason), value = it)
        }
        adjustment.cancelReason?.takeIf { it.isNotBlank() }?.let {
            StockCountInfoRow(stringResource(R.string.stockcount_detail_cancel_reason), value = it)
        }
    }
}
