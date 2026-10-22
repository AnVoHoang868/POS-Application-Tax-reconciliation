package com.pos.tax.reconciliation.ui.feature.imports.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptLine
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.imports.components.ImportTag
import com.pos.tax.reconciliation.ui.feature.imports.components.formatImportDateOnly
import com.pos.tax.reconciliation.ui.feature.imports.components.formatImportQuantity
import com.pos.tax.reconciliation.ui.feature.products.components.ProductThumb

/** Một dòng hàng đã nhập: tên, số lượng × đơn giá, thành tiền và lô/hạn (nếu có). */
@Composable
internal fun ImportDetailLineRow(line: ImportReceiptLine, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp)
    ) {
        ProductThumb(line.imageUrl, line.productName, Modifier.size(44.dp), cornerRadius = 12.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = line.productName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(
                    R.string.m3i_line_qty_price,
                    formatImportQuantity(line.quantity),
                    CurrencyFormatter.formatVnd(line.unitPrice)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!line.batchCode.isNullOrBlank()) {
                val expiry = formatImportDateOnly(line.expiryDate)
                val batchText = stringResource(R.string.m3i_line_batch, line.batchCode)
                ImportTag(
                    text = if (expiry.isNotEmpty()) batchText + " · " + stringResource(R.string.m3i_line_expiry, expiry) else batchText,
                    tone = ChipTone.Info
                )
            }
        }
        Text(
            text = CurrencyFormatter.formatVnd(line.amount),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
