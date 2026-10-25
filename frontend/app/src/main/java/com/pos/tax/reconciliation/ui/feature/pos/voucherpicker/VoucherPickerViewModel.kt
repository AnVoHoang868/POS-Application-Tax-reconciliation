package com.pos.tax.reconciliation.ui.feature.pos.voucherpicker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.domain.model.pos.CartCalculator
import com.pos.tax.reconciliation.domain.model.voucher.VoucherCheck
import com.pos.tax.reconciliation.domain.usecase.voucher.GetAvailableVouchersUseCase
import com.pos.tax.reconciliation.domain.usecase.voucher.ValidateVoucherUseCase
import com.pos.tax.reconciliation.ui.feature.pos.cart.PosCartStore
import com.pos.tax.reconciliation.ui.feature.vouchers.voucherReasonRes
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
 * Chọn voucher cho giỏ hiện tại. Giỏ lấy từ [PosCartStore] (dùng chung với màn bán hàng) nên màn này
 * không cần tham số điều hướng; chọn xong thì ghi mã và số giảm do máy chủ xác nhận vào chính kho đó.
 */
@HiltViewModel
class VoucherPickerViewModel @Inject constructor(
    private val store: PosCartStore,
    private val getAvailableVouchers: GetAvailableVouchersUseCase,
    private val validateVoucher: ValidateVoucherUseCase
) : ViewModel() {

    private val orderAmount: Long = CartCalculator.estimate(store.current.items).total
    private val customerId: String? = store.current.customer?.id

    private val _uiState = MutableStateFlow(
        VoucherPickerUiState(orderAmount = orderAmount, currentCode = store.current.voucherCode)
    )
    val uiState: StateFlow<VoucherPickerUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<VoucherPickerUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null

    init {
        load(showSpinner = true)
    }

    fun onEvent(event: VoucherPickerUiEvent) {
        when (event) {
            VoucherPickerUiEvent.OnRetry -> load(showSpinner = true)
            is VoucherPickerUiEvent.OnVoucherClick -> if (event.voucher.eligible) applyFromList(event.voucher.code)
            is VoucherPickerUiEvent.OnManualCodeChange -> _uiState.update { it.copy(manual = it.manual.withCode(event.value)) }
            VoucherPickerUiEvent.OnManualApply -> applyManual()
        }
    }

    private fun load(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, loadError = null) }
            when (val result = getAvailableVouchers(orderAmount, customerId)) {
                is AppResult.Success -> _uiState.update { it.copy(isLoading = false, vouchers = result.data) }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.displayMessage) }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Chạm thẻ: máy chủ vẫn kiểm tra lại để lấy số giảm chính thức (danh sách chỉ là ước tính). */
    private fun applyFromList(code: String) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(applyingCode = code) }
        viewModelScope.launch {
            val result = validateVoucher(code, orderAmount, customerId)
            _uiState.update { it.copy(applyingCode = null) }
            when (result) {
                is AppResult.Success -> if (result.data.valid) {
                    accept(code, result.data)
                } else {
                    // Danh sách đã cũ (ví dụ vừa hết lượt): báo lý do và tải lại.
                    send(VoucherPickerUiEffect.ShowMessage(voucherReasonRes(result.data.reason)))
                    load(showSpinner = false)
                }
                is AppResult.Failure -> send(VoucherPickerUiEffect.ShowToast(result.error.displayMessage))
                AppResult.Loading -> Unit
            }
        }
    }

    private fun applyManual() {
        val state = _uiState.value
        if (state.isBusy || !state.manual.canApply) return
        val code = state.manual.code.trim()
        _uiState.update { it.copy(manual = it.manual.checking()) }
        viewModelScope.launch {
            when (val result = validateVoucher(code, orderAmount, customerId)) {
                is AppResult.Success -> if (result.data.valid) {
                    _uiState.update { it.copy(manual = it.manual.copy(isChecking = false)) }
                    accept(code, result.data)
                } else {
                    _uiState.update { it.copy(manual = it.manual.withResult(result.data)) }
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(manual = it.manual.withFailure()) }
                    send(VoucherPickerUiEffect.ShowToast(result.error.displayMessage))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun accept(code: String, check: VoucherCheck) {
        store.update { it.copy(voucherCode = check.code ?: code, voucherDiscount = check.discountAmount) }
        send(VoucherPickerUiEffect.Applied)
    }

    private fun send(effect: VoucherPickerUiEffect) {
        _uiEffect.trySend(effect)
    }
}
