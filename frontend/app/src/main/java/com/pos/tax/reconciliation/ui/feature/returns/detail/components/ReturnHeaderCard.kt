package com.pos.tax.reconciliation.ui.feature.returns.detail.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import com.pos.tax.reconciliation.ui.feature.returns.statusAccent
import com.pos.tax.reconciliation.ui.feature.returns.statusIcon
import com.pos.tax.reconciliation.ui.feature.returns.tone

/** Thẻ đầu phiếu: mã và trạng thái, khối tổng tiền hoàn nổi bật, rồi thông tin chung. */
@Composable
internal fun ReturnHeaderCard(order: ReturnOrder, modifier: Modifier = Modifier) {
    val summary = order.summary
    val accent = summary.status.statusAccent()
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(40.dp).background(accent.copy(alpha = 0.13f), CircleShape)
                ) {
                    Icon(summary.status.statusIcon(), contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                }
                Text(
                    text = summary.returnCode,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                AppStatusChip(stringResource(summary.status.labelRes()), summary.status.tone())
            }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.returns_detail_total),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = CurrencyFormatter.formatVnd(summary.totalRefundAmount),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
}
