package com.pos.tax.reconciliation.ui.feature.store

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.onFailure
import com.pos.tax.reconciliation.core.result.onSuccess
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.validation.Validators
import com.pos.tax.reconciliation.domain.model.store.Store
import com.pos.tax.reconciliation.domain.model.store.UpdateStoreParams
import com.pos.tax.reconciliation.domain.usecase.store.GetStoreUseCase
import com.pos.tax.reconciliation.domain.usecase.store.UpdateStoreUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StoreProfileViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
    private val getStore: GetStoreUseCase,
    private val updateStore: UpdateStoreUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        StoreProfileUiState(canEdit = permissionChecker.has(Permissions.USER_MANAGE))
    )
    val uiState: StateFlow<StoreProfileUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canEdit = permissionChecker.has(Permissions.USER_MANAGE)) }
    }

    private val _uiEffect = Channel<StoreProfileUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            getStore()
                .onSuccess { store -> _uiState.update { it.fill(store).copy(isLoading = false) } }
                .onFailure { err -> _uiState.update { it.copy(isLoading = false, loadError = err.message) } }
        }
    }

    private fun StoreProfileUiState.fill(s: Store) = copy(
        name = s.name, taxCode = s.taxCode.orEmpty(), businessType = s.businessType.orEmpty(),
        taxFilingPeriod = s.taxFilingPeriod, phone = s.phone.orEmpty(), email = s.email.orEmpty(),
        address = s.address.orEmpty(), nameError = null, phoneError = null, emailError = null
    )

    fun onEvent(event: StoreProfileUiEvent) {
        when (event) {
            is StoreProfileUiEvent.OnNameChanged -> _uiState.update { it.copy(name = event.value, nameError = null) }
            is StoreProfileUiEvent.OnTaxCodeChanged -> _uiState.update { it.copy(taxCode = event.value) }
            is StoreProfileUiEvent.OnBusinessTypeChanged -> _uiState.update { it.copy(businessType = event.value) }
            is StoreProfileUiEvent.OnFilingPeriodChanged -> _uiState.update { it.copy(taxFilingPeriod = event.value) }
            is StoreProfileUiEvent.OnPhoneChanged -> _uiState.update { it.copy(phone = event.value, phoneError = null) }
            is StoreProfileUiEvent.OnEmailChanged -> _uiState.update { it.copy(email = event.value, emailError = null) }
            is StoreProfileUiEvent.OnAddressChanged -> _uiState.update { it.copy(address = event.value) }
            StoreProfileUiEvent.OnRetry -> load()
            StoreProfileUiEvent.OnSave -> save()
        }
    }

    private fun save() {
        val s = _uiState.value
        if (!s.canEdit || s.isSaving) return
        val name = s.name.trim()
        val phone = s.phone.trim()
        val email = s.email.trim()
        val nameErr = if (name.length < 2) context.getString(R.string.m1_store_err_name) else null
        val phoneErr = if (phone.isNotEmpty() && !Validators.isValidPhone(phone)) context.getString(R.string.m1_store_err_phone) else null
        val emailErr = if (email.isNotEmpty() && !Validators.isValidEmail(email)) context.getString(R.string.m1_store_err_email) else null
        if (nameErr != null || phoneErr != null || emailErr != null) {
            _uiState.update { it.copy(nameError = nameErr, phoneError = phoneErr, emailError = emailErr) }
            return
        }
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val params = UpdateStoreParams(
                name = name, taxCode = s.taxCode.trim(), businessType = s.businessType.trim(),
                // The server only accepts QUARTER; a store saved earlier as MONTH is corrected on the next save.
                taxFilingPeriod = "QUARTER", phone = phone, email = email, address = s.address.trim()
            )
            updateStore(params)
                .onSuccess { store ->
                    _uiState.update { it.fill(store).copy(isSaving = false) }
                    _uiEffect.send(StoreProfileUiEffect.ShowToast(context.getString(R.string.m1_store_saved)))
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isSaving = false) }
                    _uiEffect.send(StoreProfileUiEffect.ShowToast(err.message))
                }
        }
    }
}
