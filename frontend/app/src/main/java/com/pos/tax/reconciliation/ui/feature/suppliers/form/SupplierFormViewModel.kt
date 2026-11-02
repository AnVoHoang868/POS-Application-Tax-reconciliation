package com.pos.tax.reconciliation.ui.feature.suppliers.form

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.validation.Validators
import com.pos.tax.reconciliation.domain.model.supplier.CreateSupplierParams
import com.pos.tax.reconciliation.domain.model.supplier.UpdateSupplierParams
import com.pos.tax.reconciliation.domain.usecase.supplier.CreateSupplierUseCase
import com.pos.tax.reconciliation.domain.usecase.supplier.GetSupplierUseCase
import com.pos.tax.reconciliation.domain.usecase.supplier.UpdateSupplierUseCase
import com.pos.tax.reconciliation.ui.common.FieldError
import com.pos.tax.reconciliation.ui.feature.suppliers.ARG_SUPPLIER_ID
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Số điện thoại nhà cung cấp: 8 đến 15 chữ số, cho phép số bàn và tổng đài (khớp máy chủ). */
private val SUPPLIER_PHONE = Regex("^\\+?[0-9]{8,15}$")

@HiltViewModel
class SupplierFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val getSupplier: GetSupplierUseCase,
    private val createSupplier: CreateSupplierUseCase,
    private val updateSupplier: UpdateSupplierUseCase
) : ViewModel() {

    private val editingId: String? = savedStateHandle.get<String>(ARG_SUPPLIER_ID)?.takeIf { it.isNotBlank() }

    private val _uiState = MutableStateFlow(
        SupplierFormUiState(
            isEdit = editingId != null,
            isLoading = editingId != null,
            canWrite = permissionChecker.has(Permissions.IMPORT_CREATE)
        )
    )
    val uiState: StateFlow<SupplierFormUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canWrite = permissionChecker.has(Permissions.IMPORT_CREATE)) }
    }

    private val _uiEffect = Channel<SupplierFormUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        editingId?.let { load(it) }
    }

    fun onEvent(event: SupplierFormUiEvent) {
        when (event) {
            SupplierFormUiEvent.OnRetryLoad -> editingId?.let { load(it) }
            is SupplierFormUiEvent.OnNameChanged -> change { it.copy(name = event.value, nameError = null) }
            is SupplierFormUiEvent.OnPhoneChanged -> {
                val value = event.value.filter { c -> c.isDigit() || c == '+' || c == ' ' }
                change { it.copy(phone = value, phoneError = phoneErrorOf(value)) }
            }
            is SupplierFormUiEvent.OnEmailChanged -> change {
                it.copy(email = event.value, emailError = emailErrorOf(event.value))
            }
            is SupplierFormUiEvent.OnAddressChanged -> change { it.copy(address = event.value) }
            is SupplierFormUiEvent.OnNoteChanged -> change { it.copy(note = event.value) }
            is SupplierFormUiEvent.OnActiveChanged -> change { it.copy(isActive = event.value) }
            SupplierFormUiEvent.OnSubmit -> submit()
        }
    }

    private fun change(transform: (SupplierFormUiState) -> SupplierFormUiState) = _uiState.update(transform)

    private fun phoneErrorOf(value: String): FieldError? =
        if (value.isBlank() || SUPPLIER_PHONE.matches(value.replace(" ", ""))) null
        else FieldError.Res(R.string.m3_supplier_error_phone_invalid)

    private fun emailErrorOf(value: String): FieldError? =
        if (value.isBlank() || Validators.isValidEmail(value)) null
        else FieldError.Res(R.string.m1_login_error_email_invalid)

    private fun load(id: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getSupplier(id)) {
                is AppResult.Success -> {
                    val s = result.data.supplier
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            name = s.name,
                            phone = s.phone.orEmpty(),
                            email = s.email.orEmpty(),
                            address = s.address.orEmpty(),
                            note = s.note.orEmpty(),
                            isActive = s.isActive
                        )
                    }
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.message) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun submit() {
        val s = _uiState.value
        if (s.isSaving || !s.canWrite) return
        // Kiểm tra lại toàn bộ trước khi gửi.
        val nameError = if (s.name.isBlank()) FieldError.Res(R.string.m3_supplier_error_name_required) else null
        val phoneError = phoneErrorOf(s.phone)
        val emailError = emailErrorOf(s.email)
        if (nameError != null || phoneError != null || emailError != null) {
            _uiState.update { it.copy(nameError = nameError, phoneError = phoneError, emailError = emailError) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val result = if (editingId != null) {
                updateSupplier(
                    editingId,
                    UpdateSupplierParams(
                        name = s.name, phone = s.phone, email = s.email,
                        address = s.address, note = s.note, isActive = s.isActive
                    )
                )
            } else {
                createSupplier(
                    CreateSupplierParams(
                        name = s.name, phone = s.phone, email = s.email, address = s.address, note = s.note
                    )
                )
            }
            when (result) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSaving = false) }
                    _uiEffect.send(SupplierFormUiEffect.Saved(result.data.id))
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isSaving = false) }
                    _uiEffect.send(SupplierFormUiEffect.ShowToast(result.error.displayMessage))
                }
                AppResult.Loading -> Unit
            }
        }
    }
}
