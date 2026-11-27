package com.pos.tax.reconciliation.ui.feature.reports.components.charts

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.LocalReduceMotion
import com.pos.tax.reconciliation.ui.common.PosMotion
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

private val AXIS_LABEL_GAP = 6.dp
private val MIN_LABEL_SPACING = 8.dp
private val TOOLTIP_GAP = 6.dp
private const val GRID_ALPHA = 0.5f
private const val AVERAGE_ALPHA = 0.7f

/** What a chart draws its columns with: the slot layout, the (animated) value-to-y mapping and the emphasis of a slot. */
class BarPlot(val slots: BarSlots, val yOf: (Long) -> Float, val emphasisOf: (Int) -> BarEmphasis)

/**
 * Shared frame of the report bar charts, drawn on Canvas with theme colors. The y axis (a few compact labels) stays
 * put while the plot scrolls sideways once the columns would be thinner than [PosSize.reportBarMinSlot]; it opens on the
 * newest column. The plot has faint grid lines, a dashed average line, x labels and a tooltip over the touched column.
 * Columns grow from the zero line when the data appears (unless the user reduces motion). The columns come from
 * [drawBars]; [values] is the total of each slot (axis, average, highest column, tooltip anchor). [description] is the
 * TalkBack summary, and the lists on the screens repeat the numbers, so nothing depends on touching a column.
 * [dataKey] restarts the draw-in animation when the data changes.
 */
