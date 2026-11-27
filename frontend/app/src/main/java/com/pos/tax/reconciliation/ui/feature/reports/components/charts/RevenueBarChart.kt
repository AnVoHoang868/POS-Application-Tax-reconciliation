package com.pos.tax.reconciliation.ui.feature.reports.components.charts

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.pos.tax.reconciliation.ui.theme.PosSize

private const val CORNER_DIVISOR = 4f
private const val PREVIOUS_ALPHA = 0.55f

/**
 * Column chart of one value per bucket. Positive columns grow up from the zero line in the primary color and have
 * rounded tops; negative ones (refunds bigger than sales) hang down in the error color with rounded bottoms.
 */
@Composable
fun RevenueBarChart(
    values: List<Long>,
    xLabels: List<String>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    description: String,
    tooltip: List<String>,
    modifier: Modifier = Modifier,
    /** Previous-period value per column (null = none), drawn as a faint line behind the columns. */
    previous: List<Long?>? = null,
    /** Lowest ceiling of the axis, so an all-zero chart still shows a readable scale. */
    axisFloor: Long = 0L
) {
    val positive = MaterialTheme.colorScheme.primary
    val negative = MaterialTheme.colorScheme.error
    val lineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = PREVIOUS_ALPHA)
    val extra = remember(previous, axisFloor) { listOfNotNull(axisFloor.takeIf { it != 0L }) + previous.orEmpty().filterNotNull() }
    BarChartFrame(
        values, xLabels, selected, onSelect, description, tooltip, dataKey = values to previous, modifier = modifier, scaleExtra = extra
    ) { plot ->
        previous?.let { drawPreviousLine(plot, it, lineColor) }
        values.forEachIndexed { index, value ->
            if (value == 0L) return@forEachIndexed
            val base = if (value > 0) positive else negative
            drawColumn(plot.slots, index, from = plot.yOf(0), to = plot.yOf(value), color = base.withEmphasis(plot.emphasisOf(index)))
        }
    }
}

internal fun Color.withEmphasis(emphasis: BarEmphasis): Color = copy(alpha = emphasisAlpha(emphasis))

/** Faint polyline through the middle of each slot that has a previous value, with a dot per point (a gap breaks nothing). */
private fun DrawScope.drawPreviousLine(plot: BarPlot, previous: List<Long?>, color: Color) {
    val stroke = PosSize.reportLineStroke.toPx()
    val points = previous.mapIndexedNotNull { i, v ->
        v?.let { Offset(plot.slots.slotLeft(i) + plot.slots.slotWidth / 2f, plot.yOf(it)) }
    }
    if (points.size >= 2) {
        val line = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        drawPath(line, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    points.forEach { drawCircle(color, stroke, it) }
}

/**
 * One column from the y of its start to the y of its end (either order), at least a grid-line thick. Only the free end
 * (the one away from [from]) is rounded, and only when [roundEnd] is true (a lower part of a stack stays square).
 */
internal fun DrawScope.drawColumn(slots: BarSlots, index: Int, from: Float, to: Float, color: Color, roundEnd: Boolean = true) {
    val growsUp = to <= from
    val top = minOf(from, to)
    val height = Math.abs(from - to).coerceAtLeast(PosSize.reportGridStroke.toPx())
    val left = slots.barLeft(index)
    val radius = if (roundEnd) CornerRadius(minOf(slots.barWidth / CORNER_DIVISOR, height)) else CornerRadius.Zero
    val round = RoundRect(
        left, top, left + slots.barWidth, top + height,
        topLeftCornerRadius = if (growsUp) radius else CornerRadius.Zero,
        topRightCornerRadius = if (growsUp) radius else CornerRadius.Zero,
        bottomLeftCornerRadius = if (growsUp) CornerRadius.Zero else radius,
        bottomRightCornerRadius = if (growsUp) CornerRadius.Zero else radius
    )
    drawPath(Path().apply { addRoundRect(round) }, color)
}
