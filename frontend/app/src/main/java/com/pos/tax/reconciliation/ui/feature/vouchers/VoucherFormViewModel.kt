package com.pos.tax.reconciliation.ui.feature.vouchers

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.voucher.DiscountType
import com.pos.tax.reconciliation.domain.model.voucher.VoucherForm
import com.pos.tax.reconciliation.domain.usecase.voucher.CreateVoucherUseCase
import com.pos.tax.reconciliation.domain.usecase.voucher.DeleteVoucherUseCase
import com.pos.tax.reconciliation.domain.usecase.voucher.GetVoucherUseCase
import com.pos.tax.reconciliation.domain.usecase.voucher.UpdateVoucherUseCase
import com.pos.tax.reconciliation.ui.common.FieldError
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val ARG_VOUCHER_ID = "voucherId"

private const val CODE_USED = "VOUCHER_CODE_USED"
private const val FIELD_LOCKED = "VOUCHER_FIELD_LOCKED"
private const val IN_USE = "VOUCHER_IN_USE"

/** Bỏ O, 0, I, 1 cho khỏi nhầm khi đọc mã. */
private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

@HiltViewModel
class VoucherFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val getVoucher: GetVoucherUseCase,
    private val createVoucher: CreateVoucherUseCase,
    private val updateVoucher: UpdateVoucherUseCase,
    private val deleteVoucher: DeleteVoucherUseCase
) : ViewModel() {

    private val editingId: String? = savedStateHandle.get<String>(ARG_VOUCHER_ID)?.takeIf { it.isNotBlank() }

    private val _uiState = MutableStateFlow(
        VoucherFormUiState(
            isEdit = editingId != null,
            isLoading = editingId != null,
            canWrite = permissionChecker.has(Permissions.DISCOUNT_MANUAL)
        )
    )
    val uiState: StateFlow<VoucherFormUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canWrite = permissionChecker.has(Permissions.DISCOUNT_MANUAL)) }
    }

    private val _uiEffect = Channel<VoucherFormUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        editingId?.let { load(it) }
    }

    fun onEvent(event: VoucherFormUiEvent) {
        when (event) {
            VoucherFormUiEvent.OnRetryLoad -> editingId?.let { load(it) }
            is VoucherFormUiEvent.OnCodeChanged -> {
                if (_uiState.value.isLocked) return
                val code = event.value.uppercase().filter { it.isLetterOrDigit() || it == '_' || it == '-' }
                change { it.copy(code = code, errors = it.errors.copy(code = VoucherFormValidator.code(code))) }
            }
            is VoucherFormUiEvent.OnNameChanged -> change { it.copy(name = event.value) }
            is VoucherFormUiEvent.OnTypeChanged -> {
                if (_uiState.value.isLocked) return
                change {
                    val next = it.copy(discountType = event.type, maxDiscount = if (event.type == DiscountType.PERCENT) it.maxDiscount else "")
                    // Đổi loại thì khoảng giá trị hợp lệ đổi theo: kiểm tra lại ô giá trị nếu đã nhập.
                    next.copy(
                        errors = next.errors.copy(
                            value = if (next.value.isEmpty()) null else VoucherFormValidator.value(event.type, next.value)
                        )
                    )
                }
            }
            is VoucherFormUiEvent.OnValueChanged -> {
                val value = event.value.filter(Char::isDigit)
                change { it.copy(value = value, errors = it.errors.copy(value = VoucherFormValidator.value(it.discountType, value))) }
            }
            is VoucherFormUiEvent.OnMaxDiscountChanged -> change { it.copy(maxDiscount = event.value.filter(Char::isDigit)) }
            is VoucherFormUiEvent.OnMinOrderChanged -> change { it.copy(minOrder = event.value.filter(Char::isDigit)) }
            is VoucherFormUiEvent.OnUsageLimitChanged -> {
                val value = event.value.filter(Char::isDigit)
                change { it.copy(usageLimit = value, errors = it.errors.copy(usageLimit = VoucherFormValidator.limit(value))) }
            }
            is VoucherFormUiEvent.OnPerCustomerChanged -> {
                val value = event.value.filter(Char::isDigit)
                change { it.copy(perCustomerLimit = value, errors = it.errors.copy(perCustomerLimit = VoucherFormValidator.limit(value))) }
            }
            is VoucherFormUiEvent.OnStartDateChanged -> change {
                it.copy(
                    startPick = event.pickMillis,
                    errors = it.errors.copy(
                        startDate = null,
                        // Ngày bắt đầu đổi có thể làm ngày kết thúc (đã chọn) thành sai thứ tự.
                        endDate = if (it.endPick == null) it.errors.endDate else VoucherFormValidator.endDate(event.pickMillis, it.endPick)
                    )
                )
            }
            is VoucherFormUiEvent.OnEndDateChanged -> change {
                it.copy(
                    endPick = event.pickMillis,
                    errors = it.errors.copy(endDate = VoucherFormValidator.endDate(it.startPick, event.pickMillis))
                )
            }
            VoucherFormUiEvent.OnSubmit -> submit()
            VoucherFormUiEvent.OnRandomCode -> {
                val suffix = (1..4).map { CODE_ALPHABET.random() }.joinToString("")
                onEvent(VoucherFormUiEvent.OnCodeChanged("KM$suffix"))
            }
            VoucherFormUiEvent.OnDeleteClick -> if (_uiState.value.canDelete) change { it.copy(confirmDelete = true) }
            VoucherFormUiEvent.OnDismissDelete -> if (!_uiState.value.isDeleting) change { it.copy(confirmDelete = false) }
            VoucherFormUiEvent.OnConfirmDelete -> delete()
        }
    }

    private fun change(transform: (VoucherFormUiState) -> VoucherFormUiState) = _uiState.update(transform)

    private fun load(id: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getVoucher(id)) {
                is AppResult.Success -> {
                    val v = result.data
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isLocked = v.isUsed,
                            code = v.code,
                            name = v.name.orEmpty(),
                            discountType = v.discountType,
                            value = v.discountValue.toString(),
                            maxDiscount = v.maxDiscountAmount?.toString().orEmpty(),
                            minOrder = if (v.minOrderAmount > 0) v.minOrderAmount.toString() else "",
                            usageLimit = v.usageLimit?.toString().orEmpty(),
                            perCustomerLimit = v.perCustomerLimit?.toString().orEmpty(),
                            startPick = IsoDate.toPickerMillis(v.startDate),
                            endPick = IsoDate.toPickerMillis(v.endDate),
                            originalStartIso = v.startDate,
                            originalEndIso = v.endDate
                        )
                    }
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.message) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun delete() {
        val id = editingId ?: return
        val s = _uiState.value
        if (s.isDeleting || !s.canDelete) return
        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            when (val result = deleteVoucher(id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isDeleting = false, confirmDelete = false) }
                    _uiEffect.send(VoucherFormUiEffect.Deleted)
                }
                is AppResult.Failure -> {
                    // Voucher đã được dùng (có thể ở máy khác): khóa form, chỉ còn cách tắt.
                    val inUse = result.error.apiCode == IN_USE
                    _uiState.update { it.copy(isDeleting = false, confirmDelete = false, isLocked = it.isLocked || inUse) }
                    _uiEffect.send(VoucherFormUiEffect.ShowToast(result.error.displayMessage))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun submit() {
        val s = _uiState.value
        if (s.isSaving || !s.canWrite) return
        val errors = VoucherFormValidator.validate(s)
        if (!errors.isValid) {
            _uiState.update { it.copy(errors = errors) }
            return
        }
        val startPick = checkNotNull(s.startPick)
        val endPick = checkNotNull(s.endPick)
        val form = VoucherForm(
            code = s.code.trim(),
            name = s.name.trim().ifEmpty { null },
            discountType = s.discountType,
            discountValue = s.value.toLong(),
            maxDiscountAmount = if (s.discountType == DiscountType.PERCENT) s.maxDiscount.toLongOrNull() else null,
            minOrderAmount = s.minOrder.toLongOrNull() ?: 0L,
            usageLimit = s.usageLimit.toIntOrNull(),
            perCustomerLimit = s.perCustomerLimit.toIntOrNull(),
            startDate = if (startPick == IsoDate.toPickerMillis(s.originalStartIso)) s.originalStartIso!!
            else IsoDate.startOfPickedDay(startPick),
            endDate = if (endPick == IsoDate.toPickerMillis(s.originalEndIso)) s.originalEndIso!!
            else IsoDate.endOfPickedDay(endPick)
        )
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val result = if (editingId != null) updateVoucher(editingId, form) else createVoucher(form)
            when (result) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSaving = false) }
                    _uiEffect.send(VoucherFormUiEffect.Saved)
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isSaving = false) }
                    when (result.error.apiCode) {
                        CODE_USED -> _uiState.update {
                            it.copy(errors = it.errors.copy(code = FieldError.Res(R.string.m4_voucher_error_code_used)))
                        }
                        FIELD_LOCKED -> {
                            // Voucher vừa được dùng ở máy khác: khóa ô và báo người dùng.
                            _uiState.update { it.copy(isLocked = true) }
                            _uiEffect.send(VoucherFormUiEffect.ShowToast(result.error.displayMessage))
                        }
                        else -> _uiEffect.send(VoucherFormUiEffect.ShowToast(result.error.displayMessage))
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }
}
