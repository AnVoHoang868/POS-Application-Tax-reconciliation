package com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.domain.model.tax.AccountSelection
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceRegistration
import com.pos.tax.reconciliation.domain.model.tax.ProviderAccount
import com.pos.tax.reconciliation.domain.model.tax.SetupStatus
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.SetupError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.allowsCredentialEntry

/** Giới hạn độ dài khớp máy chủ (`client_id` 200, `client_secret` 500). */
const val CLIENT_ID_MAX = 200
const val CLIENT_SECRET_MAX = 500

/**
 * M11 SePay: kết nối hóa đơn điện tử. [clientSecret] chỉ sống trong ô nhập: bị xóa ngay khi gửi (thành công hay
 * lỗi), không đưa vào SavedStateHandle, không ghi log. Đừng in cả state ra log.
 */
data class TaxEinvoiceSetupUiState(
    val access: TaxAccess = TaxAccess(),
    val isOnline: Boolean = true,
    val isLoading: Boolean = true,
    val loadError: TaxLoadError? = null,
    val registration: EinvoiceRegistration? = null,
    val clientId: String = "",
    val clientSecret: String = "",
    val secretVisible: Boolean = false,
    val isSaving: Boolean = false,
    val isDeleting: Boolean = false,
    val isSelecting: Boolean = false,
    /** Lỗi của lần nhập khóa hoặc chọn tài khoản gần nhất, hiện trong màn. */
    val formError: SetupError? = null,
    val accounts: List<ProviderAccount> = emptyList(),
    val selectedAccountId: String? = null,
    val selectedTemplateKey: String? = null,
    /** Hạn ngạch còn lại (GET /usage hoặc provider-accounts); null là chưa biết. */
    val quotaRemaining: Int? = null,
    val confirmDelete: Boolean = false
) {
    val canView: Boolean get() = access.canView
    val canManage: Boolean get() = access.canManage
    val noPermission: Boolean get() = access.permissionsLoaded && !access.canView
    val setup get() = registration?.setup
    val status: SetupStatus get() = setup?.status ?: SetupStatus.NOT_CONNECTED
    val isBusy: Boolean get() = isSaving || isDeleting || isSelecting

    /** Ô nhập khóa: cần quyền quản lý và trạng thái cho phép nhập. */
    val showCredentialForm: Boolean get() = canManage && (setup?.allowsCredentialEntry() ?: false)

    val canSave: Boolean
        get() = showCredentialForm && isOnline && !isBusy && clientId.isNotBlank() && clientSecret.isNotBlank()

    /** Xóa khóa khi đang có khóa đã lưu. */
    val canDelete: Boolean get() = canManage && setup?.credentialsSaved == true && isOnline && !isBusy

    val showSelection: Boolean get() = canManage && status == SetupStatus.NEEDS_SELECTION && accounts.isNotEmpty()

    /** Lựa chọn hoàn chỉnh (tài khoản và mẫu/ký hiệu) hoặc null khi chưa chọn đủ. */
    val selection: AccountSelection?
        get() {
            val account = accounts.firstOrNull { it.id == selectedAccountId } ?: return null
            val template = account.templates.firstOrNull { it.key == selectedTemplateKey } ?: return null
            return AccountSelection(account.id, template.templateCode, template.invoiceSeries)
        }

    val canConfirmSelection: Boolean get() = showSelection && selection != null && isOnline && !isBusy
}

sealed interface TaxEinvoiceSetupUiEvent {
    data class OnClientIdChanged(val value: String) : TaxEinvoiceSetupUiEvent
    data class OnSecretChanged(val value: String) : TaxEinvoiceSetupUiEvent
    data object OnToggleSecretVisible : TaxEinvoiceSetupUiEvent
    data object OnSaveCredentials : TaxEinvoiceSetupUiEvent
    data object OnAskDelete : TaxEinvoiceSetupUiEvent
    data object OnDismissDelete : TaxEinvoiceSetupUiEvent
    data object OnConfirmDelete : TaxEinvoiceSetupUiEvent
    data class OnSelectAccount(val accountId: String) : TaxEinvoiceSetupUiEvent
    data class OnSelectTemplate(val templateKey: String) : TaxEinvoiceSetupUiEvent
    data object OnConfirmSelection : TaxEinvoiceSetupUiEvent
    data object OnRefresh : TaxEinvoiceSetupUiEvent
    data object OnOpenSetupUrl : TaxEinvoiceSetupUiEvent
    data class OnConnectivityChanged(val online: Boolean) : TaxEinvoiceSetupUiEvent
    data object OnBack : TaxEinvoiceSetupUiEvent
}

sealed interface TaxEinvoiceSetupUiEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : TaxEinvoiceSetupUiEffect

    /** Liên kết https tới trang đăng ký của SePay (đã kiểm tra scheme). */
    data class OpenUrl(val url: String) : TaxEinvoiceSetupUiEffect
    data object NavigateBack : TaxEinvoiceSetupUiEffect
}
