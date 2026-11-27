package com.pos.tax.reconciliation.ui.feature.overview.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.domain.model.reports.RevenueReport
import com.pos.tax.reconciliation.ui.feature.overview.RevenueSentence
import com.pos.tax.reconciliation.ui.feature.overview.axisFloor
import com.pos.tax.reconciliation.ui.feature.overview.placeholderDayLabels
import com.pos.tax.reconciliation.ui.feature.overview.previousSeries
import com.pos.tax.reconciliation.ui.feature.overview.revenueSentence
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.bucketAxisLabel
import com.pos.tax.reconciliation.ui.feature.reports.components.charts.RevenueBarChart
import com.pos.tax.reconciliation.ui.feature.reports.components.charts.compactAmount
import com.pos.tax.reconciliation.ui.feature.reports.components.charts.CompactUnit
import com.pos.tax.reconciliation.ui.feature.reports.components.charts.extremeIndices
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.feature.reports.groupByLabelRes
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Money the way it is read out loud in a sentence: "12,4 triệu", "800 nghìn"; under a thousand the full figure. */
@Composable
fun spokenMoney(value: Long): String {
    val amount = compactAmount(value)
    return when (amount.unit) {
        CompactUnit.None -> money(value)
        CompactUnit.Thousand -> stringResource(R.string.ov_money_thousand, amount.number)
        CompactUnit.Million -> stringResource(R.string.ov_money_million, amount.number)
        CompactUnit.Billion -> stringResource(R.string.ov_money_billion, amount.number)
    }
}

@StringRes
private fun phraseRes(quick: QuickRange?): Int = when (quick) {
    QuickRange.Today -> R.string.ov_rev_phrase_today
    QuickRange.Last7Days -> R.string.ov_rev_phrase_7d
    QuickRange.ThisMonth -> R.string.ov_rev_phrase_month
    else -> R.string.ov_rev_phrase_custom
}

@StringRes
private fun previousRes(quick: QuickRange?): Int = when (quick) {
    QuickRange.Today -> R.string.ov_rev_prev_today
    QuickRange.Last7Days -> R.string.ov_rev_prev_7d
    else -> R.string.ov_rev_prev_other
}

/** Revenue card: one summary sentence, columns per day (bucket) with a faint line of the previous period, and the legend. */
@Composable
fun OverviewRevenueCard(
    quick: QuickRange?,
    range: ReportRange,
    trend: ReportSection<RevenueReport>,
    previous: ReportSection<RevenueReport>,
    onRetry: () -> Unit,
    onDetail: () -> Unit,
    modifier: Modifier = Modifier
) {
    OverviewCard(stringResource(R.string.ov_rev_title), tag = "ov_revenue", onDetail = onDetail, modifier = modifier) {
        OverviewSectionBody(trend, onRetry) { report -> RevenueBody(quick, range, report, previous.data) }
    }
}

@Composable
private fun ColumnScope.RevenueBody(quick: QuickRange?, range: ReportRange, report: RevenueReport, previous: RevenueReport?) {
    val sentence = revenueSentence(report.totalOrders, report.totalNetRevenue, previous?.totalNetRevenue)
    val phrase = stringResource(phraseRes(quick))
    val text = when (sentence) {
        RevenueSentence.Empty -> stringResource(R.string.ov_rev_empty_sentence)
        is RevenueSentence.Plain -> stringResource(R.string.ov_rev_sentence_plain, phrase, spokenMoney(sentence.revenue))
        is RevenueSentence.Change -> {
            val compared = stringResource(previousRes(quick))
            val revenue = spokenMoney(sentence.revenue)
            when {
                sentence.percent > 0 -> stringResource(R.string.ov_rev_sentence_up, phrase, revenue, sentence.percent, compared)
                sentence.percent < 0 -> stringResource(R.string.ov_rev_sentence_down, phrase, revenue, -sentence.percent, compared)
                else -> stringResource(R.string.ov_rev_sentence_flat, phrase, revenue, compared)
            }
        }
    }
    Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("ov_rev_sentence"))
    val empty = sentence == RevenueSentence.Empty
    val points = report.points
    // An empty period keeps its axes: zero columns over the first days of the range.
    val values = if (points.isEmpty()) List(placeholderDayLabels(range).size) { 0L } else points.map { it.netRevenue }
    val labels = if (points.isEmpty()) placeholderDayLabels(range) else points.map { bucketAxisLabel(it, report.groupBy) }
    val line = if (empty) null else previousSeries(values, previous?.points?.map { it.netRevenue })
    var selected by remember(report) { mutableStateOf<Int?>(null) }
    val tooltip = selected?.let { points.getOrNull(it) }?.let {
        listOf(it.label, stringResource(R.string.rep_rev_tooltip, money(it.netRevenue), it.orderCount))
    }.orEmpty()
    val description = describe(report, values)
    RevenueBarChart(
        values = values, xLabels = labels, selected = selected, onSelect = { selected = it },
        description = description, tooltip = tooltip, previous = line, axisFloor = axisFloor(values),
        modifier = Modifier.testTag("ov_rev_chart")
    )
    if (empty) {
        Text(
            stringResource(R.string.ov_empty_period), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("ov_rev_empty")
        )
    } else if (line != null) {
        Legend()
    }
}

/** TalkBack summary of the chart; the sentence above already says the total. */
@Composable
private fun describe(report: RevenueReport, values: List<Long>): String {
    if (report.points.isEmpty()) return stringResource(R.string.ov_empty_period)
    val (high, low) = extremeIndices(values) ?: return ""
    val points = report.points
    return stringResource(
        R.string.rep_rev_chart_desc, stringResource(groupByLabelRes(report.groupBy)).lowercase(), points.size,
        money(values[high]), points[high].label, money(values[low]), points[low].label
    )
}

/** Swatches that tell the columns (this period) from the line (the period before); the words carry the meaning. */
@Composable
private fun Legend() {
    Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.l), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        LegendItem(stringResource(R.string.ov_rev_legend_current), MaterialTheme.colorScheme.primary, isBar = true)
        LegendItem(stringResource(R.string.ov_rev_legend_prev), MaterialTheme.colorScheme.onSurfaceVariant, isBar = false)
    }
}

@Composable
private fun LegendItem(label: String, color: androidx.compose.ui.graphics.Color, isBar: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
        if (isBar) {
            Box(Modifier.size(PosSize.reportLegendDot).clip(CircleShape).background(color))
        } else {
            Box(Modifier.width(PosSize.reportLegendDot).height(PosSize.reportLineStroke).background(color))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
