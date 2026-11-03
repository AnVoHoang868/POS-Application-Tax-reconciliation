package com.pos.tax.reconciliation.ui.feature.reconciliation.todo

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconListUseCase
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodDraft
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodFilter
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconErrorMapper
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconPeriod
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

/** Tên đối số của route `recon_todo` (bộ lọc ban đầu từ thẻ ở tổng quan). Không chứa tên đối tác hay số tiền. */
const val ARG_TODO_RESULT = "result"
const val ARG_TODO_STATUS = "status"
const val ARG_TODO_FROM = "from"
const val ARG_TODO_TO = "to"

/**
 * M10-S3 danh sách: giao dịch cần xử lý và đã xử lý, hai tab, lọc theo kết quả và kỳ, phân trang cursor
 * (`total` luôn null nên đếm theo số đã tải). Không ghi tên đối tác hay nội dung vào log.
 */
@HiltViewModel
class ReconTodoViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getList: GetReconListUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ReconTodoUiState(
            permissionsLoaded = permissionChecker.loaded.value,
            canUse = permissionChecker.has(Permissions.RECONCILIATION_MANAGE),
            isReadOnly = permissionChecker.subscriptionReadOnly.value,
            filter = savedStateHandle.get<TodoFilter>(KEY_FILTER) ?: initialFilterFromArgs(),
            today = VnDate.fromMillis(clock.nowMillis())
        )
    )
    val uiState: StateFlow<ReconTodoUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ReconTodoUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var moreJob: Job? = null
    private var resumedOnce = false

    init {
        viewModelScope.launch {
            combine(
                permissionChecker.loaded,
                permissionChecker.permissions,
                permissionChecker.subscriptionReadOnly
            ) { loaded, perms, readOnly -> Triple(loaded, perms, readOnly) }
                .collect { (loaded, perms, readOnly) ->
                    _uiState.update {
                        it.copy(
                            permissionsLoaded = loaded,
                            canUse = Permissions.RECONCILIATION_MANAGE in perms,
                            isReadOnly = readOnly
                        )
                    }
                    val s = _uiState.value
                    if (resumedOnce && loadJob == null && s.permissionsLoaded && s.canUse && s.items.isEmpty() && s.loadError == null) {
                        reload(showSkeleton = true)
                    }
                }
        }
    }

    /** Bộ lọc ban đầu từ đối số route (thẻ tổng quan, màn kết quả nhập): kết quả, tab, kỳ. Không có đối số thì mặc định. */
    private fun initialFilterFromArgs(): TodoFilter {
        val from = VnDate.parse(savedStateHandle.get<String>(ARG_TODO_FROM))
        val to = VnDate.parse(savedStateHandle.get<String>(ARG_TODO_TO))
        val period = if (from != null && to != null && to >= from) PeriodFilter(ReconPeriod.CUSTOM, from, to) else PeriodFilter()
        return TodoFilter(
            result = ResultFilter.parse(savedStateHandle.get<String>(ARG_TODO_RESULT)),
            tab = TodoTab.parse(savedStateHandle.get<String>(ARG_TODO_STATUS)),
            period = period
        )
    }

    fun onEvent(event: ReconTodoUiEvent) {
        when (event) {
            ReconTodoUiEvent.OnScreenResumed -> {
                resumedOnce = true
                _uiState.update { it.copy(today = VnDate.fromMillis(clock.nowMillis())) }
                reload(showSkeleton = false)
            }
            ReconTodoUiEvent.OnRetry -> reload(showSkeleton = true)
            is ReconTodoUiEvent.OnResultFilterSelected -> applyFilter { it.copy(result = event.filter) }
            is ReconTodoUiEvent.OnTabSelected -> applyFilter { it.copy(tab = event.tab) }
            is ReconTodoUiEvent.OnPeriodSelected -> selectPeriod(event.period)
            is ReconTodoUiEvent.OnDraftFromPicked ->
                _uiState.update { it.copy(periodDraft = (it.periodDraft ?: PeriodDraft()).withFrom(event.date)) }
            is ReconTodoUiEvent.OnDraftToPicked ->
                _uiState.update { it.copy(periodDraft = (it.periodDraft ?: PeriodDraft()).withTo(event.date)) }
            ReconTodoUiEvent.OnApplyPeriod -> {
                val draft = _uiState.value.periodDraft
                if (draft != null && draft.canApply) {
                    _uiState.update { it.copy(periodDraft = null) }
                    applyFilter { it.copy(period = PeriodFilter(ReconPeriod.CUSTOM, draft.from, draft.to)) }
                }
            }
            ReconTodoUiEvent.OnDismissPeriodSheet -> _uiState.update { it.copy(periodDraft = null) }
            ReconTodoUiEvent.OnClearFilters -> applyFilter { it.copy(result = ResultFilter.ALL, period = PeriodFilter()) }
            ReconTodoUiEvent.OnLoadMore -> loadMore()
            ReconTodoUiEvent.OnRetryLoadMore -> {
                _uiState.update { it.copy(loadMoreError = false) }
                loadMore()
            }
            is ReconTodoUiEvent.OnItemClicked -> emit(ReconTodoUiEffect.NavigateToDetail(event.id))
            ReconTodoUiEvent.OnImportClicked -> if (_uiState.value.importEnabled) emit(ReconTodoUiEffect.NavigateToImport)
            is ReconTodoUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
        }
    }


    private fun selectPeriod(period: ReconPeriod) {
        if (period == ReconPeriod.CUSTOM) {
            val current = _uiState.value.filter.period
            _uiState.update { it.copy(periodDraft = PeriodDraft(current.customFrom, current.customTo)) }
        } else {
            applyFilter { it.copy(period = PeriodFilter(period)) }
        }
    }

    /** Đổi bộ lọc: về trang đầu, bỏ dữ liệu cũ (khung xương), tải lại. */
    private fun applyFilter(transform: (TodoFilter) -> TodoFilter) {
        _uiState.update { it.copy(filter = transform(it.filter)) }
        savedStateHandle[KEY_FILTER] = _uiState.value.filter
        reload(showSkeleton = true)
    }

    private fun reload(showSkeleton: Boolean) {
        val s = _uiState.value
        if (!s.permissionsLoaded || !s.canUse) return
        loadJob?.cancel()
        moreJob?.cancel()
        val today = VnDate.fromMillis(clock.nowMillis())
        val api = s.filter.toApi(today)
        _uiState.update {
            if (showSkeleton || s.items.isEmpty() || s.planUnsupported) {
                it.copy(
                    loading = true, loadingMore = false, loadError = null, loadMoreError = false,
                    items = emptyList(), nextCursor = null, today = today
                )
            } else {
                it.copy(loadingMore = false, loadError = null, loadMoreError = false, today = today)
            }
        }
        loadJob = viewModelScope.launch {
            when (val result = getList(api, null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        loading = false, items = result.data.items, nextCursor = result.data.nextCursor,
                        loadError = null, planUnsupported = false
                    )
                }
                is AppResult.Failure -> onLoadFailure(result)
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onLoadFailure(result: AppResult.Failure) {
        val failure = ReconErrorMapper.map(result.error)
        when (failure.issue) {
            ReconIssue.ENTITLEMENT_REQUIRED ->
                _uiState.update { it.copy(loading = false, items = emptyList(), nextCursor = null, planUnsupported = true) }
            ReconIssue.PERMISSION_DENIED -> {
                _uiState.update { it.copy(loading = false) }
                _uiEffect.send(ReconTodoUiEffect.Close)
            }
            // Tham số lọc sai (UI đã ràng buộc nên hiếm): thông báo nhẹ và đặt lại bộ lọc mặc định.
            ReconIssue.VALIDATION_OTHER, ReconIssue.VALIDATION_NOTE, ReconIssue.VALIDATION_PAYMENT, ReconIssue.VALIDATION_CATEGORY -> {
                _uiState.update { it.copy(loading = false) }
                _uiEffect.send(ReconTodoUiEffect.ShowMessage(R.string.recon_err_validation))
                if (!_uiState.value.filter.isDefault) applyFilter { it.copy(result = ResultFilter.ALL, period = PeriodFilter()) }
                else _uiState.update { it.copy(loadError = ReconIssue.GENERIC) }
            }
            else -> _uiState.update {
                it.copy(loading = false, items = emptyList(), nextCursor = null, loadError = failure.issue, planUnsupported = false)
            }
        }
    }

    private fun loadMore() {
        val s = _uiState.value
        val cursor = s.nextCursor ?: return
        if (s.loadingMore || s.loading || s.loadMoreError) return
        val api = s.filter.toApi(s.today)
        moreJob = viewModelScope.launch {
            _uiState.update { it.copy(loadingMore = true) }
            when (val result = getList(api, cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(loadingMore = false, items = it.items + result.data.items, nextCursor = result.data.nextCursor)
                }
                is AppResult.Failure -> _uiState.update { it.copy(loadingMore = false, loadMoreError = true) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun emit(effect: ReconTodoUiEffect) {
        _uiEffect.trySend(effect)
    }

    private companion object {
        const val KEY_FILTER = "recon_todo_filter"
    }
}
