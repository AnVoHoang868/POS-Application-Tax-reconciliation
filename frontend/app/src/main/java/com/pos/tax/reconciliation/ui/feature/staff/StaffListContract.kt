package com.pos.tax.reconciliation.ui.feature.staff

import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.staff.PermissionCatalog

data class StaffFormErrors(
    val fullName: String? = null,
    val email: String? = null,
    val username: String? = null,
    val phone: String? = null,
    val password: String? = null
)

sealed interface StaffDialog {
    /** Thêm mới ([editing] = null) hoặc chỉnh sửa một nhân viên. */
    data class Form(
        val editing: UserProfile? = null,
        val fullName: String = "",
        val email: String = "",
        val username: String = "",
        val phone: String = "",
        val role: UserRole = UserRole.STAFF,
        val password: String = "",
        val permissions: Set<String> = emptySet(),
        val usernameEdited: Boolean = false,
        val errors: StaffFormErrors = StaffFormErrors()
    ) : StaffDialog

    data class ResetPassword(
        val user: UserProfile,
        val password: String = "",
        val error: String? = null
    ) : StaffDialog

    /** Khóa nếu người dùng đang ACTIVE, ngược lại mở khóa. */
    data class ConfirmLock(val user: UserProfile) : StaffDialog

    data class ConfirmDelete(val user: UserProfile) : StaffDialog
}

data class StaffListUiState(
    val canManage: Boolean = false,
    val currentUserId: String? = null,
    val staffList: List<UserProfile> = emptyList(),
    val catalog: PermissionCatalog? = null,
    val isLoading: Boolean = false,
    val loadError: String? = null,
    val dialog: StaffDialog? = null,
    val isSubmitting: Boolean = false
)

sealed interface StaffListUiEvent {
    data object OnRefresh : StaffListUiEvent
    data object OnAddClick : StaffListUiEvent
    data class OnEditClick(val user: UserProfile) : StaffListUiEvent
    data class OnLockClick(val user: UserProfile) : StaffListUiEvent
    data class OnResetPasswordClick(val user: UserProfile) : StaffListUiEvent
    data class OnDeleteClick(val user: UserProfile) : StaffListUiEvent
    data object OnDismissDialog : StaffListUiEvent

    data class OnFullNameChanged(val value: String) : StaffListUiEvent
    data class OnEmailChanged(val value: String) : StaffListUiEvent
    data class OnUsernameChanged(val value: String) : StaffListUiEvent
    data class OnPhoneChanged(val value: String) : StaffListUiEvent
    data class OnPasswordChanged(val value: String) : StaffListUiEvent
    data class OnRoleChanged(val role: UserRole) : StaffListUiEvent
    data class OnPermissionToggled(val flag: String) : StaffListUiEvent
    data object OnGeneratePassword : StaffListUiEvent
    data object OnSubmitForm : StaffListUiEvent

    data class OnResetPasswordChanged(val value: String) : StaffListUiEvent
    data object OnGenerateResetPassword : StaffListUiEvent
    data object OnConfirmResetPassword : StaffListUiEvent
    data object OnConfirmLock : StaffListUiEvent
    data object OnConfirmDelete : StaffListUiEvent
}

sealed interface StaffListUiEffect {
    data class ShowToast(val message: String) : StaffListUiEffect
}
