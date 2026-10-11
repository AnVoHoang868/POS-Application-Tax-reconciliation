package com.pos.tax.reconciliation.ui.feature.store

data class StoreProfileUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    /** user.manage: được sửa thông tin cửa hàng. */
    val canEdit: Boolean = false,
    val loadError: String? = null,
    val name: String = "",
    val taxCode: String = "",
    val businessType: String = "",
    val taxFilingPeriod: String = "QUARTER",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val nameError: String? = null,
    val phoneError: String? = null,
    val emailError: String? = null
)

sealed interface StoreProfileUiEvent {
    data class OnNameChanged(val value: String) : StoreProfileUiEvent
    data class OnTaxCodeChanged(val value: String) : StoreProfileUiEvent
    data class OnBusinessTypeChanged(val value: String) : StoreProfileUiEvent
    data class OnFilingPeriodChanged(val value: String) : StoreProfileUiEvent
    data class OnPhoneChanged(val value: String) : StoreProfileUiEvent
    data class OnEmailChanged(val value: String) : StoreProfileUiEvent
    data class OnAddressChanged(val value: String) : StoreProfileUiEvent
    data object OnSave : StoreProfileUiEvent
    data object OnRetry : StoreProfileUiEvent
}

sealed interface StoreProfileUiEffect {
    data class ShowToast(val message: String) : StoreProfileUiEffect
}
