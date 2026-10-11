package com.pos.tax.reconciliation.ui.feature.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.security.AppLockManager
import com.pos.tax.reconciliation.core.security.AppLockState
import com.pos.tax.reconciliation.core.security.PinCheck
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.domain.usecase.auth.LogoutUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppLockViewModel @Inject constructor(
    private val manager: AppLockManager,
    tokenManager: TokenManager,
    private val logoutUseCase: LogoutUseCase
) : ViewModel() {

    val lockState: StateFlow<AppLockState> = manager.state

    val isLoggedIn: StateFlow<Boolean> = tokenManager.accessTokenFlow
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _setupDismissed = MutableStateFlow(false)
    val setupDismissed: StateFlow<Boolean> = _setupDismissed.asStateFlow()

    fun dismissSetup() {
        _setupDismissed.value = true
    }

    fun verifyPin(pin: String, onResult: (PinCheck) -> Unit) {
        viewModelScope.launch { onResult(manager.verifyPin(pin)) }
    }

    fun onBiometricSuccess() = manager.unlockWithBiometric()

    fun setPin(pin: String, biometric: Boolean, onDone: (Boolean) -> Unit) {
        viewModelScope.launch { onDone(manager.setPin(pin, biometric)) }
    }

    fun setBiometric(enabled: Boolean) {
        viewModelScope.launch { manager.setBiometricEnabled(enabled) }
    }

    /** Tắt khóa sau khi xác nhận PIN hiện tại. */
    fun disable(currentPin: String, onResult: (PinCheck) -> Unit) {
        viewModelScope.launch {
            val check = manager.verifyPin(currentPin)
            if (check == PinCheck.OK) manager.disable()
            onResult(check)
        }
    }

    /** Đổi PIN sau khi xác nhận PIN hiện tại. */
    fun changePin(currentPin: String, newPin: String, biometric: Boolean, onResult: (PinCheck) -> Unit) {
        viewModelScope.launch {
            val check = manager.verifyPin(currentPin)
            if (check == PinCheck.OK) manager.setPin(newPin, biometric)
            onResult(check)
        }
    }

    fun logout() {
        viewModelScope.launch { logoutUseCase() }
    }
}
