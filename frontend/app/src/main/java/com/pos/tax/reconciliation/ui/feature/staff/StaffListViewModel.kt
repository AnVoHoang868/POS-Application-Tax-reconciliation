package com.pos.tax.reconciliation.ui.feature.staff

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.onFailure
import com.pos.tax.reconciliation.core.result.onSuccess
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.InviteStaffParams
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.InviteStaffUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StaffListViewModel @Inject constructor(
    private val getCurrentUserUseCase: GetCurrentUserUseCase,
    private val inviteStaffUseCase: InviteStaffUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(StaffListUiState())
    val uiState: StateFlow<StaffListUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<StaffListUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        loadData()
    }

    fun onEvent(event: StaffListUiEvent) {
        when (event) {
            StaffListUiEvent.OnRefresh -> loadData()
            StaffListUiEvent.OnShowInviteDialog -> _uiState.update { it.copy(showInviteDialog = true) }
            StaffListUiEvent.OnDismissInviteDialog -> _uiState.update { it.copy(showInviteDialog = false, inviteEmailError = null) }
            is StaffListUiEvent.OnInviteEmailChanged -> _uiState.update { it.copy(inviteEmail = event.value, inviteEmailError = null) }
            is StaffListUiEvent.OnInviteFullNameChanged -> _uiState.update { it.copy(inviteFullName = event.value) }
            is StaffListUiEvent.OnInviteRoleChanged -> _uiState.update { it.copy(inviteRole = event.role) }
            StaffListUiEvent.OnSubmitInvite -> submitInvite()
        }
    }

    private fun loadData() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            getCurrentUserUseCase()
                .onSuccess { profile ->
                    _uiState.update {
                        it.copy(
                            currentUserRole = profile.role,
                            isLoading = false
                        )
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(isLoading = false) }
                }
        }
    }

    private fun submitInvite() {
        val currentState = _uiState.value
        val email = currentState.inviteEmail.trim()
        if (email.isEmpty()) {
            _uiState.update { it.copy(inviteEmailError = "Vui lòng nhập email nhân viên") }
            return
        }

        _uiState.update { it.copy(isInviting = true) }

        viewModelScope.launch {
            val params = InviteStaffParams(
                fullName = currentState.inviteFullName.trim().ifEmpty { email },
                username = email,
                email = email
            )

            inviteStaffUseCase(params)
                .onSuccess { result ->
                    _uiState.update {
                        it.copy(
                            isInviting = false,
                            showInviteDialog = false,
                            inviteEmail = "",
                            inviteFullName = "",
                            inviteRole = UserRole.STAFF
                        )
                    }
                    _uiEffect.send(StaffListUiEffect.ShowToast("Đã gửi lời mời tới $email"))
                }
                .onFailure { error ->
                    _uiState.update { it.copy(isInviting = false) }
                    _uiEffect.send(StaffListUiEffect.ShowToast(error.message))
                }
        }
    }
}
