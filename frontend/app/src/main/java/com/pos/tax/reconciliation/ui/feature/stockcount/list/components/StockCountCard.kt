package com.pos.tax.reconciliation.ui.feature.stockcount.list.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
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
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentSummary
import com.pos.tax.reconciliation.ui.feature.stockcount.labelRes
import com.pos.tax.reconciliation.ui.feature.stockcount.tone
import com.pos.tax.reconciliation.ui.common.AppStatusChip

/** Thẻ một phiếu kiểm kê. [emphasize]: phiếu nháp đang chờ người có quyền duyệt, viền nổi bật. */
@Composable
internal fun StockCountCard(
    summary: AdjustmentSummary,
    emphasize: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        border = if (emphasize) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = summary.adjustmentCode,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                AppStatusChip(stringResource(summary.status.labelRes()), summary.status.tone())
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(summary.adjustmentType.labelRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(R.string.stockcount_card_lines, summary.lineCount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            val creator = summary.createdByName?.takeIf { it.isNotBlank() }
                ?.let { stringResource(R.string.stockcount_card_by, it) }
            Text(
                text = listOfNotNull(
                    IsoDate.formatDateTime(summary.adjustmentTime).takeIf { it.isNotBlank() },
                    creator
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (emphasize) {
                Text(
                    text = stringResource(R.string.stockcount_card_awaiting),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
