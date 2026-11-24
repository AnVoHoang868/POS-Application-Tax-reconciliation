package com.pos.tax.reconciliation.ui.feature.tax.einvoice.list

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.domain.model.tax.Einvoice
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFilter
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceRegistration
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.RegisterError

/** Trạng thái tải thẻ nghĩa vụ đăng ký; lỗi riêng của thẻ không chặn danh sách. */
sealed interface RegistrationState {
    data object Loading : RegistrationState
    data class Loaded(val registration: EinvoiceRegistration) : RegistrationState
    data object Error : RegistrationState
}

/** Hộp xác nhận đăng ký (W-E6): lỗi hiện ngay trong hộp, đang gửi thì không đóng được. */
data class RegisterDialogState(val loading: Boolean = false, val error: RegisterError? = null)

/** M11-E1: danh sách hóa đơn điện tử (chỉ đọc) và thẻ nghĩa vụ đăng ký. */
data class TaxEinvoiceListUiState(
    val year: Int = 0,
    /** Giờ hiện tại (epoch ms) để phân biệt lần thử tiếp theo ở tương lai hay quá khứ. */
    val nowMillis: Long = 0,
    val access: TaxAccess = TaxAccess(),
    val isOnline: Boolean = true,
    val items: List<Einvoice> = emptyList(),
    val nextCursor: String? = null,
    val statusFilter: EinvoiceDocStatus? = null,
    val kindFilter: EinvoiceKind? = null,
    val kindSheet: Boolean = false,
    /** Chưa gọi hoặc đang tải trang đầu: hiện khung xương. */
    val isLoading: Boolean = false,
    val loaded: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadMoreError: Boolean = false,
    val loadError: TaxLoadError? = null,
    val registration: RegistrationState = RegistrationState.Loading,
    val registerDialog: RegisterDialogState? = null
) {
    val canView: Boolean get() = access.canView
    val canManage: Boolean get() = access.canManage
    val isReadOnly: Boolean get() = access.isReadOnly
    val noPermission: Boolean get() = access.permissionsLoaded && !access.canView

    /** Nút ghi (Đăng ký) bật khi có quyền quản lý, gói còn hạn và có mạng. */
    val writeEnabled: Boolean get() = canManage && !isReadOnly && isOnline

    val filter: EinvoiceFilter get() = EinvoiceFilter(statusFilter, kindFilter)
    val hasFilter: Boolean get() = filter.isActive

    val isEmptyUnfiltered: Boolean get() = loaded && items.isEmpty() && !hasFilter
    val isEmptyFiltered: Boolean get() = loaded && items.isEmpty() && hasFilter
}

sealed interface TaxEinvoiceListUiEvent {
    data object OnScreenResumed : TaxEinvoiceListUiEvent
    data object OnRetry : TaxEinvoiceListUiEvent
    data object OnRefresh : TaxEinvoiceListUiEvent
    data class OnConnectivityChanged(val online: Boolean) : TaxEinvoiceListUiEvent
    data class OnStatusSelected(val status: EinvoiceDocStatus?) : TaxEinvoiceListUiEvent
    data class OnKindSelected(val kind: EinvoiceKind?) : TaxEinvoiceListUiEvent
    data object OnOpenKindSheet : TaxEinvoiceListUiEvent
    data object OnDismissKindSheet : TaxEinvoiceListUiEvent
    data object OnClearFilters : TaxEinvoiceListUiEvent
    data object OnLoadMore : TaxEinvoiceListUiEvent
    data object OnRetryLoadMore : TaxEinvoiceListUiEvent
    data class OnOpenItem(val item: Einvoice) : TaxEinvoiceListUiEvent
    data object OnOpenMissing : TaxEinvoiceListUiEvent
    data object OnOpenSetup : TaxEinvoiceListUiEvent
    data object OnOpenReconcile : TaxEinvoiceListUiEvent
    data object OnRetryRegistration : TaxEinvoiceListUiEvent
    data object OnOpenRegisterDialog : TaxEinvoiceListUiEvent
    data object OnDismissRegisterDialog : TaxEinvoiceListUiEvent
    data object OnConfirmRegister : TaxEinvoiceListUiEvent
}

sealed interface TaxEinvoiceListUiEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : TaxEinvoiceListUiEffect
    data class NavigateToEinvoice(val id: String) : TaxEinvoiceListUiEffect
    data object NavigateToMissing : TaxEinvoiceListUiEffect
    data object NavigateToSetup : TaxEinvoiceListUiEffect
    data object NavigateToReconcile : TaxEinvoiceListUiEffect
}

/** Giá trị hợp lệ của tham số `status` trên route; giá trị lạ hoặc rỗng là "tất cả". */
internal fun statusArg(raw: String?): EinvoiceDocStatus? =
    EinvoiceDocStatus.fromCode(raw).takeIf { it != EinvoiceDocStatus.UNKNOWN }
