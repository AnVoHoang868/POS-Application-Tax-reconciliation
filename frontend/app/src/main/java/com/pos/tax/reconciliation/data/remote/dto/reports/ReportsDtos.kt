package com.pos.tax.reconciliation.data.remote.dto.reports

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// DTOs of M11 reports (backend `modules/reports/schemas.py`). Money is Long VND; quantities are strings like "12.000".

@JsonClass(generateAdapter = true)
data class RevenuePointDto(
    @Json(name = "bucket_start") val bucketStart: String = "",
    @Json(name = "bucket_end") val bucketEnd: String = "",
    @Json(name = "label") val label: String = "",
    @Json(name = "revenue") val revenue: Long = 0,
    @Json(name = "order_count") val orderCount: Int = 0,
    @Json(name = "refund_amount") val refundAmount: Long = 0,
    @Json(name = "net_revenue") val netRevenue: Long = 0
)

@JsonClass(generateAdapter = true)
data class RevenueReportDto(
    @Json(name = "from") val from: String = "",
    @Json(name = "to") val to: String = "",
    @Json(name = "group_by") val groupBy: String = "day",
    @Json(name = "total_revenue") val totalRevenue: Long = 0,
    @Json(name = "total_orders") val totalOrders: Int = 0,
    @Json(name = "total_refund_amount") val totalRefundAmount: Long = 0,
    @Json(name = "total_net_revenue") val totalNetRevenue: Long = 0,
    @Json(name = "points") val points: List<RevenuePointDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ProfitLossDto(
    @Json(name = "sales_amount") val salesAmount: Long = 0,
    @Json(name = "refund_amount") val refundAmount: Long = 0,
    @Json(name = "net_revenue") val netRevenue: Long = 0,
    @Json(name = "cost_of_goods") val costOfGoods: Long = 0,
    @Json(name = "gross_profit") val grossProfit: Long = 0,
    @Json(name = "operating_expense") val operatingExpense: Long = 0,
    @Json(name = "payment_fees") val paymentFees: Long = 0,
    @Json(name = "shrinkage") val shrinkage: Long = 0,
    @Json(name = "net_profit") val netProfit: Long = 0
)

@JsonClass(generateAdapter = true)
data class CashflowDayDto(
    @Json(name = "date") val date: String = "",
    @Json(name = "cash") val cash: Long = 0,
    @Json(name = "transfer") val transfer: Long = 0,
    @Json(name = "fees") val fees: Long = 0,
    @Json(name = "refunded") val refunded: Long = 0,
    @Json(name = "net") val net: Long = 0
)

@JsonClass(generateAdapter = true)
data class CashflowDto(
    @Json(name = "total_received") val totalReceived: Long = 0,
    @Json(name = "total_cash") val totalCash: Long = 0,
    @Json(name = "total_transfer") val totalTransfer: Long = 0,
    @Json(name = "total_fees") val totalFees: Long = 0,
    @Json(name = "total_refunded") val totalRefunded: Long = 0,
    @Json(name = "net") val net: Long = 0,
    @Json(name = "by_day") val byDay: List<CashflowDayDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TopProductDto(
    @Json(name = "product_id") val productId: String = "",
    @Json(name = "name") val name: String = "",
    @Json(name = "sku") val sku: String? = null,
    @Json(name = "quantity") val quantity: String = "0",
    @Json(name = "revenue") val revenue: Long = 0,
    @Json(name = "profit") val profit: Long? = null
)

@JsonClass(generateAdapter = true)
data class TopProductsDto(@Json(name = "items") val items: List<TopProductDto> = emptyList())

@JsonClass(generateAdapter = true)
data class InventoryItemDto(
    @Json(name = "product_id") val productId: String = "",
    @Json(name = "name") val name: String = "",
    @Json(name = "sku") val sku: String? = null,
    @Json(name = "quantity") val quantity: String = "0",
    @Json(name = "average_cost") val averageCost: Long = 0,
    @Json(name = "value") val value: Long = 0,
    @Json(name = "min_stock_alert") val minStockAlert: String = "0"
)

@JsonClass(generateAdapter = true)
data class InventoryValuationDto(
    @Json(name = "total_value") val totalValue: Long = 0,
    @Json(name = "total_quantity") val totalQuantity: String = "0",
    @Json(name = "product_count") val productCount: Int = 0,
    @Json(name = "items") val items: List<InventoryItemDto> = emptyList(),
    @Json(name = "next_cursor") val nextCursor: String? = null
)
