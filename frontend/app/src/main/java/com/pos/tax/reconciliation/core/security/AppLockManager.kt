package com.pos.tax.reconciliation.core.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private val Context.lockDataStore: DataStore<Preferences> by preferencesDataStore(name = "pos_app_lock")

enum class PinCheck { OK, WRONG, TOO_MANY_ATTEMPTS }

data class AppLockState(
    val loaded: Boolean = false,
    val pinSet: Boolean = false,
    val biometricEnabled: Boolean = false,
    val locked: Boolean = false,
    val failedAttempts: Int = 0
)

/**
 * Khóa ứng dụng cục bộ (BR-SEC-07): không thay thế đăng nhập, token vẫn do máy chủ quản lý.
 * PIN gắn với phiên: đăng xuất thì xóa PIN. Sai [MAX_ATTEMPTS] lần thì yêu cầu đăng xuất.
 */
@Singleton
class AppLockManager @Inject constructor(
    @ApplicationContext context: Context,
    tokenManager: TokenManager
) {
    private val store = context.lockDataStore
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(AppLockState())
    val state: StateFlow<AppLockState> = _state.asStateFlow()
    private var backgroundedAt: Long? = null

    init {
        scope.launch {
            val prefs = store.data.first()
            val pinSet = prefs[KEY_PIN] != null
            // Khởi động lạnh khi đã có PIN: khóa ngay.
            _state.update {
                it.copy(loaded = true, pinSet = pinSet, biometricEnabled = prefs[KEY_BIO] == true, locked = pinSet)
            }
            tokenManager.accessTokenFlow.collect { token -> if (token == null) reset() }
        }
    }

    fun onBackground(now: Long = System.currentTimeMillis()) {
        backgroundedAt = now
    }

    fun onForeground(now: Long = System.currentTimeMillis()) {
        if (LockPolicy.shouldLock(_state.value.pinSet, backgroundedAt, now)) {
            _state.update { it.copy(locked = true) }
        }
        backgroundedAt = null
    }

    suspend fun setPin(pin: String, biometric: Boolean): Boolean {
        if (!PinHasher.isValidPin(pin)) return false
        store.edit {
            it[KEY_PIN] = PinHasher.hash(pin)
            it[KEY_BIO] = biometric
        }
        _state.update { it.copy(pinSet = true, biometricEnabled = biometric, locked = false, failedAttempts = 0) }
        return true
    }

    suspend fun verifyPin(pin: String): PinCheck {
        val stored = store.data.first()[KEY_PIN] ?: return PinCheck.WRONG
        if (PinHasher.verify(pin, stored)) {
            _state.update { it.copy(locked = false, failedAttempts = 0) }
            return PinCheck.OK
        }
        val attempts = _state.value.failedAttempts + 1
        _state.update { it.copy(failedAttempts = attempts) }
        return if (attempts >= MAX_ATTEMPTS) PinCheck.TOO_MANY_ATTEMPTS else PinCheck.WRONG
    }

    /** Gọi sau khi sinh trắc xác thực thành công. */
    fun unlockWithBiometric() {
        _state.update { it.copy(locked = false, failedAttempts = 0) }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        store.edit { it[KEY_BIO] = enabled }
        _state.update { it.copy(biometricEnabled = enabled) }
    }

    /** Tắt khóa ứng dụng (người gọi đã xác nhận PIN hiện tại). */
    suspend fun disable() = reset()

    suspend fun reset() {
        store.edit { it.clear() }
        backgroundedAt = null
        _state.update { AppLockState(loaded = true) }
    }

    companion object {
        const val MAX_ATTEMPTS = 5
        private val KEY_PIN = stringPreferencesKey("pin_hash")
        private val KEY_BIO = booleanPreferencesKey("biometric_enabled")
    }
}
