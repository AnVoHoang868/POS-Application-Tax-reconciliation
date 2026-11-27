package com.pos.tax.reconciliation.ui.feature.overview.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.Overview
import com.pos.tax.reconciliation.ui.feature.overview.PaymentSplit
import com.pos.tax.reconciliation.ui.feature.overview.cashSummary
import com.pos.tax.reconciliation.ui.feature.overview.components.charts.OverviewDonut
import com.pos.tax.reconciliation.ui.feature.overview.components.charts.cashColor
import com.pos.tax.reconciliation.ui.feature.overview.components.charts.transferColor
import com.pos.tax.reconciliation.ui.feature.overview.paymentSplit
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.components.amountColor
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Money-in card: a cash / transfer donut with its legend and three numbers (received, fees and refunds taken off, what was
 * really received). Both sides zero hides the donut and keeps a hint line; the numbers stay.
 */
@Composable
fun OverviewCashCard(overview: ReportSection<Overview>, onRetry: () -> Unit, onDetail: () -> Unit, modifier: Modifier = Modifier) {
    OverviewCard(stringResource(R.string.ov_cash_title), tag = "ov_cash", onDetail = onDetail, modifier = modifier) {
        OverviewSectionBody(overview, onRetry) { data ->
            val split = paymentSplit(data.cashReceived, data.transferReceived)
            if (split != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PosSpacing.l),
                    modifier = Modifier.fillMaxWidth().testTag("ov_cash_donut")
                ) {
                    OverviewDonut(split)
                    Legend(split, Modifier.weight(1f))
                }
            } else {
                Text(
                    stringResource(R.string.ov_cash_empty), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("ov_cash_empty")
                )
            }
            val summary = data.cashSummary()
            SummaryRow(stringResource(R.string.ov_cash_received), money(summary.received), MaterialTheme.colorScheme.onSurface)
            SummaryRow(stringResource(R.string.ov_cash_deducted), money(-summary.deducted), MaterialTheme.colorScheme.onSurface)
            SummaryRow(stringResource(R.string.ov_cash_net), money(summary.net), amountColor(summary.net), strong = true)
        }
    }
}

@Composable
private fun Legend(split: PaymentSplit, modifier: Modifier) {
    val cashPercent = Math.round(split.cashFraction * PERCENT)
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = modifier) {
        LegendItem(stringResource(R.string.ov_cash_cash), money(split.cash), cashPercent, cashColor())
        LegendItem(stringResource(R.string.ov_cash_transfer), money(split.transfer), PERCENT - cashPercent, transferColor())
    }
}

private const val PERCENT = 100

@Composable
private fun LegendItem(label: String, amount: String, percent: Int, color: Color) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Box(Modifier.padding(top = PosSpacing.xs).size(PosSize.reportLegendDot).clip(CircleShape).background(color))
        Column {
            Text(
                "$label · ${stringResource(R.string.ov_cash_share, percent)}", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(amount, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SummaryRow(label: String, amount: String, color: Color, strong: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
    ) {
        Text(
            label, style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            fontWeight = if (strong) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f)
        )
        Text(
            amount, style = MaterialTheme.typography.titleSmall, fontWeight = if (strong) FontWeight.Bold else FontWeight.SemiBold,
            color = color, maxLines = 1
        )
    }
}
