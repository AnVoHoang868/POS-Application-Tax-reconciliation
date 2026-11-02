package com.pos.tax.reconciliation.ui.feature.vouchers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.voucher.VoucherFilter
import com.pos.tax.reconciliation.domain.model.voucher.VoucherStatus
import com.pos.tax.reconciliation.domain.usecase.voucher.GetVouchersUseCase
import com.pos.tax.reconciliation.domain.usecase.voucher.SetVoucherStatusUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class VoucherListViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getVouchers: GetVouchersUseCase,
    private val setStatus: SetVoucherStatusUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        VoucherListUiState(canManage = permissionChecker.has(Permissions.DISCOUNT_MANUAL))
    )
    val uiState: StateFlow<VoucherListUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canManage = permissionChecker.has(Permissions.DISCOUNT_MANUAL)) }
    }

    private val _uiEffect = Channel<VoucherListUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var firstLoadDone = false

    fun onEvent(event: VoucherListUiEvent) {
        when (event) {
            VoucherListUiEvent.OnScreenResumed -> {
                reload(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            VoucherListUiEvent.OnRefresh -> reload(showSpinner = true)
            is VoucherListUiEvent.OnQueryChanged -> {
                _uiState.update { it.copy(query = event.value) }
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    reload(showSpinner = false)
                }
            }
            is VoucherListUiEvent.OnStatusSelected -> {
                _uiState.update { it.copy(status = event.status) }
                reload(showSpinner = true)
            }
            VoucherListUiEvent.OnLoadMore -> loadMore()
            is VoucherListUiEvent.OnToggle -> toggle(event)
        }
    }

    private fun filterOf(state: VoucherListUiState) = VoucherFilter(state.query, state.status)

    private fun reload(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, isLoadingMore = false, loadError = null) }
            when (val result = getVouchers(filterOf(_uiState.value), null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        vouchers = result.data.items,
                        nextCursor = result.data.nextCursor,
                        total = result.data.total
                    )
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.message) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun loadMore() {
        val state = _uiState.value
        val cursor = state.nextCursor ?: return
        if (state.isLoadingMore || state.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            when (val result = getVouchers(filterOf(state), cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        vouchers = it.vouchers + result.data.items,
                        nextCursor = result.data.nextCursor
                    )
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isLoadingMore = false) }
                    _uiEffect.send(VoucherListUiEffect.ShowToast(result.error.message))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    /** ACTIVE <-> INACTIVE. Voucher hết hạn (EXPIRED) không bật lại được từ đây: phải sửa ngày kết thúc. */
    private fun toggle(event: VoucherListUiEvent.OnToggle) {
        val state = _uiState.value
        val voucher = event.voucher
        if (!state.canManage || state.togglingId != null || voucher.status == VoucherStatus.EXPIRED) return
        val target = if (voucher.status == VoucherStatus.ACTIVE) VoucherStatus.INACTIVE else VoucherStatus.ACTIVE
        viewModelScope.launch {
            _uiState.update { it.copy(togglingId = voucher.id) }
            when (val result = setStatus(voucher.id, target)) {
                is AppResult.Success -> {
                    _uiState.update { s ->
                        s.copy(
                            togglingId = null,
                            vouchers = s.vouchers.map { if (it.id == voucher.id) result.data else it }
                        )
                    }
                    val message = if (target == VoucherStatus.ACTIVE) R.string.m4_voucher_toggled_on else R.string.m4_voucher_toggled_off
                    _uiEffect.send(VoucherListUiEffect.ShowMessage(message))
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(togglingId = null) }
                    _uiEffect.send(VoucherListUiEffect.ShowToast(result.error.message))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}
