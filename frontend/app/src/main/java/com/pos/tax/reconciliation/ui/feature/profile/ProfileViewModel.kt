package com.pos.tax.reconciliation.ui.feature.profile

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.onFailure
import com.pos.tax.reconciliation.core.result.onSuccess
import com.pos.tax.reconciliation.core.validation.Validators
import com.pos.tax.reconciliation.domain.model.auth.UpdateProfileParams
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.UpdateProfileUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.UploadAvatarUseCase
import com.pos.tax.reconciliation.domain.usecase.store.GetStoreUseCase
import com.pos.tax.reconciliation.ui.feature.products.form.ProductImageProcessor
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

/** Hồ sơ cá nhân: xem, tự sửa họ tên / số điện thoại / email và đổi ảnh đại diện của người đang đăng nhập. */
@HiltViewModel
class ProfileViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val getCurrentUser: GetCurrentUserUseCase,
    private val getStore: GetStoreUseCase,
    private val updateProfile: UpdateProfileUseCase,
    private val uploadAvatar: UploadAvatarUseCase,
    private val imageProcessor: ProductImageProcessor
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ProfileUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        load()
    }

    fun onEvent(event: ProfileUiEvent) {
        when (event) {
            ProfileUiEvent.OnRetry -> load()
            ProfileUiEvent.OnEditClick -> startEdit()
            ProfileUiEvent.OnCancelEdit -> _uiState.update { it.copy(isEditing = false) }
            ProfileUiEvent.OnSave -> save()
            is ProfileUiEvent.OnNameChanged -> _uiState.update { it.copy(name = event.value, nameError = null) }
            is ProfileUiEvent.OnPhoneChanged -> _uiState.update { it.copy(phone = event.value, phoneError = null) }
            is ProfileUiEvent.OnEmailChanged -> _uiState.update { it.copy(email = event.value, emailError = null) }
            is ProfileUiEvent.OnPasswordChanged ->
                _uiState.update { it.copy(currentPassword = event.value, passwordError = null) }
            is ProfileUiEvent.OnPhotoPicked -> uploadPhoto(event)
        }
    }

    private fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val result = getCurrentUser()) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, profile = result.data) }
                    (getStore() as? AppResult.Success)?.let { store ->
                        _uiState.update { it.copy(storeName = store.data.name) }
                    }
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, error = result.error.message) }
                is AppResult.Loading -> Unit
            }
        }
    }

    private fun startEdit() {
        val profile = _uiState.value.profile ?: return
        _uiState.update {
            it.copy(
                isEditing = true,
                name = profile.fullName,
                phone = profile.phoneNumber.orEmpty(),
                email = profile.email.orEmpty(),
                currentPassword = "",
                nameError = null, phoneError = null, emailError = null, passwordError = null
            )
        }
    }

    private fun save() {
        val s = _uiState.value
        if (!s.isEditing || s.isSaving) return
        val name = s.name.trim()
        val phone = s.phone.trim()
        val email = s.email.trim()
        val nameErr = if (name.length < 2) context.getString(R.string.profile_err_name) else null
        val phoneErr = if (phone.isNotEmpty() && !Validators.isValidPhone(phone)) context.getString(R.string.profile_err_phone) else null
        val emailErr = if (!Validators.isValidEmail(email)) context.getString(R.string.profile_err_email) else null
        val passwordErr = if (s.emailChanged && s.currentPassword.isEmpty()) context.getString(R.string.profile_err_password) else null
        if (nameErr != null || phoneErr != null || emailErr != null || passwordErr != null) {
            _uiState.update {
                it.copy(nameError = nameErr, phoneError = phoneErr, emailError = emailErr, passwordError = passwordErr)
            }
            return
        }
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val params = UpdateProfileParams(
                fullName = name,
                phone = phone,
                email = if (s.emailChanged) email else null,
                currentPassword = if (s.emailChanged) s.currentPassword else null
            )
            updateProfile(params)
                .onSuccess { profile ->
                    _uiState.update { it.copy(isSaving = false, isEditing = false, profile = profile) }
                    _uiEffect.send(ProfileUiEffect.ShowToast(context.getString(R.string.profile_saved)))
                }
                .onFailure { err ->
                    val wrongPassword = (err as? AppError.Api)?.code == "AUTH_INVALID_CREDENTIALS"
                    val duplicated = (err as? AppError.Api)?.code == "EMAIL_ALREADY_USED"
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            passwordError = if (wrongPassword) err.message else it.passwordError,
                            emailError = if (duplicated) err.message else it.emailError
                        )
                    }
                    _uiEffect.send(ProfileUiEffect.ShowToast(err.message))
                }
        }
    }

    private fun uploadPhoto(event: ProfileUiEvent.OnPhotoPicked) {
        if (_uiState.value.isUploadingPhoto) return
        _uiState.update { it.copy(isUploadingPhoto = true) }
        viewModelScope.launch {
            val file = imageProcessor.prepare(event.uri)
            if (file == null) {
                _uiState.update { it.copy(isUploadingPhoto = false) }
                _uiEffect.send(ProfileUiEffect.ShowToast(context.getString(R.string.profile_photo_failed)))
                return@launch
            }
            val result = uploadAvatar(file)
            file.delete()
            result
                .onSuccess { profile ->
                    _uiState.update { it.copy(isUploadingPhoto = false, profile = profile.keepEditedFields(it.profile)) }
                    _uiEffect.send(ProfileUiEffect.ShowToast(context.getString(R.string.profile_photo_updated)))
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isUploadingPhoto = false) }
                    _uiEffect.send(ProfileUiEffect.ShowToast(err.message))
                }
        }
    }

    /** Giữ lại quyền hiệu lực đã nạp từ /auth/me (phản hồi upload không kèm danh sách quyền). */
    private fun UserProfile.keepEditedFields(old: UserProfile?): UserProfile =
        if (old == null) this else copy(permissions = old.permissions)
}
