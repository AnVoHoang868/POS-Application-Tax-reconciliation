package com.pos.tax.reconciliation.ui.feature.reports.components.charts

// Pure helpers behind the report charts (no Compose, no Android) so they can be unit tested.

/** Vertical axis: [min]..[max] always contain zero, and [ticks] are evenly spaced "nice" values from [min] to [max]. */
data class AxisScale(val min: Long, val max: Long, val ticks: List<Long>) {
    private val span: Long get() = max - min

    /** Position of [value] from the bottom of the plot: 0f at [min], 1f at [max]. */
    fun fraction(value: Long): Float = if (span <= 0L) 0f else (value - min).toFloat() / span.toFloat()
}

private const val DEFAULT_TICKS = 3
private val STEP_MULTIPLIERS = longArrayOf(1, 2, 5)

/**
 * Axis that fits every value between [minValue] and [maxValue] (negative values extend it below zero). The step is
 * 1, 2 or 5 times a power of ten, the smallest one that gives at most [targetTicks] intervals.
 */
fun niceScale(minValue: Long, maxValue: Long, targetTicks: Int = DEFAULT_TICKS): AxisScale {
    val low = minOf(0L, minValue)
    val high = maxOf(0L, maxValue)
    if (high == low) return AxisScale(0, 1, listOf(0, 1))
    val step = niceStep(high - low, targetTicks)
    val niceMin = Math.floorDiv(low, step) * step
    val niceMax = -Math.floorDiv(-high, step) * step
    return AxisScale(niceMin, niceMax, generateSequence(niceMin) { it + step }.takeWhile { it <= niceMax }.toList())
}

private fun niceStep(range: Long, targetTicks: Int): Long {
    var magnitude = 1L
    while (true) {
        for (multiplier in STEP_MULTIPLIERS) {
            val step = magnitude * multiplier
            if (step * targetTicks >= range) return step
        }
        magnitude *= 10
    }
}

enum class CompactUnit { None, Thousand, Million, Billion }

/** [number] is already formatted with a decimal comma and no trailing ",0"; the unit label comes from resources. */
data class CompactAmount(val number: String, val unit: CompactUnit)

private const val THOUSAND = 1_000L
private const val MILLION = 1_000_000L
private const val BILLION = 1_000_000_000L

/** Short form for axis labels: 1_200_000 -> "1,2" + Million, -50_000 -> "-50" + Thousand, 800 -> "800" + None. */
fun compactAmount(value: Long): CompactAmount {
    val abs = Math.abs(value)
    val (divisor, unit) = when {
        abs >= BILLION -> BILLION to CompactUnit.Billion
        abs >= MILLION -> MILLION to CompactUnit.Million
        abs >= THOUSAND -> THOUSAND to CompactUnit.Thousand
        else -> 1L to CompactUnit.None
    }
    val sign = if (value < 0) "-" else ""
    val tenths = (abs * 10 + divisor / 2) / divisor
    val whole = tenths / 10
    val decimal = tenths % 10
    return CompactAmount(sign + whole + if (decimal > 0 && divisor > 1) ",$decimal" else "", unit)
}

private const val BAR_WIDTH_FRACTION = 0.7f

/** Horizontal layout of [count] equal slots across the plot; each bar is centered in its slot. */
class BarSlots(val count: Int, private val plotLeft: Float, private val plotWidth: Float) {
    val slotWidth: Float get() = if (count <= 0) 0f else plotWidth / count
    val barWidth: Float get() = slotWidth * BAR_WIDTH_FRACTION

    fun slotLeft(index: Int): Float = plotLeft + slotWidth * index

    fun barLeft(index: Int): Float = slotLeft(index) + (slotWidth - barWidth) / 2f

    /** Slot under the touch at [x], or null outside the plot. */
    fun indexAt(x: Float): Int? {
        if (count <= 0 || x < plotLeft || x >= plotLeft + plotWidth) return null
        return ((x - plotLeft) / slotWidth).toInt().coerceIn(0, count - 1)
    }
}

/** Index of the highest and the lowest value, or null for an empty list. Ties keep the first one. */
fun extremeIndices(values: List<Long>): Pair<Int, Int>? {
    if (values.isEmpty()) return null
    return values.indices.maxBy { values[it] } to values.indices.minBy { values[it] }
}

/** How one column is drawn: the highest one is nudged forward, the touched one is the strongest. */
enum class BarEmphasis { Normal, Peak, Selected }

private const val ALPHA_NORMAL = 0.55f
private const val ALPHA_PEAK = 0.75f
private const val ALPHA_SELECTED = 1f

