package com.pos.tax.reconciliation.ui.feature.tax.overview

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodRules
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxSummaryUseCase
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.currentTaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.messageRes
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

/**
 * M11-S1. Người không có tax.view/tax.manage thấy màn "không có quyền" và KHÔNG có request nào được gửi.
 * Mọi số thuế lấy nguyên từ máy chủ.
 */
@HiltViewModel
class TaxOverviewViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getSummary: GetTaxSummaryUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<TaxOverviewUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<TaxOverviewUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    /** Màn đã hiện ít nhất một lần (OnScreenResumed): quyền nạp muộn (sau am kill) thì tải khi quyền sẵn sàng. */
    private var started = false
    /** Đã có ít nhất một lần tải kể từ lúc có quyền; mất quyền thì đặt lại để có quyền lại sẽ tải lại. */
    private var autoLoaded = false

    init {
        viewModelScope.launch {
            permissionChecker.taxAccessFlow().collect { access -> onAccess(access) }
        }
    }

    private fun initialState(): TaxOverviewUiState {
        val today = clock.vnToday()
        val year = initialYear(savedStateHandle.get<Int>(KEY_OVERVIEW_YEAR), today)
        return TaxOverviewUiState(year = year, years = yearsFor(today.year, year), access = permissionChecker.currentTaxAccess())
    }

    private fun yearsFor(currentYear: Int, selected: Int): List<Int> =
        (TaxPeriodRules.selectableYears(currentYear) + selected).distinct().sortedDescending()

    private fun onAccess(access: TaxAccess) {

        _uiState.update { it.copy(access = access) }
        if (!access.permissionsLoaded) return
        if (!access.canView) {
            autoLoaded = false
            loadJob?.cancel()
            _uiState.update { it.copy(summary = null, isLoading = false, isRefreshing = false) }
        } else if (started && !autoLoaded) {
            // Có quyền (lại): tải lại.
            load()
        }
    }

    fun onEvent(event: TaxOverviewUiEvent) {
        when (event) {
            TaxOverviewUiEvent.OnScreenResumed -> {
                started = true
                if (canCall()) load()
            }
            TaxOverviewUiEvent.OnRetry -> if (canCall()) load()
            is TaxOverviewUiEvent.OnYearSelected -> {
                if (event.year == _uiState.value.year) return
                savedStateHandle[KEY_OVERVIEW_YEAR] = event.year
                // Đổi năm: bỏ số của năm trước, không để nó trông như số năm mới.
                _uiState.update { it.copy(year = event.year, summary = null, loadError = null) }
                if (canCall()) load()
            }
            is TaxOverviewUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            is TaxOverviewUiEvent.OnProfileSaved -> viewModelScope.launch {
                _uiEffect.send(TaxOverviewUiEffect.ShowMessage(R.string.m11_prof_saved, event.year))
            }
            TaxOverviewUiEvent.OnOpenProfile -> viewModelScope.launch {
                _uiEffect.send(TaxOverviewUiEffect.NavigateToProfile(_uiState.value.year))
            }
            TaxOverviewUiEvent.OnOpenDeclarations -> viewModelScope.launch {
                _uiEffect.send(TaxOverviewUiEffect.NavigateToDeclarations(_uiState.value.year))
            }
            is TaxOverviewUiEvent.OnOpenEinvoices -> viewModelScope.launch {
                _uiEffect.send(TaxOverviewUiEffect.NavigateToEinvoices(event.status))
            }
            TaxOverviewUiEvent.OnOpenBooks -> viewModelScope.launch { _uiEffect.send(TaxOverviewUiEffect.NavigateToBooks) }
            TaxOverviewUiEvent.OnOpenEinvoiceMissing -> viewModelScope.launch {
                _uiEffect.send(TaxOverviewUiEffect.NavigateToEinvoiceMissing(_uiState.value.year))
            }
        }
    }

    /** Chỉ gọi API khi quyền đã nạp và có quyền xem. */
    private fun canCall(): Boolean {
        val s = _uiState.value
        return s.access.permissionsLoaded && s.canView
    }

    private fun load() {
        autoLoaded = true
        loadJob?.cancel()
        val year = _uiState.value.year
        loadJob = viewModelScope.launch {
            _uiState.update {
                if (it.summary == null) it.copy(isLoading = true, loadError = null)
                else it.copy(isRefreshing = true)
            }
            when (val result = getSummary(year)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(summary = result.data, isLoading = false, isRefreshing = false, loadError = null)
                }
                is AppResult.Failure -> {
                    val error = result.error.toTaxLoadError()
                    val hadData = _uiState.value.summary != null
                    _uiState.update {
                        it.copy(isLoading = false, isRefreshing = false, loadError = if (hadData) null else error)
                    }
                    // Làm mới thất bại khi đã có dữ liệu: giữ số cũ, báo nhẹ.
                    if (hadData) _uiEffect.send(TaxOverviewUiEffect.ShowMessage(error.messageRes()))
                }
                AppResult.Loading -> Unit
            }
        }
    }
}
