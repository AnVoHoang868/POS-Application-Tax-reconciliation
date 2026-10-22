package com.pos.tax.reconciliation.ui.feature.imports.form.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.imports.components.formatImportDateOnly
import com.pos.tax.reconciliation.ui.feature.imports.components.formatImportQuantity
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportFormLine
import com.pos.tax.reconciliation.ui.feature.products.components.ProductThumb

/** Một dòng hàng trong phiếu đang soạn: tên, số lượng × giá, thành tiền, lô/hạn; nút sửa 48dp. */
@Composable
internal fun ImportLineCard(
    line: ImportFormLine,
    enabled: Boolean,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = if (error != null) BorderStroke(1.5.dp, MaterialTheme.colorScheme.error)
        else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)
        ) {
            ProductThumb(line.imageUrl, line.productName, Modifier.size(52.dp), cornerRadius = 12.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    line.productName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    stringResource(
                        R.string.m3i_line_qty_price,
                        formatImportQuantity(line.quantity),
                        CurrencyFormatter.formatVnd(line.unitPrice)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    CurrencyFormatter.formatVnd(line.amount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (error != null) {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (line.trackExpiry && !line.batchCode.isNullOrBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppStatusChip(stringResource(R.string.m3i_line_batch, line.batchCode), ChipTone.Neutral)
                        AppStatusChip(
                            stringResource(R.string.m3i_line_expiry, formatImportDateOnly(line.expiryDate)),
                            ChipTone.Info
                        )
                    }
                }
            }
            IconButton(onClick = onEdit, enabled = enabled) {
                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.m3i_line_edit_desc, line.productName))
            }
        }
    }
}
