package com.pos.tax.reconciliation.ui.feature.staff

import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile

data class StaffListUiState(
    val currentUserRole: UserRole = UserRole.ADMIN,
    val staffList: List<UserProfile> = emptyList(),
    val isLoading: Boolean = false,
    val showInviteDialog: Boolean = false,
    val inviteEmail: String = "",
    val inviteFullName: String = "",
    val inviteRole: UserRole = UserRole.STAFF,
    val isInviting: Boolean = false,
    val inviteEmailError: String? = null
)

sealed interface StaffListUiEvent {
    data object OnRefresh : StaffListUiEvent
    data object OnShowInviteDialog : StaffListUiEvent
    data object OnDismissInviteDialog : StaffListUiEvent
    data class OnInviteEmailChanged(val value: String) : StaffListUiEvent
    data class OnInviteFullNameChanged(val value: String) : StaffListUiEvent
    data class OnInviteRoleChanged(val role: UserRole) : StaffListUiEvent
    data object OnSubmitInvite : StaffListUiEvent
}

sealed interface StaffListUiEffect {
    data class ShowToast(val message: String) : StaffListUiEffect
}
