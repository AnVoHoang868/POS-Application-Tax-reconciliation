package com.pos.tax.reconciliation.ui.feature.pos.voucherpicker

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.domain.model.voucher.AvailableVoucher
import com.pos.tax.reconciliation.ui.feature.vouchers.components.VoucherApplyState

data class VoucherPickerUiState(
    /** Tổng tiền hàng của giỏ lúc mở màn; số giảm ước tính tính trên số này. */
    val orderAmount: Long = 0L,
    /** Mã đang áp dụng cho giỏ (nếu có) để đánh dấu thẻ tương ứng. */
    val currentCode: String? = null,
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val vouchers: List<AvailableVoucher> = emptyList(),
    /** Mã của thẻ đang được máy chủ kiểm tra (chặn chạm lặp). */
    val applyingCode: String? = null,
    /** Ô "nhập mã khác" ở cuối màn. */
    val manual: VoucherApplyState = VoucherApplyState()
) {
    val usable: List<AvailableVoucher> get() = vouchers.filter { it.eligible }
    val locked: List<AvailableVoucher> get() = vouchers.filterNot { it.eligible }
    val isBusy: Boolean get() = applyingCode != null || manual.isChecking
}

sealed interface VoucherPickerUiEvent {
    data object OnRetry : VoucherPickerUiEvent
    data class OnVoucherClick(val voucher: AvailableVoucher) : VoucherPickerUiEvent
    data class OnManualCodeChange(val value: String) : VoucherPickerUiEvent
    data object OnManualApply : VoucherPickerUiEvent
}

sealed interface VoucherPickerUiEffect {
    data class ShowMessage(@StringRes val id: Int) : VoucherPickerUiEffect
    data class ShowToast(val message: String) : VoucherPickerUiEffect
    /** Voucher đã được máy chủ xác nhận và ghi vào giỏ: quay về màn bán hàng. */
    data object Applied : VoucherPickerUiEffect
}
