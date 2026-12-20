package com.pos.tax.reconciliation.ui.feature.reconciliation

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.domain.model.reconciliation.BankTransaction
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPayment

/** Why a block failed to load. Only the kind is kept; the message is never shown raw. */
enum class ReconLoadError { Network, Timeout, Generic }

fun AppError.toLoadError(): ReconLoadError = when {
    this is AppError.Network && isTimeout -> ReconLoadError.Timeout
    this is AppError.Network -> ReconLoadError.Network
    else -> ReconLoadError.Generic
}

enum class ReconTab { Pending, Done, Unverified }

/** One cursor-paged list: first page, load more, error. */
data class PagedList<T>(
    val items: List<T> = emptyList(),
    val nextCursor: String? = null,
    val loaded: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    /** Failure of the first page (blocking) or of a later page (shown as a retry row under the items). */
    val error: ReconLoadError? = null
) {
    val hasMore: Boolean get() = nextCursor != null
    val isEmpty: Boolean get() = loaded && items.isEmpty() && error == null
    val blockingError: ReconLoadError? get() = error.takeIf { items.isEmpty() }
}

/** Tab "Đối soát" of the Dashboard: summary strip, three lists, and which sheet is open. */
data class ReconciliationUiState(
    /** Permission flags are loaded; before that the screen shows a spinner so it never flashes "no permission". */
    val permissionsLoaded: Boolean = false,
    val canManage: Boolean = false,
    val isOnline: Boolean = true,
    val tab: ReconTab = ReconTab.Pending,
    val dashboard: ReconDashboard? = null,
    val dashboardLoading: Boolean = false,
    val dashboardError: ReconLoadError? = null,
    val pending: PagedList<BankTransaction> = PagedList(),
    val done: PagedList<BankTransaction> = PagedList(),
    val unverified: PagedList<UnverifiedPayment> = PagedList(),
    val unverifiedTotal: Long = 0,
    val unverifiedTotalAmount: Long = 0,
    /** Id of the line shown in the detail sheet; null = closed. */
    val detailId: String? = null,
    val showImport: Boolean = false
) {
    val noPermission: Boolean get() = permissionsLoaded && !canManage

    /** Write buttons (import, resolve) need network and the permission (the plan is not enforced). */
    val canWrite: Boolean get() = canManage && isOnline
}

sealed interface ReconciliationUiEvent {
    data class OnConnectivityChanged(val online: Boolean) : ReconciliationUiEvent
    data class OnTabSelected(val tab: ReconTab) : ReconciliationUiEvent
    data object OnRefresh : ReconciliationUiEvent
    data object OnRetryDashboard : ReconciliationUiEvent
    data object OnRetryList : ReconciliationUiEvent
    data object OnLoadMore : ReconciliationUiEvent
    data class OnOpenDetail(val id: String) : ReconciliationUiEvent
    /** Unverified tab: a hand-confirmed payment has no reconciliation row yet, so its invoice is what to look at. */
    data class OnOpenInvoice(val invoiceId: String) : ReconciliationUiEvent
    data object OnCloseDetail : ReconciliationUiEvent
    data object OnOpenImport : ReconciliationUiEvent
    data object OnCloseImport : ReconciliationUiEvent

    /** A resolve or an import changed the data: reload the summary and the lists. */
    data object OnDataChanged : ReconciliationUiEvent
}

sealed interface ReconciliationUiEffect {
    data class ShowMessage(val message: ReconMessage) : ReconciliationUiEffect
    data class OpenInvoice(val invoiceId: String) : ReconciliationUiEffect
}

enum class ReconMessage { Resolved }
