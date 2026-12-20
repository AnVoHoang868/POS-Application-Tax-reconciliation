package com.pos.tax.reconciliation.ui.feature.reconciliation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.reconciliation.BankTransaction
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconListFilter
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconDashboardUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ListReconTransactionsUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ListUnverifiedPaymentsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M10 tab: summary strip plus three lists (Pending, Done, Unverified). Lists load lazily, the first time their tab is
 * shown, and page by cursor. Detail and import have their own ViewModels; this one only tracks which sheet is open
 * and reloads everything when told that the data changed.
 */
@HiltViewModel
class ReconciliationViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getDashboard: GetReconDashboardUseCase,
    private val listTransactions: ListReconTransactionsUseCase,
    private val listUnverified: ListUnverifiedPaymentsUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReconciliationUiState())
    val uiState: StateFlow<ReconciliationUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ReconciliationUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private val jobs = mutableMapOf<ReconTab, Job>()
    private var dashboardJob: Job? = null
    private var started = false

    init {
        viewModelScope.launch {
            combine(permissionChecker.loaded, permissionChecker.permissions) { loaded, flags ->
                loaded to (Permissions.RECONCILIATION_MANAGE in flags)
            }.collect { (loaded, can) ->
                _uiState.update { it.copy(permissionsLoaded = loaded, canManage = can) }
                if (loaded && can && !started) {
                    started = true
                    reloadAll()
                }
            }
        }
    }

    fun onEvent(event: ReconciliationUiEvent) {
        when (event) {
            is ReconciliationUiEvent.OnConnectivityChanged -> onConnectivity(event.online)
            is ReconciliationUiEvent.OnTabSelected -> selectTab(event.tab)
            ReconciliationUiEvent.OnRefresh, ReconciliationUiEvent.OnDataChanged -> if (started) reloadAll()
            ReconciliationUiEvent.OnRetryDashboard -> loadDashboard()
            ReconciliationUiEvent.OnRetryList -> loadFirst(_uiState.value.tab)
            ReconciliationUiEvent.OnLoadMore -> loadMore(_uiState.value.tab)
            is ReconciliationUiEvent.OnOpenDetail -> _uiState.update { it.copy(detailId = event.id) }
            is ReconciliationUiEvent.OnOpenInvoice -> viewModelScope.launch { _uiEffect.send(ReconciliationUiEffect.OpenInvoice(event.invoiceId)) }
            ReconciliationUiEvent.OnCloseDetail -> _uiState.update { it.copy(detailId = null) }
            ReconciliationUiEvent.OnOpenImport -> if (_uiState.value.canWrite) _uiState.update { it.copy(showImport = true) }
            ReconciliationUiEvent.OnCloseImport -> _uiState.update { it.copy(showImport = false) }
        }
    }

    /** Tell the screen to show a snackbar (called by the screen after a detail or import effect). */
    fun showMessage(message: ReconMessage) {
        _uiEffect.trySend(ReconciliationUiEffect.ShowMessage(message))
    }

    private fun onConnectivity(online: Boolean) {
        val was = _uiState.value.isOnline
        _uiState.update { it.copy(isOnline = online) }
        if (!online || was || !started) return
        // Back online: retry only what failed.
        val s = _uiState.value
        if (s.dashboardError != null) loadDashboard()
        if (s.pending.blockingError != null) loadFirst(ReconTab.Pending)
        if (s.done.blockingError != null) loadFirst(ReconTab.Done)
        if (s.unverified.blockingError != null) loadFirst(ReconTab.Unverified)
    }

    private fun selectTab(tab: ReconTab) {
        _uiState.update { it.copy(tab = tab) }
        val section = sectionState(tab)
        if (!section.loaded && !section.isLoading && section.error == null) loadFirst(tab)
    }

    private fun sectionState(tab: ReconTab): PagedList<*> = _uiState.value.let {
        when (tab) {
            ReconTab.Pending -> it.pending
            ReconTab.Done -> it.done
            ReconTab.Unverified -> it.unverified
        }
    }

    /** Forget every list, then load the summary and the visible list. Other lists load when their tab is opened. */
    private fun reloadAll() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        _uiState.update { it.copy(pending = PagedList(), done = PagedList(), unverified = PagedList()) }
        loadDashboard()
        loadFirst(_uiState.value.tab)
    }

    private fun loadDashboard() {
        dashboardJob?.cancel()
        _uiState.update { it.copy(dashboardLoading = true, dashboardError = null) }
        dashboardJob = viewModelScope.launch {
            when (val result = getDashboard()) {
                is AppResult.Success -> _uiState.update { it.copy(dashboard = result.data, dashboardLoading = false) }
                is AppResult.Failure -> _uiState.update { it.copy(dashboardLoading = false, dashboardError = result.error.toLoadError()) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun loadFirst(tab: ReconTab) = load(tab, more = false)

    private fun loadMore(tab: ReconTab) {
        val s = sectionState(tab)
        if (s.isLoading || s.isLoadingMore || !s.hasMore) return
        load(tab, more = true)
    }

    private fun load(tab: ReconTab, more: Boolean) {
        jobs[tab]?.cancel()
        when (tab) {
            ReconTab.Pending -> pageLoad(tab, more, { it.pending }, { s, v -> s.copy(pending = v) }) { cursor ->
                listTransactions(ReconListFilter(processingStatus = ProcessingStatus.UNHANDLED), cursor).page()
            }
            ReconTab.Done -> pageLoad(tab, more, { it.done }, { s, v -> s.copy(done = v) }) { cursor ->
                listTransactions(ReconListFilter(processingStatus = ProcessingStatus.RESOLVED), cursor).page()
            }
            ReconTab.Unverified -> pageLoad(tab, more, { it.unverified }, { s, v -> s.copy(unverified = v) }) { cursor ->
                when (val r = listUnverified(cursor)) {
                    is AppResult.Success -> {
                        _uiState.update { it.copy(unverifiedTotal = r.data.total, unverifiedTotalAmount = r.data.totalAmount) }
                        AppResult.Success(r.data.items to r.data.nextCursor)
                    }
                    is AppResult.Failure -> r
                    AppResult.Loading -> AppResult.Loading
                }
            }
        }
    }

    private fun AppResult<PagedResult<BankTransaction>>.page():
        AppResult<Pair<List<BankTransaction>, String?>> = when (this) {
        is AppResult.Success -> AppResult.Success(data.items to data.nextCursor)
        is AppResult.Failure -> this
        AppResult.Loading -> AppResult.Loading
    }

    private fun <T> pageLoad(
        tab: ReconTab,
        more: Boolean,
        get: (ReconciliationUiState) -> PagedList<T>,
        set: (ReconciliationUiState, PagedList<T>) -> ReconciliationUiState,
        fetch: suspend (cursor: String?) -> AppResult<Pair<List<T>, String?>>
    ) {
        val cursor = if (more) get(_uiState.value).nextCursor else null
        _uiState.update { s ->
            val cur = get(s)
            set(s, if (more) cur.copy(isLoadingMore = true, error = null) else PagedList(isLoading = true))
        }
        jobs[tab] = viewModelScope.launch {
            when (val result = fetch(cursor)) {
                is AppResult.Success -> _uiState.update { s ->
                    val cur = get(s)
                    val items = if (more) cur.items + result.data.first else result.data.first
                    set(s, PagedList(items, result.data.second, loaded = true))
                }
                is AppResult.Failure -> _uiState.update { s ->
                    set(s, get(s).copy(isLoading = false, isLoadingMore = false, error = result.error.toLoadError()))
                }
                AppResult.Loading -> Unit
            }
        }
    }
}