@Composable
fun BarChartFrame(
    values: List<Long>,
    xLabels: List<String>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    description: String,
    tooltip: List<String>,
    dataKey: Any,
    modifier: Modifier = Modifier,
    /** Extra values the axis must fit (a line drawn behind the columns, or a ceiling for an empty chart); not columns. */
    scaleExtra: List<Long> = emptyList(),
    drawBars: DrawScope.(BarPlot) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurfaceVariant)
    val tooltipStyle = MaterialTheme.typography.labelMedium.copy(color = scheme.inverseOnSurface)

    val scale = remember(values, scaleExtra) {
        val fit = values + scaleExtra
        niceScale(fit.minOrNull() ?: 0L, fit.maxOrNull() ?: 0L)
    }
    val tickTexts = scale.ticks.map { compactMoneyText(it) }
    val tickLayouts = remember(tickTexts, labelStyle) { tickTexts.map { measurer.measure(it, labelStyle) } }
    val xLayouts = remember(xLabels, labelStyle) { xLabels.map { measurer.measure(it, labelStyle) } }
    val average = remember(values) { values.takeIf { it.size >= 2 }?.let(::averageOf) }
    val averageLayout = average?.let { measurer.measure(stringResource(R.string.rep_chart_avg, compactMoneyText(it)), labelStyle) }
    val tooltipLayouts = remember(tooltip, tooltipStyle) { tooltip.map { measurer.measure(it, tooltipStyle) } }
    val peak = remember(values) { peakIndex(values) }

    val gapPx = with(density) { AXIS_LABEL_GAP.toPx() }
    val gutterPx = (tickLayouts.maxOfOrNull { it.size.width } ?: 0) + gapPx
    val labelHeight = (xLayouts.firstOrNull() ?: measurer.measure("0", labelStyle)).size.height.toFloat()
    val topInset = (tickLayouts.firstOrNull()?.size?.height ?: 0) / 2f
    val bottomInset = labelHeight + gapPx
    val progress = remember(dataKey) { Animatable(0f) }
    val reduceMotion = LocalReduceMotion.current
    LaunchedEffect(dataKey, reduceMotion) {
        if (reduceMotion) progress.snapTo(1f) else progress.animateTo(1f, tween(PosMotion.COUNT, easing = LinearOutSlowInEasing))
    }
    val outline = scheme.outlineVariant.copy(alpha = GRID_ALPHA)
    val averageColor = scheme.onSurfaceVariant.copy(alpha = AVERAGE_ALPHA)

    Row(
        modifier.fillMaxWidth().height(PosSize.reportChartHeight).semantics { contentDescription = description; role = Role.Image }
    ) {
        Canvas(Modifier.width(with(density) { gutterPx.toDp() }).fillMaxHeight()) {
            val plot = PlotArea(topInset, size.height - bottomInset)
            scale.ticks.forEachIndexed { i, tick ->
                val layout = tickLayouts[i]
                val top = (plot.y(scale.fraction(tick)) - layout.size.height / 2f).coerceIn(0f, size.height - layout.size.height)
                drawText(layout, topLeft = Offset(gutterPx - gapPx - layout.size.width, top))
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            val scroll = rememberScrollState()
            val contentPx = plotContentWidth(constraints.maxWidth.toFloat(), values.size, with(density) { PosSize.reportBarMinSlot.toPx() })
            LaunchedEffect(dataKey, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
            Canvas(
                Modifier
                    .horizontalScroll(scroll)
                    .width(with(density) { contentPx.toDp() })
                    .fillMaxHeight()
                    .pointerInput(values.size, selected) {
                        detectTapGestures { tap ->
                            val index = BarSlots(values.size, 0f, size.width.toFloat()).indexAt(tap.x)
                            onSelect(if (index == selected) null else index)
                        }
                    }
            ) {
                val plot = PlotArea(topInset, size.height - bottomInset)
                val slots = BarSlots(values.size, 0f, size.width)
                val zeroY = plot.y(scale.fraction(0))
                val yOf: (Long) -> Float = { value -> animatedY(zeroY, plot.y(scale.fraction(value)), progress.value) }

                scale.ticks.forEach { tick ->
                    val y = plot.y(scale.fraction(tick))
                    drawLine(outline, Offset(0f, y), Offset(size.width, y), PosSize.reportGridStroke.toPx())
                }
                drawBars(BarPlot(slots, yOf) { barEmphasis(it, selected, peak) })
                if (average != null && averageLayout != null) {
                    val y = plot.y(scale.fraction(average))
                    val dash = PosSize.reportDash.toPx()
                    drawLine(
                        averageColor, Offset(0f, y), Offset(size.width, y), PosSize.reportGridStroke.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))
                    )
                    drawText(averageLayout, topLeft = Offset(size.width - averageLayout.size.width, (y - averageLayout.size.height).coerceAtLeast(0f)))
                }
                drawXLabels(xLayouts, slots, MIN_LABEL_SPACING.toPx(), plot.bottom + gapPx)
                selected?.takeIf { it in values.indices && tooltipLayouts.isNotEmpty() }?.let { index ->
                    drawTooltip(tooltipLayouts, scheme.inverseSurface, slots, index, plot.y(scale.fraction(maxOf(values[index], 0L))), TOOLTIP_GAP.toPx())
                }
            }
        }
    }
}

/** Draws the x labels chosen by [labelPlacements]: evenly spaced, never touching. */
private fun DrawScope.drawXLabels(
    layouts: List<TextLayoutResult>,
    slots: BarSlots,
    spacing: Float,
    top: Float
) {
    labelPlacements(layouts.size, slots.slotWidth, layouts.map { it.size.width.toFloat() }, size.width, spacing).forEach {
        drawText(layouts[it.index], topLeft = Offset(it.left, top))
    }
}

/** Dark bubble floating over the touched column: one text line per entry of [lines]. */
private fun DrawScope.drawTooltip(
    lines: List<TextLayoutResult>,
    color: Color,
    slots: BarSlots,
    index: Int,
    anchorY: Float,
    gap: Float
) {
    val pad = PosSpacing.s.toPx()
    val width = lines.maxOf { it.size.width } + pad * 2
    val height = lines.sumOf { it.size.height } + pad * 2
    val left = tooltipLeft(slots.slotLeft(index) + slots.slotWidth / 2f, width, size.width)
    val top = tooltipTop(anchorY, height, gap)
    drawRoundRect(color, Offset(left, top), Size(width, height), CornerRadius(PosRadius.tile.toPx()))
    var y = top + pad
    lines.forEach { layout ->
        drawText(layout, topLeft = Offset(left + pad, y))
        y += layout.size.height
    }
}