fun emphasisAlpha(emphasis: BarEmphasis): Float = when (emphasis) {
    BarEmphasis.Normal -> ALPHA_NORMAL
    BarEmphasis.Peak -> ALPHA_PEAK
    BarEmphasis.Selected -> ALPHA_SELECTED
}

/** Selected beats peak; [peak] is the index of the highest column, or null when there is no meaningful highest one. */
fun barEmphasis(index: Int, selected: Int?, peak: Int?): BarEmphasis = when (index) {
    selected -> BarEmphasis.Selected
    peak -> BarEmphasis.Peak
    else -> BarEmphasis.Normal
}

/**
 * Index of the highest column, or null when highlighting it says nothing: fewer than two columns, or no column above
 * zero, or every column equal.
 */
fun peakIndex(values: List<Long>): Int? {
    if (values.size < 2) return null
    val (high, low) = extremeIndices(values) ?: return null
    return high.takeIf { values[it] > 0L && values[it] != values[low] }
}

/** Mean of [values] rounded to the nearest whole number; zero for an empty list. */
fun averageOf(values: List<Long>): Long {
    if (values.isEmpty()) return 0L
    val count = values.size.toLong()
    val sum = values.sum()
    return Math.floorDiv(sum * 2 + count, count * 2)
}

/** Width of the scrolling plot: the viewport when every slot is at least [minSlot] wide, else [count] times [minSlot]. */
fun plotContentWidth(viewport: Float, count: Int, minSlot: Float): Float = maxOf(viewport, count * minSlot)

/** Left edge of a tooltip of [width] centered on [center], kept inside 0..[total]. */
fun tooltipLeft(center: Float, width: Float, total: Float): Float =
    (center - width / 2f).coerceIn(0f, maxOf(0f, total - width))

/** Top edge of a tooltip of [height] sitting [gap] above [anchorY]; pushed down when there is no room above. */
fun tooltipTop(anchorY: Float, height: Float, gap: Float): Float = maxOf(0f, anchorY - height - gap)

/** Bar end while the chart draws in: [progress] 0f keeps it on the zero line, 1f is the final position. */
fun animatedY(zeroY: Float, targetY: Float, progress: Float): Float = zeroY + (targetY - zeroY) * progress

/** Vertical plot area between [top] and [bottom] pixels; fraction 0f is the bottom, 1f is the top. */
class PlotArea(val top: Float, val bottom: Float) {
    val height: Float get() = bottom - top

    fun y(fraction: Float): Float = top + height * (1f - fraction)
}

/** An x label to draw: the column it belongs to and the x of its left edge. */
data class LabelPlacement(val index: Int, val left: Float)

/**
 * Which x labels to draw so that no two touch. Labels sit under every N-th column, N being the smallest step whose
 * distance fits the widest label plus [minGap]; the first column is always labeled, and the last one too when it does
 * not collide (a label next to it is dropped to make room). Each label is centered under its column, then kept inside
 * 0..[total]; a label pushed inward at an edge makes the next one move to the first column that clears it, so labels
 * stay evenly spaced and never overlap.
 */
fun labelPlacements(count: Int, slotWidth: Float, labelWidths: List<Float>, total: Float, minGap: Float): List<LabelPlacement> {
    if (count <= 0 || slotWidth <= 0f || labelWidths.size < count) return emptyList()
    val step = Math.ceil(((labelWidths.max() + minGap) / slotWidth).toDouble()).toInt().coerceAtLeast(1)
    val placed = ArrayList<LabelPlacement>()
    fun place(index: Int): LabelPlacement {
        val width = labelWidths[index]
        val center = slotLeftOf(index, slotWidth) + slotWidth / 2f
        return LabelPlacement(index, (center - width / 2f).coerceIn(0f, maxOf(0f, total - width)))
    }
    fun fits(candidate: LabelPlacement) =
        placed.lastOrNull()?.let { candidate.left >= it.left + labelWidths[it.index] + minGap } ?: true
    var index = 0
    while (index < count) {
        val candidate = place(index)
        if (fits(candidate)) {
            placed.add(candidate)
            index += step
        } else {
            // Only an edge label pushed inward can collide here: move on to the next column that clears it.
            index++
        }
    }
    val last = count - 1
    if (placed.last().index != last) {
        while (placed.size > 1 && !fits(place(last))) placed.removeAt(placed.size - 1)
        place(last).takeIf(::fits)?.let(placed::add)
    }
    return placed
}

private fun slotLeftOf(index: Int, slotWidth: Float) = slotWidth * index
