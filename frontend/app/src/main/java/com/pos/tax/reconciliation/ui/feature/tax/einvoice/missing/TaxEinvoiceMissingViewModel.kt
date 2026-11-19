package com.pos.tax.reconciliation.ui.feature.tax.einvoice.missing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.usecase.tax.GetMissingEinvoicesUseCase
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_YEAR
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.currentTaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.taxAccessFlow
import com.pos.tax.reconciliation.ui.feature.tax.toTaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.validationFields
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

/** M11-E3: hóa đơn bán thiếu hóa đơn điện tử trong một khoảng ngày (tối đa 366 ngày, không ngày tương lai). */
@HiltViewModel
class TaxEinvoiceMissingViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getMissing: GetMissingEinvoicesUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState(savedStateHandle))
    val uiState: StateFlow<TaxEinvoiceMissingUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<TaxEinvoiceMissingUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var started = false
    private var autoLoaded = false
    /** Sau khi mở chi tiết, báo cáo làm mới êm khi quay về (thử lại có thể đã phát hành). */
    private var refreshOnResume = false

    init {
        viewModelScope.launch { permissionChecker.taxAccessFlow().collect { onAccess(it) } }
    }

    private fun initialState(handle: SavedStateHandle): TaxEinvoiceMissingUiState {
        val today = clock.vnToday()
        // Khoảng nhập dở sống qua việc tiến trình bị thu hồi (xoay màn hình không mất kỳ đã chọn).
        val saved = handle.get<String>(KEY_FROM)?.let { VnDate.parse(it) } to handle.get<String>(KEY_TO)?.let { VnDate.parse(it) }
        val (from, to) = if (saved.first != null && saved.second != null) saved.first!! to saved.second!! else defaultRange(handle.get<Int>(ARG_TAX_YEAR), today)
        return TaxEinvoiceMissingUiState(today = today, from = from, to = to, access = permissionChecker.currentTaxAccess())
    }

    private fun onAccess(access: TaxAccess) {
        _uiState.update { it.copy(access = access) }
        if (!access.permissionsLoaded) return
        if (!access.canView) {
            autoLoaded = false
            loadJob?.cancel()
            _uiState.update { it.copy(report = null, isLoading = false, appliedFrom = null, appliedTo = null) }
        } else if (started && !autoLoaded) {
            apply(pullToRefresh = false)
        }
    }

    fun onEvent(event: TaxEinvoiceMissingUiEvent) {
        when (event) {
            TaxEinvoiceMissingUiEvent.OnScreenResumed -> onResumed()
            TaxEinvoiceMissingUiEvent.OnRetry -> if (canCall()) apply(pullToRefresh = false)
            TaxEinvoiceMissingUiEvent.OnRefresh -> if (canCall()) apply(pullToRefresh = true)
            is TaxEinvoiceMissingUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            is TaxEinvoiceMissingUiEvent.OnFromPicked -> setRange(event.date, _uiState.value.to)
            is TaxEinvoiceMissingUiEvent.OnToPicked -> setRange(_uiState.value.from, event.date)
            is TaxEinvoiceMissingUiEvent.OnQuickRange -> {
                val (from, to) = quickRangeOf(event.range, _uiState.value.today)
                setRange(from, to)
                if (_uiState.value.applyEnabled) apply(pullToRefresh = false)
            }
            TaxEinvoiceMissingUiEvent.OnApply -> if (_uiState.value.applyEnabled && canCall()) apply(pullToRefresh = false)
            TaxEinvoiceMissingUiEvent.OnTogglePeriod -> _uiState.update { it.copy(periodOpen = !it.periodOpen) }
            is TaxEinvoiceMissingUiEvent.OnOpenItem -> event.item.einvoiceId?.let {
                refreshOnResume = true
                viewModelScope.launch { _uiEffect.send(TaxEinvoiceMissingUiEffect.NavigateToEinvoice(it)) }
            }
        }
    }

    /** Đổi khoảng ngày. Ngày bắt đầu vượt ngày kết thúc kéo ngày kết thúc theo (bộ chọn đã chặn, đây là lớp phòng thủ). */
    private fun setRange(from: VnDate, to: VnDate) {
        val fixedTo = if (to < from) from else to
        savedStateHandle[KEY_FROM] = from.toIso()
        savedStateHandle[KEY_TO] = fixedTo.toIso()
        _uiState.update { it.copy(from = from, to = fixedTo, serverRangeError = false) }
    }

    private fun onResumed() {
        _uiState.update { it.copy(today = clock.vnToday()) }
        if (!started) {
            started = true
            if (canCall()) apply(pullToRefresh = false)
        } else if (refreshOnResume && canCall()) {
            refreshOnResume = false
            reloadApplied()
        }
    }

    private fun canCall(): Boolean = _uiState.value.let { it.access.permissionsLoaded && it.canView }

    /** Làm mới đúng khoảng ngày của lần tải trước (không lấy ô đang nhập dở). */
    private fun reloadApplied() {
        val s = _uiState.value
        val from = s.appliedFrom ?: return
        val to = s.appliedTo ?: return
        fetch(from, to, pullToRefresh = true)
    }

    private fun apply(pullToRefresh: Boolean) {
        val s = _uiState.value
        if (s.rangeError != null) return
        fetch(s.from, s.to, pullToRefresh)
    }

    /** Tải báo cáo. Lỗi khi đã có dữ liệu và làm mới: giữ dữ liệu cũ; lần đầu: khối lỗi. VALIDATION_FAILED `to` hiện dưới ô. */
    private fun fetch(from: VnDate, to: VnDate, pullToRefresh: Boolean) {
        autoLoaded = true
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update {
                if (pullToRefresh && it.report != null) it.copy(isRefreshing = true, loadError = null)
                else it.copy(isLoading = true, isRefreshing = false, loadError = null, report = null)
            }
            when (val result = getMissing(from, to)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false, isRefreshing = false, report = result.data, loadError = null,
                        appliedFrom = from, appliedTo = to, periodOpen = false
                    )
                }
                is AppResult.Failure -> {
                    val serverTo = "to" in result.error.validationFields()
                    _uiState.update {
                        when {
                            serverTo -> it.copy(isLoading = false, isRefreshing = false, serverRangeError = true, periodOpen = true)
                            it.report != null -> it.copy(isRefreshing = false, isLoading = false)
                            else -> it.copy(isLoading = false, isRefreshing = false, loadError = result.error.toTaxLoadError())
                        }
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private companion object {
        const val KEY_FROM = "einvMissingFrom"
        const val KEY_TO = "einvMissingTo"
    }
}
