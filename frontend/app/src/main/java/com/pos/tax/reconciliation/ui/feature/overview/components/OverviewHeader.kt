package com.pos.tax.reconciliation.ui.feature.overview.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.ui.common.PillChip
import com.pos.tax.reconciliation.ui.feature.overview.OVERVIEW_PERIODS
import com.pos.tax.reconciliation.ui.feature.overview.shortRangeDates
import com.pos.tax.reconciliation.ui.feature.reports.components.rangeText
import com.pos.tax.reconciliation.ui.feature.reports.quickRangeLabelRes
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Period chips: today, 7 days, this month and "Tùy chọn" (opens the date range dialog; once a custom range is chosen the
 * chip shows it). The chips wrap onto a second line on a narrow screen instead of being cut off. Under the chips the
 * range in full, except for a custom range, which the chip already spells out.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverviewPeriodBar(
    selected: QuickRange?,
    range: ReportRange,
    onSelect: (QuickRange) -> Unit,
    onPickCustom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val description = stringResource(R.string.ov_period_desc)
    val (shortFrom, shortTo) = shortRangeDates(range)
    // Not picked yet: the chip is only the calendar icon (it keeps the row to one line); picked: the short range.
    val customLabel = if (selected == null) stringResource(R.string.rep_period_range, shortFrom, shortTo) else ""
    val customDescription = stringResource(R.string.rep_period_custom)
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = modifier.fillMaxWidth().testTag("ov_period")) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
            verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = description }
        ) {
            OVERVIEW_PERIODS.forEach { quick ->
                PillChip(
                    stringResource(quickRangeLabelRes(quick)), selected = quick == selected,
                    onClick = { onSelect(quick) }, height = PosSize.chipHeight
                )
            }
            PillChip(
                customLabel, selected = selected == null,
                onClick = onPickCustom, height = PosSize.chipHeight, leadingIcon = Icons.Default.DateRange,
                modifier = Modifier.testTag("ov_period_custom").semantics { contentDescription = customDescription }
            )
        }
        Text(rangeText(range), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
