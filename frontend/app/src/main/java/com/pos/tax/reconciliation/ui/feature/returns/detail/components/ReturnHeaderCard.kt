package com.pos.tax.reconciliation.ui.feature.returns.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.returns.ReturnOrder
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.returns.labelRes
import com.pos.tax.reconciliation.ui.feature.returns.tone

/** Thẻ đầu phiếu: mã, trạng thái, tổng tiền hoàn và thông tin chung. */
@Composable
internal fun ReturnHeaderCard(order: ReturnOrder, modifier: Modifier = Modifier) {
    val summary = order.summary
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = summary.returnCode,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                AppStatusChip(stringResource(summary.status.labelRes()), summary.status.tone())
            }
            Text(
                text = stringResource(R.string.returns_detail_total),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = CurrencyFormatter.formatVnd(summary.totalRefundAmount),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            ReturnInfoRow(stringResource(R.string.returns_detail_invoice), summary.invoiceCode)
            ReturnInfoRow(stringResource(R.string.returns_detail_method), stringResource(summary.refundMethod.labelRes()))
            ReturnInfoRow(stringResource(R.string.returns_detail_account), order.accountName)
            summary.createdByName?.takeIf { it.isNotBlank() }?.let {
                ReturnInfoRow(stringResource(R.string.returns_detail_created_by), it)
            }
            IsoDate.formatDateTime(summary.returnTime).takeIf { it.isNotBlank() }?.let {
                ReturnInfoRow(stringResource(R.string.returns_detail_time), it)
            }
            summary.reason?.takeIf { it.isNotBlank() }?.let {
                ReturnInfoRow(stringResource(R.string.returns_detail_reason), it)
            }
        }
    }
}
