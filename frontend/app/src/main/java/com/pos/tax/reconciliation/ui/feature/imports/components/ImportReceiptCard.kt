package com.pos.tax.reconciliation.ui.feature.imports.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceipt
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter

/** Thẻ phiếu nhập trong danh sách: mã phiếu, nhà cung cấp, thời gian, trạng thái thanh toán và tổng tiền. */
@Composable
fun ImportReceiptCard(
    receipt: ImportReceipt,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val cancelled = receipt.isCancelled
    val ink = if (cancelled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        if (cancelled) MaterialTheme.colorScheme.surfaceVariant
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        RoundedCornerShape(14.dp)
                    )
            ) {
                Icon(
                    Icons.Default.LocalShipping,
                    contentDescription = null,
                    tint = if (cancelled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = receipt.receiptCode,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ink,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = CurrencyFormatter.formatVnd(receipt.totalAmount),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ink,
                        textDecoration = if (cancelled) TextDecoration.LineThrough else null,
                        maxLines = 1
                    )
                }
                Text(
                    text = receipt.supplier.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = IsoDate.formatDateTime(receipt.importTime ?: receipt.createdAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    ReceiptStatusChip(receipt)
                }
                if (receipt.hasOutstandingDebt) {
                    Text(
                        text = stringResource(R.string.m3i_debt_amount, CurrencyFormatter.formatVnd(receipt.debtRemainAmount)),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = com.pos.tax.reconciliation.ui.theme.SemanticWarning
                    )
                }
            }
        }
    }
}

/** Chip trạng thái phiếu: Đã hủy / Còn nợ / Đã trả đủ. Dùng chung danh sách và chi tiết. */
@Composable
fun ReceiptStatusChip(receipt: ImportReceipt, modifier: Modifier = Modifier) {
    when {
        receipt.isCancelled -> AppStatusChip(stringResource(R.string.m3i_status_cancelled), ChipTone.Error, modifier)
        receipt.hasOutstandingDebt && receipt.isDebtPartial ->
            AppStatusChip(stringResource(R.string.m3_debt_status_partial), ChipTone.Info, modifier)
        receipt.hasOutstandingDebt -> AppStatusChip(stringResource(R.string.m3i_status_debt), ChipTone.Warning, modifier)
        else -> AppStatusChip(stringResource(R.string.m3i_status_paid), ChipTone.Success, modifier)
    }
}
