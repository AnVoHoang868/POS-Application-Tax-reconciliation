package com.pos.tax.reconciliation.ui.feature.reports.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.ui.common.PillChip
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.PeriodState
import com.pos.tax.reconciliation.ui.feature.reports.quickRangeLabelRes
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Title "Báo cáo" and the refresh button (the same reload as the retry buttons, for every card). */
@Composable
fun ReportsHeaderRow(onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    val refreshLabel = stringResource(R.string.rep_refresh)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.rep_title),
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onRefresh, modifier = Modifier.size(PosSize.touch).semantics { contentDescription = refreshLabel }.testTag("rep_refresh")) {
            Icon(Icons.Default.Refresh, contentDescription = null)
        }
    }
}

/**
 * Period chips in one row that scrolls sideways (a null value is the "custom" chip, which opens the date range picker),
 * the range in full and, when the last pick was refused, why. The row runs edge to edge with side padding inside it, so
 * the next chip peeks out at the screen edge instead of being cut off by the page margin.
 */
@Composable
fun ReportPeriodBar(period: PeriodState, onEvent: (PeriodEvent) -> Unit, modifier: Modifier = Modifier) {
    val options: List<Pair<QuickRange?, String>> =
        QuickRange.entries.map { it to stringResource(quickRangeLabelRes(it)) } + (null to stringResource(R.string.rep_period_custom))
    val description = stringResource(R.string.rep_period_desc)
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = modifier.fillMaxWidth().testTag("rep_period")) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = PosSpacing.l),
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = description }
        ) {
            items(options.size) { i ->
                val (quick, label) = options[i]
                PillChip(
                    label, selected = quick == period.quick,
                    onClick = { onEvent(if (quick == null) PeriodEvent.OnOpenPicker else PeriodEvent.OnQuick(quick)) },
                    height = PosSize.chipHeight
                )
            }
        }
        Text(
            rangeText(period.range),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = PosSpacing.l)
        )
        if (period.refused) {
            Text(
                stringResource(R.string.rep_period_refused),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = PosSpacing.l).testTag("rep_period_refused")
            )
        }
    }
}
