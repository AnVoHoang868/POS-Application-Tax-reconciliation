package com.pos.tax.reconciliation.ui.feature.reports.components.charts

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Money received on one day, split by how it was paid. Both parts are zero or more. */
data class StackedValue(val cash: Long, val transfer: Long) {
    val total: Long get() = cash + transfer
}

/** Column chart with cash at the bottom (primary) and transfers on top (tertiary) of each day; only the top part is rounded. */
@Composable
fun StackedBarChart(
    values: List<StackedValue>,
    xLabels: List<String>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    description: String,
    tooltip: List<String>,
    modifier: Modifier = Modifier
) {
    val cashColor = MaterialTheme.colorScheme.primary
    val transferColor = MaterialTheme.colorScheme.tertiary
    val totals = values.map { it.total }
    BarChartFrame(totals, xLabels, selected, onSelect, description, tooltip, dataKey = values, modifier = modifier) { plot ->
        values.forEachIndexed { index, value ->
            val emphasis = plot.emphasisOf(index)
            if (value.cash > 0) {
                drawColumn(
                    plot.slots, index, from = plot.yOf(0), to = plot.yOf(value.cash),
                    color = cashColor.withEmphasis(emphasis), roundEnd = value.transfer == 0L
                )
            }
            if (value.transfer > 0) {
                drawColumn(
                    plot.slots, index, from = plot.yOf(value.cash), to = plot.yOf(value.total),
                    color = transferColor.withEmphasis(emphasis)
                )
            }
        }
    }
}
