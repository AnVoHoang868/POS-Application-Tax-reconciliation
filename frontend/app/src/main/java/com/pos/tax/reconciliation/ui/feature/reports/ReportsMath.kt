package com.pos.tax.reconciliation.ui.feature.reports

import com.pos.tax.reconciliation.domain.model.reports.ReportPeriodRules
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reports.CashflowReport
import com.pos.tax.reconciliation.domain.model.reports.ProductRank
import com.pos.tax.reconciliation.domain.model.reports.RevenueReport
import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy
import com.pos.tax.reconciliation.domain.model.reports.RevenuePoint
import com.pos.tax.reconciliation.domain.model.reports.TopProduct
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

private const val SHARE_SCALE = 4
private const val SHORT_DATE_LENGTH = 5

/** The number a product is ranked by; a missing profit counts as zero. */
fun TopProduct.metric(rank: ProductRank): BigDecimal = when (rank) {
    ProductRank.QUANTITY -> quantity
    ProductRank.REVENUE -> BigDecimal.valueOf(revenue)
    ProductRank.PROFIT -> BigDecimal.valueOf(profit ?: 0L)
}

/** Bar length of each product relative to the best one: 1f for the leader, 0f for zero or negative values. */
fun rankShares(items: List<TopProduct>, rank: ProductRank): List<Float> {
    val best = items.maxOfOrNull { it.metric(rank) } ?: return emptyList()
    if (best.signum() <= 0) return items.map { 0f }
    return items.map { item ->
        val value = item.metric(rank)
        if (value.signum() <= 0) 0f else value.divide(best, SHARE_SCALE, RoundingMode.HALF_UP).toFloat()
    }
}

/** "dd/MM" of a `yyyy-MM-dd` day (axis and callout); empty when the text is not a date. */
fun shortDayLabel(iso: String): String = VnDate.parse(iso)?.toDisplay()?.take(SHORT_DATE_LENGTH).orEmpty()

/** "dd/MM/yyyy" of a `yyyy-MM-dd` day; empty when the text is not a date. */
fun fullDayLabel(iso: String): String = VnDate.parse(iso)?.toDisplay().orEmpty()

private val quantityFormat = ThreadLocal.withInitial {
    DecimalFormat("#,##0.###", DecimalFormatSymbols(Locale("vi", "VN")))
}

/** Quantity with up to 3 decimals and no trailing zeros ("12.000" -> "12", "2.500" -> "2,5"). */
fun formatQuantity(value: BigDecimal): String = quantityFormat.get()!!.format(value)

private const val MONTH_LABEL_FORMAT = "%02d/%d"

/** X axis label of a bucket: "MM/yyyy" for months, "dd/MM" of the first day otherwise. */
fun bucketAxisLabel(point: RevenuePoint, groupBy: RevenueGroupBy): String = when (groupBy) {
    RevenueGroupBy.MONTH -> VnDate.parse(point.bucketStart)?.let { String.format(Locale.US, MONTH_LABEL_FORMAT, it.month, it.year) }.orEmpty()
    else -> shortDayLabel(point.bucketStart)
}

/** No order and no refund in the period: the screens show the empty hint instead of a row of zeros. */
fun RevenueReport.hasNoActivity(): Boolean = totalOrders == 0 && totalRefundAmount == 0L && totalRevenue == 0L

/** No money received, no fee and no refund in the period. */
fun CashflowReport.hasNoActivity(): Boolean = totalReceived == 0L && totalFees == 0L && totalRefunded == 0L

private const val PERCENT = 100

/** Whole percent of [part] in [whole], rounded half up; 0 when [whole] is not positive, clamped to 0..100. */
fun percentOf(part: BigDecimal, whole: BigDecimal): Int {
    if (whole.signum() <= 0 || part.signum() <= 0) return 0
    return part.multiply(BigDecimal(PERCENT)).divide(whole, 0, RoundingMode.HALF_UP).toInt().coerceIn(0, PERCENT)
}

/**
 * "Chiếm X% tổng": each product's share of the ranked metric summed over the products listed. The server returns only
 * the top list, so this is a share of the listed total, not of the whole shop. Negative or missing values count as 0.
 */
fun rankPercents(items: List<TopProduct>, rank: ProductRank): List<Int> {
    val total = items.fold(BigDecimal.ZERO) { sum, item -> sum + item.metric(rank).max(BigDecimal.ZERO) }
    return items.map { percentOf(it.metric(rank), total) }
}

private const val TOP_STOCK_COUNT = 5

/**
 * Stock concentration: how much of [total] the first [count] values make up (0f..1f). The inventory API pages the list
 * by value (largest first) but reports [total] for every product, so the first page is enough as long as it holds the
 * first [count] rows. Null when [total] is not positive or the page has fewer rows than [count] while more remain.
 */
fun topShareOfTotal(values: List<Long>, total: Long, hasMore: Boolean, count: Int = TOP_STOCK_COUNT): Float? {
    if (total <= 0L || values.isEmpty()) return null
    if (values.size < count && hasMore) return null
    val top = values.take(count).sumOf { it.coerceAtLeast(0L) }
    return (top.toFloat() / total.toFloat()).coerceIn(0f, 1f)
}

/** Share of one stock row in [total] as a bar length (0f..1f). */
fun valueShare(value: Long, total: Long): Float =
    if (total <= 0L || value <= 0L) 0f else (value.toFloat() / total.toFloat()).coerceIn(0f, 1f)

/** Whole percent of a 0f..1f share. */
fun sharePercent(share: Float): Int = Math.round(share * PERCENT)

/** Change of net profit against the previous period: the money difference, and a whole percent when that period was positive. */
data class ProfitChange(val amount: Long, val percent: Int?)

/** Null while the previous period is unknown. A previous loss has no base for a percent, so only the amount stays. */
fun profitChange(current: Long, previous: Long?): ProfitChange? =
    previous?.let { ProfitChange(current - it, ReportPeriodRules.percentChange(current, it)) }

/** [part] as a whole percent of [revenue]; null when there is no revenue to compare with. */
fun percentOfRevenue(part: Long, revenue: Long): Int? =
    if (revenue <= 0L) null else Math.round(part.toDouble() * PERCENT / revenue.toDouble()).toInt()

/** Bar length of [part] against [revenue] (0f..1f); losses and a missing revenue give an empty bar. */
fun revenueShare(part: Long, revenue: Long): Float =
    if (revenue <= 0L || part <= 0L) 0f else (part.toFloat() / revenue.toFloat()).coerceIn(0f, 1f)
