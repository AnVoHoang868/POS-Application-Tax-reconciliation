package com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportSummary
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.feature.reconciliation.components.ReconResultChip
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Preview (dry run, nothing written) or result (written) of an import: new, duplicate and invalid rows, the invalid rows
 * themselves (first 100 from the server), and the number of lines per reconciliation result.
 */
@Composable
fun ImportSummaryCard(summary: ImportSummary, written: Boolean, modifier: Modifier = Modifier) {
    AppSurfaceCard(modifier = modifier.fillMaxWidth().testTag(if (written) "recon_import_result" else "recon_import_preview")) {
        Column(Modifier.padding(PosSpacing.l), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Text(
                stringResource(if (written) R.string.m10_rec_result_title else R.string.m10_rec_preview_title),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
            )
            Text(stringResource(R.string.m10_rec_preview_new, summary.newRows), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.m10_rec_preview_duplicate, summary.duplicateRows), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.m10_rec_preview_invalid, summary.invalidCount),
                style = MaterialTheme.typography.bodyMedium,
                color = if (summary.invalidCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            Text(
                stringResource(R.string.m10_rec_preview_total, summary.totalRows, summary.creditRows, summary.debitRows),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            summary.statementEndBalance?.let {
                Text(stringResource(R.string.m10_rec_preview_end_balance, MoneyInput.format(it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!written && summary.newRows == 0) {
                Text(stringResource(R.string.m10_rec_preview_nothing_new), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            InvalidRows(summary)
            ResultCounts(summary, written)
        }
    }
}

@Composable
private fun InvalidRows(summary: ImportSummary) {
    if (summary.invalidRows.isEmpty()) return
    Text(stringResource(R.string.m10_rec_preview_invalid_list), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(
        verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
        modifier = Modifier.fillMaxWidth().heightIn(max = PosSize.reconInvalidListMax).verticalScroll(rememberScrollState()).testTag("recon_invalid_rows")
    ) {
        summary.invalidRows.forEach {
            Text(stringResource(R.string.m10_rec_preview_invalid_row, it.row, it.reason), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ResultCounts(summary: ImportSummary, written: Boolean) {
    val r = summary.results
    if (r.total == 0) return
    Text(
        stringResource(if (written) R.string.m10_rec_preview_actual else R.string.m10_rec_preview_expected),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    CountLine(ReconResult.MATCHED, r.matched)
    CountLine(ReconResult.MANUAL_CONFIRMED, r.manualConfirmed)
    CountLine(ReconResult.UNDERPAID, r.underpaid)
    CountLine(ReconResult.OVERPAID, r.overpaid)
    CountLine(ReconResult.UNMATCHED, r.unmatched)
}

@Composable
private fun CountLine(result: ReconResult, count: Int) {
    if (count == 0) return
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
        ReconResultChip(result)
        Text(count.toString(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}
