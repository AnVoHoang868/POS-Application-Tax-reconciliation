package com.pos.tax.reconciliation.ui.feature.stockcount.detail.components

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.feature.stockcount.components.AdjustmentIconTile
import com.pos.tax.reconciliation.ui.feature.stockcount.icon
import com.pos.tax.reconciliation.ui.feature.stockcount.labelRes
import com.pos.tax.reconciliation.ui.feature.stockcount.tone

/** Đầu chi tiết phiếu: biểu tượng loại, mã phiếu, loại, số dòng và nhãn trạng thái. */
@Composable
internal fun StockCountSummaryHeader(adjustment: StockAdjustment, modifier: Modifier = Modifier) {
    val summary = adjustment.summary
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            AdjustmentIconTile(summary.adjustmentType.icon())
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = summary.adjustmentCode,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(summary.adjustmentType.labelRes()) + " · " +
                        stringResource(R.string.stockcount_card_lines, adjustment.lines.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AppStatusChip(stringResource(summary.status.labelRes()), summary.status.tone())
        }
    }
}
