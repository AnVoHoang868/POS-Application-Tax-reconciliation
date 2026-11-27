package com.pos.tax.reconciliation.ui.feature.overview.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.ProfitLoss
import com.pos.tax.reconciliation.ui.feature.overview.ProfitVerdict
import com.pos.tax.reconciliation.ui.feature.overview.isEmptyPeriod
import com.pos.tax.reconciliation.ui.feature.overview.components.charts.OverviewWaterfall
import com.pos.tax.reconciliation.ui.feature.overview.profitVerdict
import com.pos.tax.reconciliation.ui.feature.overview.waterfall
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import com.pos.tax.reconciliation.ui.theme.successContent

/** Profit card: a plain "Đang lãi / Đang lỗ" line (arrow and words, not just color) over the waterfall to net profit. */
@Composable
fun OverviewProfitCard(profit: ReportSection<ProfitLoss>, onRetry: () -> Unit, onDetail: () -> Unit, modifier: Modifier = Modifier) {
    OverviewCard(stringResource(R.string.ov_profit_title), tag = "ov_profit", onDetail = onDetail, modifier = modifier) {
        OverviewSectionBody(profit, onRetry) { report ->
            if (report.isEmptyPeriod()) {
                Text(
                    stringResource(R.string.ov_empty_period), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("ov_profit_empty")
                )
            } else {
                ProfitVerdictLine(report.netProfit)
            }
            OverviewWaterfall(waterfall(report))
        }
    }
}

@Composable
private fun ProfitVerdictLine(netProfit: Long) {
    val verdict = profitVerdict(netProfit)
    val (icon, color, text) = when (verdict) {
        ProfitVerdict.Profit -> Triple(Icons.Default.ArrowUpward, successContent(), stringResource(R.string.ov_profit_gain, money(netProfit)))
        ProfitVerdict.Loss -> Triple(Icons.Default.ArrowDownward, MaterialTheme.colorScheme.error, stringResource(R.string.ov_profit_loss, money(-netProfit)))
        ProfitVerdict.Even -> Triple(Icons.Default.Remove, MaterialTheme.colorScheme.onSurfaceVariant, stringResource(R.string.ov_profit_even))
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.xs),
        modifier = Modifier.semantics(mergeDescendants = true) {}.testTag("ov_profit_verdict")
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(PosSize.iconSmall))
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color)
    }
}
