package com.pos.tax.reconciliation.ui.feature.overview

import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reports.Overview
import com.pos.tax.reconciliation.domain.model.reports.ProfitLoss
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.model.reports.ReportPeriodRules
import com.pos.tax.reconciliation.domain.model.reports.ReportRange

// Pure rules behind the Overview charts and sentences (no Compose, no Android) so they can be unit tested.

/** What the revenue card says about the period; the screen turns each case into a sentence from resources. */
sealed interface RevenueSentence {
    /** No order and no money: a hint to sell, not a figure. */
    data object Empty : RevenueSentence

    /** Revenue without a comparison (the previous period is zero, unknown or failed to load). */
    data class Plain(val revenue: Long) : RevenueSentence

    /** Revenue and whole-percent change against the previous period (zero = unchanged). */
    data class Change(val revenue: Long, val percent: Int) : RevenueSentence
}

/** [previous] is null while the previous period is unknown; the change is never shown for an empty current period. */
fun revenueSentence(orders: Int, revenue: Long, previous: Long?): RevenueSentence = when {
    orders == 0 && revenue == 0L -> RevenueSentence.Empty
    previous == null -> RevenueSentence.Plain(revenue)
    else -> visibleChangePercent(revenue, previous)?.let { RevenueSentence.Change(revenue, it) } ?: RevenueSentence.Plain(revenue)
}

/**
 * Previous-period values lined up with the current columns by position (first day with first day, and so on). A missing
 * position stays null. The whole line is null when there is nothing to draw: no data, or every value zero.
 */
fun previousSeries(current: List<Long>, previous: List<Long>?): List<Long?>? {
    if (previous == null || previous.none { it != 0L }) return null
    return current.indices.map { previous.getOrNull(it) }
}

private const val EMPTY_AXIS_MAX = 100_000L
private const val MAX_PLACEHOLDER_SLOTS = 31L
private const val SHORT_DATE_LENGTH = 5

/** Axis ceiling that keeps an all-zero chart readable (0, 50k, 100k) instead of collapsing to a 0..1 scale. */
fun axisFloor(values: List<Long>): Long = if (values.all { it == 0L }) EMPTY_AXIS_MAX else 0L

/** Short "dd/MM" labels of the first days of [range] (at most 31) for an empty chart that still shows its x axis. */
fun placeholderDayLabels(range: ReportRange): List<String> {
    val count = range.days.coerceIn(1L, MAX_PLACEHOLDER_SLOTS).toInt()
    return (0 until count).map { range.from.plusDays(it.toLong()).toDisplay().take(SHORT_DATE_LENGTH) }
}

/** The five rows of the profit waterfall, in reading order. */
enum class WaterfallKind { Revenue, Cost, GrossProfit, Expense, NetProfit }

/**
 * One row: [amount] is what the row shows (deductions are negative), the bar spans [start]..[end] on the shared axis.
 * Totals start at zero; deductions start where the previous total ended.
 */
data class WaterfallBar(val kind: WaterfallKind, val amount: Long, val start: Long, val end: Long) {
    val isDeduction: Boolean get() = kind == WaterfallKind.Cost || kind == WaterfallKind.Expense
}

/** Net revenue, minus cost of goods, gross profit, minus all expenses (gross minus net profit), net profit. */
fun waterfall(p: ProfitLoss): List<WaterfallBar> {
    val expense = p.grossProfit - p.netProfit
    return listOf(
        WaterfallBar(WaterfallKind.Revenue, p.netRevenue, 0L, p.netRevenue),
        WaterfallBar(WaterfallKind.Cost, -p.costOfGoods, p.netRevenue, p.netRevenue - p.costOfGoods),
        WaterfallBar(WaterfallKind.GrossProfit, p.grossProfit, 0L, p.grossProfit),
        WaterfallBar(WaterfallKind.Expense, -expense, p.grossProfit, p.netProfit),
        WaterfallBar(WaterfallKind.NetProfit, p.netProfit, 0L, p.netProfit)
    )
}

/** Lowest and highest point of every bar and of zero: the shared horizontal axis of the waterfall. */
fun waterfallSpan(bars: List<WaterfallBar>): Pair<Long, Long> {
    val points = bars.flatMap { listOf(it.start, it.end) } + 0L
    return points.min() to points.max()
}

/** Where [value] sits on the axis [low]..[high], 0f..1f; 0f for a flat axis. */
fun axisFraction(value: Long, low: Long, high: Long): Float =
    if (high <= low) 0f else ((value - low).toFloat() / (high - low).toFloat()).coerceIn(0f, 1f)

/**
 * How each unit of net revenue was used, as shares of one bar: cost of goods, other expenses, what stayed as profit.
 * When the period lost money the bar is scaled to what was spent and the part beyond revenue is [overflowShare].
 * [marginPercent] is net profit over net revenue, whole percent (negative for a loss).
 */
