package com.pos.tax.reconciliation.ui.feature.customers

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
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.core.validation.Validators
import com.pos.tax.reconciliation.domain.model.customer.CreateCustomerParams
import com.pos.tax.reconciliation.domain.model.customer.UpdateCustomerParams
import com.pos.tax.reconciliation.domain.usecase.customer.CreateCustomerUseCase
import com.pos.tax.reconciliation.domain.usecase.customer.GetCustomerUseCase
import com.pos.tax.reconciliation.domain.usecase.customer.UpdateCustomerUseCase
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

private const val KEY_NEW_ID = "new_customer_id"
private const val CODE_PHONE_USED = "CUSTOMER_PHONE_USED"
private const val CODE_DUPLICATE_REQUEST = "DUPLICATE_REQUEST"

@HiltViewModel
class CustomerFormViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val getCustomer: GetCustomerUseCase,
    private val createCustomer: CreateCustomerUseCase,
    private val updateCustomer: UpdateCustomerUseCase
) : ViewModel() {

    private val editingId: String? = savedStateHandle.get<String>(ARG_CUSTOMER_ID)?.takeIf { it.isNotBlank() }

    private val _uiState = MutableStateFlow(
        CustomerFormUiState(
            isEdit = editingId != null,
            isLoading = editingId != null,
            canWrite = permissionChecker.has(Permissions.SALE_CREATE)
        )
    )
    val uiState: StateFlow<CustomerFormUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canWrite = permissionChecker.has(Permissions.SALE_CREATE)) }
    }

    private val _uiEffect = Channel<CustomerFormUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        editingId?.let { load(it) }
    }

    /**
     * Id tạo mới sinh một lần rồi giữ trong SavedStateHandle: gửi lại sau lỗi mạng hoặc sau khi
     * tiến trình bị hệ thống thu hồi vẫn dùng cùng id nên không tạo ra khách hàng thứ hai.
     */
    private fun newCustomerId(): String =
        savedStateHandle.get<String>(KEY_NEW_ID) ?: UuidV7.generate().also { savedStateHandle[KEY_NEW_ID] = it }

    fun onEvent(event: CustomerFormUiEvent) {
        when (event) {
            CustomerFormUiEvent.OnRetryLoad -> editingId?.let { load(it) }
            is CustomerFormUiEvent.OnNameChanged -> change {
                it.copy(name = event.value, nameError = null)
            }
            is CustomerFormUiEvent.OnPhoneChanged -> {
                val value = event.value.filter { c -> c.isDigit() || c == '+' || c == ' ' }
                change { it.copy(phone = value, phoneError = phoneErrorOf(value)) }
            }
            is CustomerFormUiEvent.OnEmailChanged -> change {
                it.copy(email = event.value, emailError = emailErrorOf(event.value))
            }
            is CustomerFormUiEvent.OnAddressChanged -> change { it.copy(address = event.value) }
            is CustomerFormUiEvent.OnNoteChanged -> change { it.copy(note = event.value) }
            is CustomerFormUiEvent.OnActiveChanged -> change { it.copy(isActive = event.value) }
            CustomerFormUiEvent.OnSubmit -> submit()
        }
    }

    private fun change(transform: (CustomerFormUiState) -> CustomerFormUiState) = _uiState.update(transform)

    private fun phoneErrorOf(value: String): FieldError? =
        if (value.isBlank() || Validators.isValidPhone(value)) null else FieldError.Res(R.string.m1_error_phone_invalid)

    private fun emailErrorOf(value: String): FieldError? =
        if (value.isBlank() || Validators.isValidEmail(value)) null else FieldError.Res(R.string.m1_login_error_email_invalid)

    private fun load(id: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getCustomer(id)) {
                is AppResult.Success -> {
                    val c = result.data.customer
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            name = c.name,
                            phone = c.phone.orEmpty(),
                            email = c.email.orEmpty(),
                            address = c.address.orEmpty(),
                            note = c.note.orEmpty(),
                            isActive = c.isActive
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
        val nameError = if (s.name.isBlank()) FieldError.Res(R.string.m4_customer_error_name_required) else null
        val phoneError = phoneErrorOf(s.phone)
        val emailError = emailErrorOf(s.email)
        if (nameError != null || phoneError != null || emailError != null) {
            _uiState.update { it.copy(nameError = nameError, phoneError = phoneError, emailError = emailError) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val result = if (editingId != null) {
                updateCustomer(
                    editingId,
                    UpdateCustomerParams(
                        name = s.name, phone = s.phone, email = s.email,
                        address = s.address, note = s.note, isActive = s.isActive
                    )
                )
            } else {
                createCustomer(
                    CreateCustomerParams(
                        id = newCustomerId(), name = s.name, phone = s.phone,
                        email = s.email, address = s.address, note = s.note
                    )
                )
            }
            when (result) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSaving = false) }
                    _uiEffect.send(CustomerFormUiEffect.Saved(result.data.id))
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isSaving = false) }
                    when (result.error.apiCode) {
                        CODE_PHONE_USED -> _uiState.update {
                            it.copy(phoneError = FieldError.Res(R.string.m4_customer_error_phone_used))
                        }
                        // Cùng id nhưng nội dung khác: sinh id mới để lần lưu sau là một yêu cầu mới.
                        CODE_DUPLICATE_REQUEST -> {
                            if (editingId == null) savedStateHandle[KEY_NEW_ID] = UuidV7.generate()
                            _uiEffect.send(CustomerFormUiEffect.ShowToast(result.error.displayMessage))
                        }
                        else -> _uiEffect.send(CustomerFormUiEffect.ShowToast(result.error.displayMessage))
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }
}
