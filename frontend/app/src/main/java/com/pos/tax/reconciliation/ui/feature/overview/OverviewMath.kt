package com.pos.tax.reconciliation.ui.feature.overview

import com.pos.tax.reconciliation.domain.model.reports.Overview
import com.pos.tax.reconciliation.domain.model.reports.ReportPeriodRules
import com.pos.tax.reconciliation.domain.model.reports.TopProduct

/** One kind of work waiting for the owner. */
enum class AttentionKind { PendingInvoices, Unreconciled, FailedEinvoice, LowStock, NearExpiry, OverdueDebt }

/** A warning row: [count] is always above zero; [amount] only for overdue supplier debt; [target] null = display only. */
data class AttentionItem(val kind: AttentionKind, val count: Int, val amount: Long? = null, val target: OverviewTarget?)

/** How loud an attention chip is: failures and overdue use the error color, everything else the warning color. */
enum class AttentionSeverity { Error, Warning }

fun AttentionKind.severity(): AttentionSeverity = when (this) {
    AttentionKind.FailedEinvoice, AttentionKind.OverdueDebt -> AttentionSeverity.Error
    AttentionKind.NearExpiry, AttentionKind.LowStock, AttentionKind.PendingInvoices, AttentionKind.Unreconciled -> AttentionSeverity.Warning
}

/** Share of cash in the money received, in 0f..1f; transfer is the rest. */
data class PaymentSplit(val cash: Long, val transfer: Long, val cashFraction: Float)

/** Null when nothing was received (both zero): the card hides. A negative figure counts as zero. */
fun paymentSplit(cash: Long, transfer: Long): PaymentSplit? {
    val c = cash.coerceAtLeast(0L)
    val t = transfer.coerceAtLeast(0L)
    val total = c + t
    if (total <= 0L) return null
    return PaymentSplit(c, t, c.toFloat() / total.toFloat())
}

/** The change line is hidden for an empty period (current figure zero), where "down 100%" would only be noise. */
fun visibleChangePercent(current: Long, previous: Long): Int? = if (current == 0L) null else changePercent(current, previous)

/** Bar length of each product against the first one (0f..1f); a non-positive first revenue gives empty bars. */
fun topShares(items: List<TopProduct>): List<Float> {
    val first = items.firstOrNull()?.revenue ?: return emptyList()
    return items.map { if (first <= 0L) 0f else (it.revenue.coerceAtLeast(0L).toFloat() / first.toFloat()).coerceIn(0f, 1f) }
}

/** Whole-percent change from [previous] to [current]; null when the previous period is zero (nothing to compare with). */
fun changePercent(current: Long, previous: Long): Int? = ReportPeriodRules.percentChange(current, previous)

/** The period has no order and no money movement: the screen still shows zeros, plus a short hint. */
fun Overview.hasNoActivity(): Boolean = orderCount == 0 && revenueNet == 0L && netReceived == 0L && expenseTotal == 0L

/**
 * The "needs attention" rows in reading order; a counter of zero gives no row. Where a row leads depends on the flags:
 * without the matching permission the row is shown but not tappable.
 */
fun Overview.attentionItems(access: OverviewAccess): List<AttentionItem> = buildList {
    if (pendingInvoiceCount > 0) add(AttentionItem(AttentionKind.PendingInvoices, pendingInvoiceCount, target = OverviewTarget.PendingInvoices))
    if (unmatchedReconciliationCount > 0) {
        add(
            AttentionItem(
                AttentionKind.Unreconciled, unmatchedReconciliationCount,
                target = OverviewTarget.Reconciliation.takeIf { access.canReconcile }
            )
        )
    }
    if (failedEinvoiceCount > 0) {
        add(
            AttentionItem(
                AttentionKind.FailedEinvoice, failedEinvoiceCount,
                target = OverviewTarget.FailedEinvoices.takeIf { access.canViewTax }
            )
        )
    }
    if (lowStockCount > 0) add(AttentionItem(AttentionKind.LowStock, lowStockCount, target = OverviewTarget.Products))
    if (nearExpiryCount > 0) add(AttentionItem(AttentionKind.NearExpiry, nearExpiryCount, target = OverviewTarget.Products))
    if (supplierDebtOverdueCount > 0) {
        add(
            AttentionItem(
                AttentionKind.OverdueDebt, supplierDebtOverdueCount, amount = supplierDebtTotal,
                target = OverviewTarget.SupplierDebts.takeIf { access.canViewDebt }
            )
        )
    }
}
