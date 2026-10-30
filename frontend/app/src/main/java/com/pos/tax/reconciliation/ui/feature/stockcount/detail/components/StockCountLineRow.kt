package com.pos.tax.reconciliation.ui.feature.stockcount.detail.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import com.pos.tax.reconciliation.core.util.toDisplayString
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentLine
import com.pos.tax.reconciliation.ui.feature.stockcount.components.DiffChip

/**
 * Một dòng đã đếm, dạng bảng gọn: tên, mã, lô rồi hàng "Đã đếm | Tồn hệ thống | Chênh lệch".
 * Chỉ người duyệt ([showDiff]) thấy tồn hệ thống và chênh lệch; người khác chỉ thấy số đã đếm.
 */
@Composable
internal fun StockCountLineRow(
    line: AdjustmentLine,
    showDiff: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                LineMetric(
                    label = stringResource(R.string.stockcount_detail_counted),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = line.actualQuantity.toDisplayString(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (showDiff) {
                    line.systemQuantity?.let {
                        LineMetric(
                            label = stringResource(R.string.stockcount_detail_system),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = it.toDisplayString(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    line.diffQuantity?.let { diff ->
                        LineMetric(
                            label = stringResource(R.string.stockcount_detail_diff),
                            modifier = Modifier.weight(1.3f)
                        ) { DiffChip(diff) }
                    }
                }
            }
        }
    }
}

/** Một ô số liệu: nhãn nhỏ phía trên, giá trị bên dưới. */
@Composable
private fun LineMetric(
    label: String,
    modifier: Modifier = Modifier,
    value: @Composable () -> Unit
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        value()
    }
}
