package com.pos.tax.reconciliation.ui.feature.reports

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
