package com.pos.tax.reconciliation.ui.feature.returns.detail.components

import androidx.compose.foundation.BorderStroke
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
import com.pos.tax.reconciliation.core.util.toDisplayString
import com.pos.tax.reconciliation.domain.model.pos.InvoiceLineType
import com.pos.tax.reconciliation.domain.model.returns.ReturnLine
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter

/** Một dòng hàng đã trả: số lượng, giá hoàn, thành tiền và nơi hàng đi (nhập kho hay ghi hủy). Thành phần combo thụt vào. */
@Composable
internal fun ReturnDetailLineCard(line: ReturnLine, modifier: Modifier = Modifier) {
    val isChild = line.lineType == InvoiceLineType.COMBO_CHILD
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().padding(start = if (isChild) 16.dp else 0.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = line.productName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (!isChild) {
                    Text(
                        text = CurrencyFormatter.formatVnd(line.amount),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Text(
                text = line.sku,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(
                    R.string.returns_detail_line_qty,
                    line.quantity.toDisplayString(),
                    CurrencyFormatter.formatVnd(line.refundPrice)
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            line.serial?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = stringResource(R.string.returns_create_line_serial, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!isChild) {
                if (line.restock) {
                    AppStatusChip(stringResource(R.string.returns_detail_line_restock), ChipTone.Success)
                } else {
                    AppStatusChip(stringResource(R.string.returns_detail_line_writeoff), ChipTone.Warning)
                }
            }
            line.reason?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
