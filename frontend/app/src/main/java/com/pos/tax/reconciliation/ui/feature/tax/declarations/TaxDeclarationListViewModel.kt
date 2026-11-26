package com.pos.tax.reconciliation.ui.feature.tax.declarations

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.domain.model.tax.DeclarationFilter
import com.pos.tax.reconciliation.domain.model.tax.DeclarationItem
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodRules
import com.pos.tax.reconciliation.domain.usecase.tax.CreateTaxDeclarationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxDeclarationsUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxSummaryUseCase
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_YEAR
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.currentTaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.taxAccessFlow
import com.pos.tax.reconciliation.ui.feature.tax.toTaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.vnToday
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** M11-S3 danh sách tờ khai (phân trang cursor, lọc theo năm, loại, trạng thái); bảng S3b do [NewDeclarationSheetController]. */
@HiltViewModel
class TaxDeclarationListViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getDeclarations: GetTaxDeclarationsUseCase,
    private val getSummary: GetTaxSummaryUseCase,
    createDeclaration: CreateTaxDeclarationUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState(savedStateHandle))
    val uiState: StateFlow<TaxDeclarationListUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<TaxDeclarationListUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private val sheet = NewDeclarationSheetController(viewModelScope, _uiState, _uiEffect, createDeclaration, { refreshOnResume = true }) { year ->
        loadScope(year)
    }

    private var loadJob: Job? = null
    private var moreJob: Job? = null
    private var started = false
    /** Đã có ít nhất một lần tải kể từ lúc có quyền; mất quyền thì đặt lại để có quyền lại sẽ tải lại. */
    private var autoLoaded = false
    /** Sau khi lập bản nháp, danh sách phải tải lại khi quay về. */
    private var refreshOnResume = false
    /** Các năm đã (đang) tải phạm vi, để không gọi lặp. */
    private val scopeRequested = mutableSetOf<Int>()

    init {
        viewModelScope.launch {
            permissionChecker.taxAccessFlow().collect { access -> onAccess(access) }
        }
    }

    private fun initialState(handle: SavedStateHandle): TaxDeclarationListUiState {
        val today = clock.vnToday()
        // Tham số năm của route: 0 hoặc thiếu nghĩa là năm hiện tại.
        val argYear = handle.get<Int>(ARG_TAX_YEAR)?.takeIf { it > 0 } ?: today.year
        val years = (TaxPeriodRules.selectableYears(today.year) + argYear).distinct().sortedDescending()
        return TaxDeclarationListUiState(year = argYear, years = years, today = today, access = permissionChecker.currentTaxAccess())
    }

    private fun onAccess(access: TaxAccess) {
        _uiState.update { it.copy(access = access) }
        if (!access.permissionsLoaded) return
        if (!access.canView) {
            autoLoaded = false
            loadJob?.cancel()
            moreJob?.cancel()
            scopeRequested.clear()
            _uiState.update { it.copy(items = emptyList(), nextCursor = null, isLoading = false, loaded = false, sheet = null, filterSheet = null, scopeByYear = emptyMap()) }
        } else if (started && !autoLoaded) {
            reload()
        }
    }

    fun onEvent(event: TaxDeclarationListUiEvent) {
        when (event) {
            TaxDeclarationListUiEvent.OnScreenResumed -> onResumed()
            TaxDeclarationListUiEvent.OnRetry -> if (canCall()) reload()
            TaxDeclarationListUiEvent.OnRefresh -> if (canCall()) reload(pullToRefresh = true)
            is TaxDeclarationListUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            is TaxDeclarationListUiEvent.OnYearSelected -> changeFilter(event.year != _uiState.value.year) { it.copy(year = event.year) }
            is TaxDeclarationListUiEvent.OnTypeSelected ->
                changeFilter(event.type != _uiState.value.typeFilter) { it.copy(typeFilter = event.type) }
            is TaxDeclarationListUiEvent.OnStatusSelected ->
                changeFilter(event.status != _uiState.value.statusFilter) { it.copy(statusFilter = event.status) }
            TaxDeclarationListUiEvent.OnClearFilters -> changeFilter(true) { it.copy(typeFilter = null, statusFilter = null) }
            TaxDeclarationListUiEvent.OnLoadMore -> loadMore()
            TaxDeclarationListUiEvent.OnRetryLoadMore -> {
                _uiState.update { it.copy(loadMoreError = false) }
                loadMore()
            }
            is TaxDeclarationListUiEvent.OnOpenItem -> event.item.id?.let {
                viewModelScope.launch { _uiEffect.send(TaxDeclarationListUiEffect.NavigateToDeclaration(it)) }
            }
            is TaxDeclarationListUiEvent.OnOpenFilterSheet -> _uiState.update { it.copy(filterSheet = event.kind) }
            TaxDeclarationListUiEvent.OnDismissFilterSheet -> _uiState.update { it.copy(filterSheet = null) }
            is TaxDeclarationListUiEvent.OnSheet -> sheet.onEvent(event.event)
        }
    }

    private fun onResumed() {
        _uiState.update { it.copy(today = clock.vnToday()) }
        if (!started) {
            started = true
            if (canCall()) reload()
        } else if (refreshOnResume && canCall()) {
            refreshOnResume = false
            reload()
        }
    }

    private fun changeFilter(changed: Boolean, change: (TaxDeclarationListUiState) -> TaxDeclarationListUiState) {
        if (!changed) return
        _uiState.update(change)
        if (canCall()) reload()
    }

    private fun canCall(): Boolean {
        val s = _uiState.value
        return s.access.permissionsLoaded && s.canView
    }

    /** Tải phạm vi hỗ trợ của một năm từ tổng quan thuế (không chặn danh sách; lỗi thì dùng mặc định). */
    private fun loadScope(year: Int) {
        if (!canCall() || year in scopeRequested) return
        scopeRequested += year
        viewModelScope.launch {
            when (val result = getSummary(year)) {
                is AppResult.Success -> _uiState.update { it.copy(scopeByYear = it.scopeByYear + (year to result.data.scope)) }
                is AppResult.Failure -> scopeRequested -= year
                AppResult.Loading -> Unit
            }
        }
    }

    private fun filterOf(s: TaxDeclarationListUiState) = DeclarationFilter(s.year, s.typeFilter, s.statusFilter)

    /** Tải lại từ trang đầu. Lỗi trang đầu thay cả danh sách bằng khối lỗi (không giữ dòng của bộ lọc cũ). */
    private fun reload(pullToRefresh: Boolean = false) {
        autoLoaded = true
        loadScope(_uiState.value.year)
        loadJob?.cancel()
        moreJob?.cancel()
        val filter = filterOf(_uiState.value)
        loadJob = viewModelScope.launch {
            _uiState.update {
                // Kéo làm mới giữ dòng cũ (chỉ hiện chỉ báo kéo); các trường hợp khác bỏ dòng của bộ lọc cũ.
                if (pullToRefresh && it.loaded) it.copy(isRefreshing = true, loadError = null, loadMoreError = false)
                else it.copy(
                    isLoading = true, isRefreshing = false, isLoadingMore = false, loadError = null, loadMoreError = false,
                    items = emptyList(), supersededIds = emptySet(), nextCursor = null, loaded = false
                )
            }
            when (val result = getDeclarations(filter, null)) {
                is AppResult.Success -> {
                    val items = result.data.items.withId()
                    _uiState.update {
                        it.copy(
                            isLoading = false, isRefreshing = false, loaded = true, items = items,
                            supersededIds = supersededIdsOf(items), nextCursor = result.data.nextCursor
                        )
                    }
                }
                is AppResult.Failure -> _uiState.update {
                    // Kéo làm mới thất bại khi đã có dòng: giữ dòng cũ, không thay bằng khối lỗi.
                    if (it.loaded) it.copy(isRefreshing = false)
                    else it.copy(isLoading = false, isRefreshing = false, loadError = result.error.toTaxLoadError())
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun loadMore() {
        val s = _uiState.value
        val cursor = s.nextCursor ?: return
        if (s.isLoadingMore || s.isLoading || s.loadMoreError || !canCall()) return
        val filter = filterOf(s)
        moreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            when (val result = getDeclarations(filter, cursor)) {
                is AppResult.Success -> _uiState.update {
                    val all = it.items + result.data.items.withId()
                    it.copy(isLoadingMore = false, items = all, supersededIds = supersededIdsOf(all), nextCursor = result.data.nextCursor)
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoadingMore = false, loadMoreError = true) }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Danh sách chỉ có tờ khai đã lưu; dòng không có id (không xảy ra) bị bỏ để khóa LazyColumn không trùng. */
    private fun List<DeclarationItem>.withId(): List<DeclarationItem> = filter { it.id != null }
}
