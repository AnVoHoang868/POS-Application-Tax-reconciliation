package com.pos.tax.reconciliation.ui.feature.vouchers

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.domain.model.voucher.Voucher
import com.pos.tax.reconciliation.domain.model.voucher.VoucherStatus

data class VoucherListUiState(
    /** discount.manual: được tạo, sửa, bật/tắt voucher. */
    val canManage: Boolean = false,
    val query: String = "",
    /** null = tất cả. */
    val status: VoucherStatus? = null,
    val vouchers: List<Voucher> = emptyList(),
    val nextCursor: String? = null,
    val total: Long? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadError: String? = null,
    /** Id voucher đang được bật/tắt, để khóa công tắc tránh bấm đúp. */
    val togglingId: String? = null
) {
    val hasActiveFilter: Boolean get() = query.isNotBlank() || status != null
}

sealed interface VoucherListUiEvent {
    data object OnScreenResumed : VoucherListUiEvent
    data object OnRefresh : VoucherListUiEvent
    data class OnQueryChanged(val value: String) : VoucherListUiEvent
    data class OnStatusSelected(val status: VoucherStatus?) : VoucherListUiEvent
    data object OnLoadMore : VoucherListUiEvent
    data class OnToggle(val voucher: Voucher) : VoucherListUiEvent
}

sealed interface VoucherListUiEffect {
    data class ShowToast(val message: String) : VoucherListUiEffect
    data class ShowMessage(@StringRes val id: Int) : VoucherListUiEffect
}
