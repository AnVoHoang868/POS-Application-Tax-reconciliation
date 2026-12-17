package com.pos.tax.reconciliation.ui.feature.tax.einvoice.reconcile

import com.pos.tax.reconciliation.domain.model.tax.ReconciliationReport
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError

/** M11 SePay: đối chiếu doanh thu POS với hóa đơn điện tử đã phát hành trong một quý. */
data class TaxEinvoiceReconcileUiState(
    val access: TaxAccess = TaxAccess(),
    val isOnline: Boolean = true,
    val year: Int = 0,
    val quarter: Int = 1,
    /** Các năm chọn được, mới nhất trước. */
    val years: List<Int> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: TaxLoadError? = null,
    val report: ReconciliationReport? = null,
    /** Nhà cung cấp hóa đơn của cửa hàng; null khi chưa tải được (dùng nhãn trung tính). */
    val providerCode: String? = null
) {
    val canView: Boolean get() = access.canView
    val noPermission: Boolean get() = access.permissionsLoaded && !access.canView

    /** Danh sách bị cắt: tổng hóa đơn và chênh lệch chưa biết, không được tự tính. */
    val totalsUnknown: Boolean get() = report?.let { it.truncated && it.einvoiceTotal == null } ?: false
}

sealed interface TaxEinvoiceReconcileUiEvent {
    data class OnSelectYear(val year: Int) : TaxEinvoiceReconcileUiEvent
    data class OnSelectQuarter(val quarter: Int) : TaxEinvoiceReconcileUiEvent
    data object OnRetryLoad : TaxEinvoiceReconcileUiEvent
    data class OnOpenEinvoice(val id: String) : TaxEinvoiceReconcileUiEvent
    data class OnConnectivityChanged(val online: Boolean) : TaxEinvoiceReconcileUiEvent
    data object OnBack : TaxEinvoiceReconcileUiEvent
}

sealed interface TaxEinvoiceReconcileUiEffect {
    data object NavigateBack : TaxEinvoiceReconcileUiEffect
    data class NavigateToEinvoice(val id: String) : TaxEinvoiceReconcileUiEffect
}
