package com.pos.tax.reconciliation.ui.feature.reports

import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import com.pos.tax.reconciliation.domain.model.pos.InvoiceSummary
import com.pos.tax.reconciliation.domain.model.reports.CashflowDay
import com.pos.tax.reconciliation.domain.model.reports.CashflowReport
import com.pos.tax.reconciliation.domain.model.reports.InventoryItem
import com.pos.tax.reconciliation.domain.model.reports.InventoryPage
import com.pos.tax.reconciliation.domain.model.reports.ProfitLoss
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy
import com.pos.tax.reconciliation.domain.model.reports.RevenuePoint
import com.pos.tax.reconciliation.domain.model.reports.RevenueReport
import com.pos.tax.reconciliation.domain.model.reports.TopProduct
import java.math.BigDecimal

/** 2026-11-26 in Vietnam, one hour after midnight, and the month it falls in: the "today" of every report test. */
val TEST_TODAY = VnDate(2026, 11, 26)
val TEST_THIS_MONTH = ReportRange(VnDate(2026, 11, 1), TEST_TODAY)
val TEST_LAST_MONTH = ReportRange(VnDate(2026, 10, 1), VnDate(2026, 10, 31))

private const val HOUR_MS = 3_600_000L

val testClock = object : AppClock() {
    override fun nowMillis(): Long = TEST_TODAY.startMillis() + HOUR_MS
}

fun reportChecker(flags: List<String> = listOf(Permissions.REPORT_VIEW)) = PermissionChecker().apply { update(flags) }

fun revenueReport(net: Long = 1_000_000, orders: Int = 2, refund: Long = 0) = RevenueReport(
    from = "2026-11-01", to = "2026-11-26", groupBy = RevenueGroupBy.DAY,
    totalRevenue = net + refund, totalOrders = orders, totalRefundAmount = refund, totalNetRevenue = net,
    points = listOf(RevenuePoint("2026-11-01", "2026-11-01", "01/11/2026", net + refund, orders, refund, net))
)

fun emptyRevenueReport() = revenueReport(net = 0, orders = 0)

fun profitLoss() = ProfitLoss(1_000_000, 0, 1_000_000, 600_000, 400_000, 50_000, 10_000, 5_000, 335_000)

fun cashflowReport() = CashflowReport(
    totalReceived = 500_000, totalCash = 300_000, totalTransfer = 200_000, totalFees = 5_000, totalRefunded = 0, net = 495_000,
    byDay = listOf(CashflowDay("2026-11-01", 300_000, 200_000, 5_000, 0, 495_000))
)

fun topProduct(id: String) = TopProduct(id, "Hàng $id", "SKU-$id", BigDecimal("3.000"), 300_000, null)

fun inventoryPage(ids: List<String>, cursor: String?, totalValue: Long = 280_000) = InventoryPage(
    totalValue = totalValue, totalQuantity = BigDecimal("8.000"), productCount = 3,
    items = ids.map { InventoryItem(it, "Hàng $it", "SKU-$it", BigDecimal("2.000"), 100_000, 200_000) },
    nextCursor = cursor
)

fun invoiceSummary(id: String, status: InvoiceStatus = InvoiceStatus.COMPLETED, amount: Long = 150_000) = InvoiceSummary(
    id = id, code = "HD-$id", status = status, createdByName = "Thu ngân", customerName = null,
    totalAmount = amount, discountAmount = 0, paymentAmount = amount, paidAmount = amount,
    createdTime = "2026-11-20T03:00:00Z", completedAt = "2026-11-20T03:05:00Z", pendingExpiresAt = null
)

fun invoicePage(ids: List<String>, cursor: String?) = PagedResult(ids.map { invoiceSummary(it) }, cursor, total = null)
