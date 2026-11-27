package com.pos.tax.reconciliation.domain.model.reports

/** Revenue and gross profit of the period right before the asked one (same length), for the "compared with" lines. */
data class PrevPeriod(val revenueNet: Long, val grossProfit: Long)

/**
 * `GET /reports/overview`: the figures of the period plus the warning counters, which are the state right now and do
 * not depend on the period. Money is whole VND.
 */
data class Overview(
    val from: String,
    val to: String,
    val revenueNet: Long,
    val grossProfit: Long,
    val expenseTotal: Long,
    val netReceived: Long,
    val orderCount: Int,
    val cashReceived: Long,
    val transferReceived: Long,
    val inventoryValue: Long,
    val lowStockCount: Int,
    val nearExpiryCount: Int,
    val pendingInvoiceCount: Int,
    val supplierDebtOverdueCount: Int,
    val supplierDebtTotal: Long,
    val prevPeriod: PrevPeriod,
    val unmatchedReconciliationCount: Int,
    val failedEinvoiceCount: Int
)
