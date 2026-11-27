package com.pos.tax.reconciliation.ui.feature.overview.components.charts

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.overview.WaterfallBar
import com.pos.tax.reconciliation.ui.feature.overview.WaterfallKind
import com.pos.tax.reconciliation.ui.feature.overview.axisFraction
import com.pos.tax.reconciliation.ui.feature.overview.waterfallSpan
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import com.pos.tax.reconciliation.ui.theme.chartRevenue
import com.pos.tax.reconciliation.ui.theme.successContent

private const val ZERO_LINE_ALPHA = 0.8f

@StringRes
private fun labelRes(kind: WaterfallKind): Int = when (kind) {
    WaterfallKind.Revenue -> R.string.ov_wf_revenue
    WaterfallKind.Cost -> R.string.ov_wf_cost
    WaterfallKind.GrossProfit -> R.string.ov_wf_gross
    WaterfallKind.Expense -> R.string.ov_wf_expense
    WaterfallKind.NetProfit -> R.string.ov_wf_net
}

/**
 * Horizontal waterfall: revenue, minus cost of goods, gross profit, minus expenses, net profit. All bars share one axis
 * that always contains zero (a line marks it when something is below). Profit bars are green above zero and red below,
 * deductions gray, revenue indigo; the profit rows also carry an arrow and the signed amount, so color is never the
 * only signal. An empty period keeps the five rows with empty bars.
 */
@Composable
fun OverviewWaterfall(bars: List<WaterfallBar>, modifier: Modifier = Modifier) {
    val (low, high) = waterfallSpan(bars)
    val amounts = bars.map { money(it.amount) }
    val description = stringResource(R.string.ov_wf_desc, amounts[0], amounts[1], amounts[2], amounts[3], amounts[4])
    Column(
        verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = description; role = Role.Image }
    ) {
        bars.forEach { WaterfallRow(it, low, high) }
    }
}

@Composable
private fun WaterfallRow(bar: WaterfallBar, low: Long, high: Long) {
    val scheme = MaterialTheme.colorScheme
    val success = successContent()
    val isProfit = bar.kind == WaterfallKind.GrossProfit || bar.kind == WaterfallKind.NetProfit
    val color: Color = when {
        bar.isDeduction -> scheme.outline
        isProfit -> if (bar.amount >= 0L) success else scheme.error
        else -> chartRevenue()
    }
    val zeroColor = scheme.outlineVariant.copy(alpha = ZERO_LINE_ALPHA)
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = Modifier.testTag("ov_wf_${bar.kind.name}")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
            Text(
                stringResource(labelRes(bar.kind)), style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f)
            )
            if (isProfit && bar.amount != 0L) {
                Icon(
                    if (bar.amount > 0L) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward, contentDescription = null,
                    tint = color, modifier = Modifier.size(PosSize.iconSmall)
                )
            }
            Text(
                money(bar.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                color = if (isProfit) color else scheme.onSurface, maxLines = 1
            )
        }
        Canvas(Modifier.fillMaxWidth().height(PosSize.overviewBarHeight)) {
            val from = size.width * axisFraction(minOf(bar.start, bar.end), low, high)
            val to = size.width * axisFraction(maxOf(bar.start, bar.end), low, high)
            val zeroX = size.width * axisFraction(0L, low, high)
            val thin = PosSize.reportGridStroke.toPx()
            if (low < 0L) drawLine(zeroColor, Offset(zeroX, 0f), Offset(zeroX, size.height), thin)
            if (bar.start != bar.end) {
                val width = (to - from).coerceAtLeast(thin * 2)
                drawRoundRect(color, Offset(from.coerceAtMost(size.width - width), 0f), Size(width, size.height), CornerRadius(size.height / 2f))
            }
        }
    }
}