data class ProfitSplit(
    val cost: Long,
    val expense: Long,
    val profit: Long,
    val costShare: Float,
    val expenseShare: Float,
    val profitShare: Float,
    val overflowShare: Float,
    val marginPercent: Int
)

/** Null when there is no net revenue to split (nothing sold, or refunds took it all). */
fun profitSplit(p: ProfitLoss): ProfitSplit? {
    val revenue = p.netRevenue
    if (revenue <= 0L) return null
    val cost = p.costOfGoods.coerceAtLeast(0L)
    val expense = (p.grossProfit - p.netProfit).coerceAtLeast(0L)
    val margin = Math.round(p.netProfit.toDouble() * 100.0 / revenue.toDouble()).toInt()
    val spent = cost + expense
    if (p.netProfit >= 0L || spent <= revenue) {
        val profit = p.netProfit.coerceAtLeast(0L)
        val scale = (cost + expense + profit).coerceAtLeast(1L).toFloat()
        return ProfitSplit(cost, expense, p.netProfit, cost / scale, expense / scale, profit / scale, 0f, margin)
    }
    val scale = spent.toFloat()
    val costWithin = minOf(cost, revenue)
    val expenseWithin = (revenue - cost).coerceIn(0L, expense)
    return ProfitSplit(cost, expense, p.netProfit, costWithin / scale, expenseWithin / scale, 0f, (spent - revenue) / scale, margin)
}

enum class ProfitVerdict { Profit, Loss, Even }

fun profitVerdict(netProfit: Long): ProfitVerdict = when {
    netProfit > 0L -> ProfitVerdict.Profit
    netProfit < 0L -> ProfitVerdict.Loss
    else -> ProfitVerdict.Even
}

/** No sale, no cost and no expense in the period: the waterfall keeps its empty axis and shows a hint. */
fun ProfitLoss.isEmptyPeriod(): Boolean =
    salesAmount == 0L && netRevenue == 0L && costOfGoods == 0L && grossProfit == 0L && netProfit == 0L

/** Start angle and sweep of one donut arc, in degrees, 0 at 3 o'clock like Canvas.drawArc. */
data class DonutArc(val start: Float, val sweep: Float)

/** The two arcs of the cash / transfer donut; an arc is null when its side is zero. */
data class DonutArcs(val cash: DonutArc?, val transfer: DonutArc?)

private const val FULL_CIRCLE = 360f
private const val TOP_START = -90f
private const val ARC_GAP = 3f

/** Starts at 12 o'clock, cash first; when both sides exist a small gap separates them. One side only fills the circle. */
fun donutArcs(split: PaymentSplit): DonutArcs {
    val hasCash = split.cash > 0L
    val hasTransfer = split.transfer > 0L
    if (hasCash && !hasTransfer) return DonutArcs(DonutArc(TOP_START, FULL_CIRCLE), null)
    if (!hasCash) return DonutArcs(null, DonutArc(TOP_START, FULL_CIRCLE))
    val cashSweep = split.cashFraction * FULL_CIRCLE
    val transferSweep = FULL_CIRCLE - cashSweep
    return DonutArcs(
        DonutArc(TOP_START + ARC_GAP / 2f, (cashSweep - ARC_GAP).coerceAtLeast(0f)),
        DonutArc(TOP_START + cashSweep + ARC_GAP / 2f, (transferSweep - ARC_GAP).coerceAtLeast(0f))
    )
}

/** The three numbers under the donut: money received, what is taken off it (fees and refunds) and what is left. */
data class CashSummary(val received: Long, val deducted: Long, val net: Long)

/** The overview carries cash, transfer and the net received; the deduction is the difference, never below zero. */
fun Overview.cashSummary(): CashSummary {
    val received = cashReceived.coerceAtLeast(0L) + transferReceived.coerceAtLeast(0L)
    return CashSummary(received, (received - netReceived).coerceAtLeast(0L), netReceived)
}

/** A range picked in the dialog: [quick] is the chip it equals (null = custom). */
data class PickedPeriod(val quick: QuickRange?, val range: ReportRange)

/** Null when the range is not allowed (unordered, over 366 days or in the future); the dialog already prevents those. */
fun pickPeriod(from: VnDate, to: VnDate, today: VnDate): PickedPeriod? {
    val range = ReportRange(from, to)
    if (!range.isOrdered || range.exceedsLimit || to > today) return null
    return PickedPeriod(ReportPeriodRules.matchQuick(range, today)?.takeIf { it in OVERVIEW_PERIODS }, range)
}

private const val SHORT_RANGE_DATE = 5

/** Both ends as "dd/MM" for the narrow custom chip; with ends in different years the year stays so the range is not ambiguous. */
fun shortRangeDates(range: ReportRange): Pair<String, String> =
    if (range.from.year == range.to.year) {
        range.from.toDisplay().take(SHORT_RANGE_DATE) to range.to.toDisplay().take(SHORT_RANGE_DATE)
    } else {
        range.from.toDisplay() to range.to.toDisplay()
    }
