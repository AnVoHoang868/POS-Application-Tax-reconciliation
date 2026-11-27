package com.pos.tax.reconciliation.data.remote.dto.reports

import com.pos.tax.reconciliation.domain.model.reports.Overview
import com.pos.tax.reconciliation.domain.model.reports.PrevPeriod
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// DTO of `GET /reports/overview` (backend `modules/reports/schemas.py`, class Overview). Money is Long VND.

@JsonClass(generateAdapter = true)
data class PrevPeriodDto(
    @Json(name = "revenue_net") val revenueNet: Long = 0,
    @Json(name = "gross_profit") val grossProfit: Long = 0
)

@JsonClass(generateAdapter = true)
data class OverviewDto(
    @Json(name = "from") val from: String = "",
    @Json(name = "to") val to: String = "",
    @Json(name = "revenue_net") val revenueNet: Long = 0,
    @Json(name = "gross_profit") val grossProfit: Long = 0,
    @Json(name = "expense_total") val expenseTotal: Long = 0,
    @Json(name = "net_received") val netReceived: Long = 0,
    @Json(name = "order_count") val orderCount: Int = 0,
    @Json(name = "cash_received") val cashReceived: Long = 0,
    @Json(name = "transfer_received") val transferReceived: Long = 0,
    @Json(name = "inventory_value") val inventoryValue: Long = 0,
    @Json(name = "low_stock_count") val lowStockCount: Int = 0,
    @Json(name = "near_expiry_count") val nearExpiryCount: Int = 0,
    @Json(name = "pending_invoice_count") val pendingInvoiceCount: Int = 0,
    @Json(name = "supplier_debt_overdue_count") val supplierDebtOverdueCount: Int = 0,
    @Json(name = "supplier_debt_total") val supplierDebtTotal: Long = 0,
    @Json(name = "prev_period") val prevPeriod: PrevPeriodDto = PrevPeriodDto(),
    @Json(name = "unmatched_reconciliation_count") val unmatchedReconciliationCount: Int = 0,
    @Json(name = "failed_einvoice_count") val failedEinvoiceCount: Int = 0
)

fun OverviewDto.toDomain() = Overview(
    from, to, revenueNet, grossProfit, expenseTotal, netReceived, orderCount, cashReceived, transferReceived,
    inventoryValue, lowStockCount, nearExpiryCount, pendingInvoiceCount, supplierDebtOverdueCount, supplierDebtTotal,
    PrevPeriod(prevPeriod.revenueNet, prevPeriod.grossProfit), unmatchedReconciliationCount, failedEinvoiceCount
)
