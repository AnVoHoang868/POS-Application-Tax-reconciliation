package com.pos.tax.reconciliation.ui.feature.reports

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.PaymentFilter
import com.pos.tax.reconciliation.domain.model.reports.ProductRank
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy

@StringRes
fun cardTitleRes(card: ReportCard): Int = when (card) {
    ReportCard.Revenue -> R.string.rep_card_revenue
    ReportCard.ProfitLoss -> R.string.rep_card_profit_loss
    ReportCard.Cashflow -> R.string.rep_card_cashflow
    ReportCard.Products -> R.string.rep_card_products
    ReportCard.Inventory -> R.string.rep_card_inventory
}

@StringRes
fun quickRangeLabelRes(quick: QuickRange): Int = when (quick) {
    QuickRange.Today -> R.string.rep_period_today
    QuickRange.Last7Days -> R.string.rep_period_7d
    QuickRange.ThisMonth -> R.string.rep_period_month
    QuickRange.LastMonth -> R.string.rep_period_last_month
}

@StringRes
fun groupByLabelRes(groupBy: RevenueGroupBy): Int = when (groupBy) {
    RevenueGroupBy.DAY -> R.string.rep_group_day
    RevenueGroupBy.WEEK -> R.string.rep_group_week
    RevenueGroupBy.MONTH -> R.string.rep_group_month
}

@StringRes
fun paymentLabelRes(payment: PaymentFilter): Int = when (payment) {
    PaymentFilter.ALL -> R.string.rep_pay_all
    PaymentFilter.CASH -> R.string.rep_pay_cash
    PaymentFilter.VIETQR -> R.string.rep_pay_vietqr
    PaymentFilter.BANK_TRANSFER -> R.string.rep_pay_transfer
}

@StringRes
fun rankLabelRes(rank: ProductRank): Int = when (rank) {
    ProductRank.QUANTITY -> R.string.rep_rank_quantity
    ProductRank.REVENUE -> R.string.rep_rank_revenue
    ProductRank.PROFIT -> R.string.rep_rank_profit
}

@StringRes
fun errorMessageRes(error: ReportError): Int = when (error) {
    ReportError.Network -> R.string.rep_error_network
    ReportError.Timeout -> R.string.rep_error_timeout
    ReportError.RangeInvalid -> R.string.rep_error_range
    ReportError.Permission -> R.string.rep_error_permission
    ReportError.Entitlement -> R.string.rep_entitlement_message
    ReportError.Generic -> R.string.rep_error_generic
}
