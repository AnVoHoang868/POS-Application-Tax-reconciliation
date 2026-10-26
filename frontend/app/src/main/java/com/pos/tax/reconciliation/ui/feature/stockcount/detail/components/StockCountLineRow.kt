package com.pos.tax.reconciliation.ui.feature.stockcount.detail.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.toDisplayString
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentLine
import com.pos.tax.reconciliation.ui.feature.stockcount.components.DiffChip

/**
 * Một dòng đã đếm. [showDiff] = true (người duyệt): thêm tồn hệ thống lúc đếm và chênh lệch có dấu + nhãn.
 * Người không duyệt chỉ thấy số đã đếm.
 */
@Composable
internal fun StockCountLineRow(
    line: AdjustmentLine,
    showDiff: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = line.productName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val batch = line.batchCode?.takeIf { it.isNotBlank() }
                ?.let { stringResource(R.string.stockcount_form_line_batch, it) }
            val subtitle = listOfNotNull(line.sku.takeIf { it.isNotBlank() }, batch).joinToString(" · ")
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StockCountInfoRow(
                label = stringResource(R.string.stockcount_detail_counted),
                value = line.actualQuantity.toDisplayString()
            )
            if (showDiff) {
                line.systemQuantity?.let {
                    StockCountInfoRow(
                        label = stringResource(R.string.stockcount_detail_system),
                        value = it.toDisplayString()
                    )
                }
                line.diffQuantity?.let { diff ->
                    StockCountInfoRow(
                        label = stringResource(R.string.stockcount_detail_diff),
                        trailing = { DiffChip(diff) }
                    )
                }
            }
        }
    }
}
