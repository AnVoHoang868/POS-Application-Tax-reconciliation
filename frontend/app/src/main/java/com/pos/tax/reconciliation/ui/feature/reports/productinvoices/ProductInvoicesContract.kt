package com.pos.tax.reconciliation.ui.feature.reports.productinvoices

import com.pos.tax.reconciliation.ui.feature.reports.InvoiceListState
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.PeriodReportState
import com.pos.tax.reconciliation.ui.feature.reports.PeriodState
import com.pos.tax.reconciliation.ui.feature.reports.ReportAccess

data class ProductInvoicesUiState(
    override val access: ReportAccess = ReportAccess(),
    override val isOnline: Boolean = true,
    override val period: PeriodState,
    val productId: String,
    val productName: String,
    val invoices: InvoiceListState = InvoiceListState()
) : PeriodReportState<ProductInvoicesUiState> {
    override fun withAccess(access: ReportAccess) = copy(access = access)
    override fun withOnline(online: Boolean) = copy(isOnline = online)
    override fun withPeriod(period: PeriodState) = copy(period = period)
}

sealed interface ProductInvoicesUiEvent {
    data class OnConnectivityChanged(val online: Boolean) : ProductInvoicesUiEvent
    data class OnPeriod(val event: PeriodEvent) : ProductInvoicesUiEvent
    data object OnRetry : ProductInvoicesUiEvent
    data object OnLoadMore : ProductInvoicesUiEvent
}
