package com.pos.tax.reconciliation.ui.feature.reports.components.revenue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy
import com.pos.tax.reconciliation.domain.model.reports.RevenueReport
import com.pos.tax.reconciliation.ui.common.AppDropdownMenu
import com.pos.tax.reconciliation.ui.common.AppMenuItem
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.feature.reports.bucketAxisLabel
import com.pos.tax.reconciliation.ui.feature.reports.components.charts.RevenueBarChart
import com.pos.tax.reconciliation.ui.feature.reports.components.charts.extremeIndices
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.feature.reports.groupByLabelRes
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Net revenue per bucket as columns. Touching a column floats its label, amount and order count over it. The bucket size
 * is a small menu in the corner of the card (the default follows the length of the period).
 */
@Composable
fun RevenueChartCard(report: RevenueReport, groupBy: RevenueGroupBy, onGroupBy: (RevenueGroupBy) -> Unit) {
    var selected by remember(report) { mutableStateOf<Int?>(null) }
    val points = report.points
    val values = points.map { it.netRevenue }
    val description = extremeIndices(values)?.let { (high, low) ->
        stringResource(
            R.string.rep_rev_chart_desc, stringResource(groupByLabelRes(report.groupBy)).lowercase(), points.size,
            money(values[high]), points[high].label, money(values[low]), points[low].label
        )
    }.orEmpty()
    val tooltip = selected?.let { points[it] }?.let {
        listOf(it.label, stringResource(R.string.rep_rev_tooltip, money(it.netRevenue), it.orderCount))
    }.orEmpty()
    AppSurfaceCard(modifier = Modifier.testTag("rep_revenue_chart")) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = Modifier.fillMaxWidth().padding(PosSpacing.l)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.rep_rev_chart_title),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                )
                GroupByMenu(groupBy, onGroupBy)
            }
            RevenueBarChart(
                values = values, xLabels = points.map { bucketAxisLabel(it, report.groupBy) },
                selected = selected, onSelect = { selected = it }, description = description, tooltip = tooltip
            )
        }
    }
}

/** The current bucket size as a text button; opens a menu with Ngày, Tuần, Tháng. */
@Composable
private fun GroupByMenu(selected: RevenueGroupBy, onSelect: (RevenueGroupBy) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }, modifier = Modifier.testTag("rep_group_menu")) {
            Text(stringResource(groupByLabelRes(selected)))
            Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.rep_group_desc), modifier = Modifier.padding(start = PosSpacing.xs))
        }
        AppDropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            RevenueGroupBy.entries.forEach { option ->
                AppMenuItem(text = stringResource(groupByLabelRes(option)), onClick = { expanded = false; onSelect(option) })
            }
        }
    }
}
