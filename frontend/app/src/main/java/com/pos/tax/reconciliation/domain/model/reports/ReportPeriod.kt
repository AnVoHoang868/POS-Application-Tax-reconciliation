package com.pos.tax.reconciliation.domain.model.reports

import com.pos.tax.reconciliation.core.util.VnDate

/** Inclusive Vietnam-time date range of a report. The server rejects ranges over [MAX_DAYS] days. */
data class ReportRange(val from: VnDate, val to: VnDate) {
    val days: Long get() = VnDate.inclusiveDays(from, to)
    val isOrdered: Boolean get() = from <= to
    val exceedsLimit: Boolean get() = days > MAX_DAYS

    companion object {
        const val MAX_DAYS = 366L
    }
}

/** Period chips of the screen; a range that matches none of them is shown as "custom". */
enum class QuickRange { Today, Last7Days, ThisMonth, LastMonth }

enum class RevenueGroupBy(val code: String) {
    DAY("day"), WEEK("week"), MONTH("month");

    companion object {
        fun fromCode(code: String?): RevenueGroupBy = entries.firstOrNull { it.code == code } ?: DAY
    }
}

object ReportPeriodRules {
    private const val SHORT_RANGE_DAYS = 31L
    private const val MEDIUM_RANGE_DAYS = 120L
    private const val LAST_DAYS = 7L
    private const val PERCENT = 100L

    fun quick(quick: QuickRange, today: VnDate): ReportRange = when (quick) {
        QuickRange.Today -> ReportRange(today, today)
        QuickRange.Last7Days -> ReportRange(today.plusDays(1 - LAST_DAYS), today)
        QuickRange.ThisMonth -> ReportRange(today.firstOfMonth(), today)
        QuickRange.LastMonth -> ReportRange(today.firstOfPreviousMonth(), today.lastOfPreviousMonth())
    }

    /** The chip that produces exactly [range] today, or null for a custom range. */
    fun matchQuick(range: ReportRange, today: VnDate): QuickRange? =
        QuickRange.entries.firstOrNull { quick(it, today) == range }

    /** The range of the same length that ends the day before [range] starts (for "compared with the last period"). */
    fun previous(range: ReportRange): ReportRange =
        ReportRange(range.from.plusDays(-range.days), range.from.plusDays(-1))

    /**
     * Whole-percent change from [previous] to [current], rounded; null when there is no base to compare with
     * (the previous period is zero or negative), so the screen shows nothing instead of a made-up figure.
     */
    fun percentChange(current: Long, previous: Long): Int? {
        if (previous <= 0L) return null
        val diff = current - previous
        val magnitude = (Math.abs(diff) * PERCENT * 2 + previous) / (previous * 2)
        return (if (diff < 0) -magnitude else magnitude).toInt()
    }

    /** Default bucket size by range length: up to 31 days by day, up to 120 days by week, else by month. */
    fun defaultGroupBy(range: ReportRange): RevenueGroupBy = when {
        range.days <= SHORT_RANGE_DAYS -> RevenueGroupBy.DAY
        range.days <= MEDIUM_RANGE_DAYS -> RevenueGroupBy.WEEK
        else -> RevenueGroupBy.MONTH
    }
}
