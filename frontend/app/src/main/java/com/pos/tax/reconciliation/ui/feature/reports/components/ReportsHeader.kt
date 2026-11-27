package com.pos.tax.reconciliation.ui.feature.reports.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.ui.common.PillChip
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.PeriodState
import com.pos.tax.reconciliation.ui.feature.reports.quickRangeLabelRes
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Period chips in one row that scrolls sideways (a null value is the "custom" chip, which opens the date range picker),
 * the range as a small caption (12dp under the chips, 16dp above the content) and, when the last pick was refused, why.
 * The row runs edge to edge with side padding inside it and fades out at an edge that still hides chips.
 */
@Composable
fun ReportPeriodBar(period: PeriodState, onEvent: (PeriodEvent) -> Unit, modifier: Modifier = Modifier) {
    val options: List<Pair<QuickRange?, String>> =
        QuickRange.entries.map { it to stringResource(quickRangeLabelRes(it)) } + (null to stringResource(R.string.rep_period_custom))
    val description = stringResource(R.string.rep_period_desc)
    val listState = rememberLazyListState()
    Column(modifier = modifier.fillMaxWidth().testTag("rep_period")) {
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = PosSpacing.inset),
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
            modifier = Modifier.fillMaxWidth().fadingEdges(listState.canScrollBackward, listState.canScrollForward)
                .semantics { contentDescription = description }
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
            rangeText(period.range, period.today),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = PosSpacing.inset, end = PosSpacing.inset, top = PosSpacing.card, bottom = PosSpacing.inset)
                .testTag("rep_period_caption")
        )
        if (period.refused) {
            Text(
                stringResource(R.string.rep_period_refused),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = PosSpacing.inset, end = PosSpacing.inset, bottom = PosSpacing.inset)
                    .testTag("rep_period_refused")
            )
        }
    }
}

/** Fades the content to transparent over [PosSize.reportChipFade] at each edge that still has hidden content. */
private fun Modifier.fadingEdges(atStart: Boolean, atEnd: Boolean): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = PosSize.reportChipFade.toPx().coerceAtMost(size.width / 2)
        val ratio = fade / size.width
        if (atStart) {
            drawRect(
                Brush.horizontalGradient(0f to Color.Transparent, ratio to Color.Black, startX = 0f, endX = size.width),
                blendMode = BlendMode.DstIn
            )
        }
        if (atEnd) {
            drawRect(
                Brush.horizontalGradient(1f - ratio to Color.Black, 1f to Color.Transparent, startX = 0f, endX = size.width),
                blendMode = BlendMode.DstIn
            )
        }
    }
