package com.pos.tax.reconciliation.ui.feature.reports.productinvoices

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.usecase.pos.GetInvoicesUseCase
import com.pos.tax.reconciliation.ui.feature.reports.ARG_PRODUCT_ID
import com.pos.tax.reconciliation.ui.feature.reports.ARG_PRODUCT_NAME
import com.pos.tax.reconciliation.ui.feature.reports.InvoicePager
import com.pos.tax.reconciliation.ui.feature.reports.ReportScreenCore
import com.pos.tax.reconciliation.ui.feature.reports.initialPeriod
import com.pos.tax.reconciliation.ui.feature.reports.reducePeriod
import com.pos.tax.reconciliation.ui.feature.reports.reportInvoiceFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Completed invoices of the period that sold one product; the product comes from the navigation arguments. */
@HiltViewModel
class ProductInvoicesViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    clock: AppClock,
    permissionChecker: PermissionChecker,
    getInvoices: GetInvoicesUseCase
) : ViewModel() {

    private val productId: String = checkNotNull(savedStateHandle[ARG_PRODUCT_ID])

    private val _uiState = MutableStateFlow(
        ProductInvoicesUiState(
            period = savedStateHandle.initialPeriod(VnDate.fromMillis(clock.nowMillis())),
            productId = productId,
            productName = savedStateHandle[ARG_PRODUCT_NAME] ?: ""
        )
    )
    val uiState: StateFlow<ProductInvoicesUiState> = _uiState.asStateFlow()

    private val pager = InvoicePager(viewModelScope, _uiState, getInvoices, { it.invoices }, { s, v -> s.copy(invoices = v) })
    private val core = ReportScreenCore(viewModelScope, _uiState, permissionChecker, onReady = ::reload, onBackOnline = ::retryFailed)

    init {
        core.start()
    }

    fun onEvent(event: ProductInvoicesUiEvent) {
        when (event) {
            is ProductInvoicesUiEvent.OnConnectivityChanged -> core.onConnectivity(event.online)
            is ProductInvoicesUiEvent.OnPeriod -> if (_uiState.reducePeriod(event.event, savedStateHandle) && core.started) reload()
            ProductInvoicesUiEvent.OnRetry -> pager.retry()
            ProductInvoicesUiEvent.OnLoadMore -> pager.loadMore()
        }
    }

    private fun retryFailed() {
        val invoices = _uiState.value.invoices
        if (invoices.error != null || invoices.moreFailed) pager.retry()
    }

    private fun reload() = pager.reload(reportInvoiceFilter(_uiState.value.period.range, productId = productId))
}
