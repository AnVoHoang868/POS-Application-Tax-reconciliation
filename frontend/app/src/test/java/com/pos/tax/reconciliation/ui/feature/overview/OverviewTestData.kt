package com.pos.tax.reconciliation.ui.feature.overview

import com.pos.tax.reconciliation.domain.model.reports.Overview
import com.pos.tax.reconciliation.domain.model.reports.PrevPeriod

/** An overview with the given counters; everything else is a fixed, plausible figure. */
fun overviewOf(
    revenue: Long = 1_000_000,
    prevRevenue: Long = 800_000,
    pending: Int = 0,
    unmatched: Int = 0,
    failedEinvoice: Int = 0,
    lowStock: Int = 0,
    nearExpiry: Int = 0,
    debtOverdue: Int = 0,
    debtTotal: Long = 0,
    orders: Int = 3
) = Overview(
    from = "2026-11-26", to = "2026-11-26", revenueNet = revenue, grossProfit = 400_000, expenseTotal = 50_000,
    netReceived = 900_000, orderCount = orders, cashReceived = 600_000, transferReceived = 300_000, inventoryValue = 5_000_000,
    lowStockCount = lowStock, nearExpiryCount = nearExpiry, pendingInvoiceCount = pending,
    supplierDebtOverdueCount = debtOverdue, supplierDebtTotal = debtTotal, prevPeriod = PrevPeriod(prevRevenue, 300_000),
    unmatchedReconciliationCount = unmatched, failedEinvoiceCount = failedEinvoice
)

val FULL_ACCESS = OverviewAccess(
    loaded = true, canViewReport = true,
    canViewDebt = true, canReconcile = true, canViewTax = true
)
