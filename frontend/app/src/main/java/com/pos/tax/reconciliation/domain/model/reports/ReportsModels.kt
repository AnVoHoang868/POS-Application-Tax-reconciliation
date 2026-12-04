package com.pos.tax.reconciliation.domain.model.reports

import java.math.BigDecimal

/** Payment filter of the revenue tab; [code] is the `payment_method` query value (null = no filter). */
enum class PaymentFilter(val code: String?) { ALL(null), CASH("CASH"), VIETQR("VIETQR"), BANK_TRANSFER("BANK_TRANSFER") }

enum class ProductRank(val code: String) { QUANTITY("quantity"), REVENUE("revenue"), PROFIT("profit") }

/** One bucket (day, week or month) of the revenue chart. [netRevenue] can be negative. Dates are `yyyy-MM-dd`. */
data class RevenuePoint(
    val bucketStart: String,
    val bucketEnd: String,
    val label: String,
    val revenue: Long,
    val orderCount: Int,
    val refundAmount: Long,
    val netRevenue: Long
)

data class RevenueReport(
    val from: String,
    val to: String,
    val groupBy: RevenueGroupBy,
    val totalRevenue: Long,
    val totalOrders: Int,
    val totalRefundAmount: Long,
    val totalNetRevenue: Long,
    val points: List<RevenuePoint>
)

data class ProfitLoss(
    val salesAmount: Long,
    val refundAmount: Long,
    val netRevenue: Long,
    val costOfGoods: Long,
    val grossProfit: Long,
    val operatingExpense: Long,
    val paymentFees: Long,
    val shrinkage: Long,
    val netProfit: Long
)

data class CashflowDay(val date: String, val cash: Long, val transfer: Long, val fees: Long, val refunded: Long, val net: Long)

data class CashflowReport(
    val totalReceived: Long,
    val totalCash: Long,
    val totalTransfer: Long,
    val totalFees: Long,
    val totalRefunded: Long,
    val net: Long,
    val byDay: List<CashflowDay>
)

/** [profit] is null when the caller lacks `product.write`. */
data class TopProduct(
    val productId: String,
    val name: String,
    val sku: String?,
    val quantity: BigDecimal,
    val revenue: Long,
    val profit: Long?
)

data class InventoryItem(
    val productId: String,
    val name: String,
    val sku: String?,
    val quantity: BigDecimal,
    val averageCost: Long,
    val value: Long,
    /** Stock level at or under which the product counts as running low; 0 when the owner set none. */
    val minStockAlert: BigDecimal = BigDecimal.ZERO
)

/** Which products the stock report lists: by value (in stock), running low, or sold out. */
enum class InventoryFilter(val code: String) {
    VALUE("all"), LOW("low"), OUT("out")
}

/** One page of the stock valuation; the totals cover every product, not just this page. */
data class InventoryPage(
    val totalValue: Long,
    val totalQuantity: BigDecimal,
    val productCount: Int,
    val items: List<InventoryItem>,
    val nextCursor: String?
)
