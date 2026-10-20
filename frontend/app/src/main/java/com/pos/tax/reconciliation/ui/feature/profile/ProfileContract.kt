package com.pos.tax.reconciliation.ui.feature.profile

import android.net.Uri
import com.pos.tax.reconciliation.domain.model.auth.UserProfile

data class ProfileUiState(
    val isLoading: Boolean = true,
    val profile: UserProfile? = null,
    val storeName: String = "",
    val error: String? = null,
    // ---- Chế độ sửa hồ sơ
    val isEditing: Boolean = false,
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val currentPassword: String = "",
    val nameError: String? = null,
    val phoneError: String? = null,
    val emailError: String? = null,
    val passwordError: String? = null,
    val isSaving: Boolean = false,
    val isUploadingPhoto: Boolean = false
) {
    /** Email đã bị sửa so với hồ sơ hiện tại: khi đó máy chủ yêu cầu nhập lại mật khẩu. */
    val emailChanged: Boolean
        get() = profile != null && !email.trim().equals(profile.email.orEmpty(), ignoreCase = true)
}

sealed interface ProfileUiEvent {
    data object OnRetry : ProfileUiEvent
    data object OnEditClick : ProfileUiEvent
    data object OnCancelEdit : ProfileUiEvent
    data object OnSave : ProfileUiEvent
    data class OnNameChanged(val value: String) : ProfileUiEvent
    data class OnPhoneChanged(val value: String) : ProfileUiEvent
    data class OnEmailChanged(val value: String) : ProfileUiEvent
    data class OnPasswordChanged(val value: String) : ProfileUiEvent
    data class OnPhotoPicked(val uri: Uri) : ProfileUiEvent
}

sealed interface ProfileUiEffect {
    data class ShowToast(val message: String) : ProfileUiEffect
}
