package com.pos.tax.reconciliation.data.remote.dto.reports

import com.pos.tax.reconciliation.domain.model.reports.CashflowDay
import com.pos.tax.reconciliation.domain.model.reports.CashflowReport
import com.pos.tax.reconciliation.domain.model.reports.InventoryItem
import com.pos.tax.reconciliation.domain.model.reports.InventoryPage
import com.pos.tax.reconciliation.domain.model.reports.ProfitLoss
import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy
import com.pos.tax.reconciliation.domain.model.reports.RevenuePoint
import com.pos.tax.reconciliation.domain.model.reports.RevenueReport
import com.pos.tax.reconciliation.domain.model.reports.TopProduct
import java.math.BigDecimal

/** Quantity strings come with 3 decimals ("12.000"); an unreadable value becomes zero instead of crashing the screen. */
private fun String.toQuantity(): BigDecimal = trim().toBigDecimalOrNull() ?: BigDecimal.ZERO

fun RevenuePointDto.toDomain() = RevenuePoint(bucketStart, bucketEnd, label, revenue, orderCount, refundAmount, netRevenue)

fun RevenueReportDto.toDomain() = RevenueReport(
    from, to, RevenueGroupBy.fromCode(groupBy), totalRevenue, totalOrders, totalRefundAmount, totalNetRevenue, points.map { it.toDomain() }
)

fun ProfitLossDto.toDomain() = ProfitLoss(
    salesAmount, refundAmount, netRevenue, costOfGoods, grossProfit, operatingExpense, paymentFees, shrinkage, netProfit
)

fun CashflowDayDto.toDomain() = CashflowDay(date, cash, transfer, fees, refunded, net)

fun CashflowDto.toDomain() = CashflowReport(
    totalReceived, totalCash, totalTransfer, totalFees, totalRefunded, net, byDay.map { it.toDomain() }
)

fun TopProductDto.toDomain() = TopProduct(productId, name, sku, quantity.toQuantity(), revenue, profit)

fun InventoryItemDto.toDomain() = InventoryItem(productId, name, sku, quantity.toQuantity(), averageCost, value, minStockAlert.toQuantity())

fun InventoryValuationDto.toDomain() = InventoryPage(
    totalValue, totalQuantity.toQuantity(), productCount, items.map { it.toDomain() }, nextCursor
)
