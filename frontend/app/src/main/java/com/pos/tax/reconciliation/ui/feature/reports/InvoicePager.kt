package com.pos.tax.reconciliation.ui.feature.reports

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.pos.InvoiceFilter
import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import com.pos.tax.reconciliation.domain.model.pos.InvoiceSummary
import com.pos.tax.reconciliation.domain.model.reports.PaymentFilter
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.domain.usecase.pos.GetInvoicesUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The completed invoices behind a report figure, loaded one cursor page at a time. */
data class InvoiceListState(
    val items: List<InvoiceSummary> = emptyList(),
    val nextCursor: String? = null,
    /** At least one answer has arrived; before that (and without an error) the skeleton is on screen. */
    val loaded: Boolean = false,
    val isLoadingMore: Boolean = false,
    /** Blocking error of the first page; a failed next page only sets [moreFailed]. */
    val error: ReportError? = null,
    val moreFailed: Boolean = false
) {
    val hasMore: Boolean get() = nextCursor != null
    val isEmpty: Boolean get() = loaded && items.isEmpty()
    val isInitial: Boolean get() = !loaded && error == null
}

/** Report lists follow the completion day, like `/reports/revenue`. */
private const val DATE_BASIS_COMPLETED = "completed"

/** Completed invoices of [range] (Vietnam days), optionally of one product, one payment method or matching [query]. */
fun reportInvoiceFilter(
    range: ReportRange,
    query: String = "",
    payment: PaymentFilter = PaymentFilter.ALL,
    productId: String? = null
) = InvoiceFilter(
    query = query.trim(),
    status = InvoiceStatus.COMPLETED,
    fromDate = range.from.toIso(),
    toDate = range.to.toIso(),
    productId = productId,
    paymentMethod = payment.code,
    dateBasis = DATE_BASIS_COMPLETED
)

/**
 * Pages through `GET pos/invoices` for a report screen. The list lives inside the ViewModel's state, reached through
 * [get] and [set]; [reload] starts again from the first page, [loadMore] appends the next one for the same filter.
 */
class InvoicePager<S>(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<S>,
    private val getInvoices: GetInvoicesUseCase,
    private val get: (S) -> InvoiceListState,
    private val set: (S, InvoiceListState) -> S
) {
    private var job: Job? = null
    private var filter: InvoiceFilter? = null

    fun reload(newFilter: InvoiceFilter) {
        filter = newFilter
        job?.cancel()
        update { InvoiceListState() }
        job = scope.launch {
            when (val result = getInvoices(newFilter, null)) {
                is AppResult.Success -> update {
                    InvoiceListState(items = result.data.items, nextCursor = result.data.nextCursor, loaded = true)
                }
                is AppResult.Failure -> update { InvoiceListState(error = result.error.toReportError()) }
                AppResult.Loading -> Unit
            }
        }
    }

    fun loadMore() {
        val current = get(state.value)
        val cursor = current.nextCursor ?: return
        val activeFilter = filter ?: return
        if (current.isLoadingMore) return
        update { it.copy(isLoadingMore = true, moreFailed = false) }
        job = scope.launch {
            when (val result = getInvoices(activeFilter, cursor)) {
                is AppResult.Success -> update {
                    it.copy(items = it.items + result.data.items, nextCursor = result.data.nextCursor, isLoadingMore = false)
                }
                is AppResult.Failure -> update { it.copy(isLoadingMore = false, moreFailed = true) }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Tries again whatever failed: the first page, or the page after the last one shown. */
    fun retry() {
        val current = get(state.value)
        when {
            current.error != null -> filter?.let(::reload)
            current.moreFailed -> loadMore()
        }
    }

    private fun update(transform: (InvoiceListState) -> InvoiceListState) = state.update { set(it, transform(get(it))) }
}
