package com.pos.tax.reconciliation.ui.feature.pos.cart

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.domain.model.customer.Customer
import com.pos.tax.reconciliation.domain.model.pos.CartEstimate
import com.pos.tax.reconciliation.domain.model.pos.CartItem
import com.pos.tax.reconciliation.domain.model.pos.ManualDiscount
import com.pos.tax.reconciliation.domain.model.product.CatalogProduct
import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig
import com.pos.tax.reconciliation.ui.common.FieldError

/** Hộp thoại hoặc bảng đang mở trên màn bán hàng. */
sealed interface CartSheet {
    data object None : CartSheet
    data object Picker : CartSheet
    data object CustomerPicker : CartSheet
    data object Voucher : CartSheet
    data object ManualDiscountForm : CartSheet
    data object ConfirmClear : CartSheet

    /** Nhập serial cho một đơn vị hàng có bảo hành. */
    data class Serial(
        val product: CatalogProduct,
        val draft: String = "",
        val error: FieldError? = null
    ) : CartSheet

    data class PriceOverrideForm(val lineId: String) : CartSheet
}

data class CartUiState(
    val items: List<CartItem> = emptyList(),
    val estimate: CartEstimate = CartEstimate(0, 0, 0, 0),
    val customer: Customer? = null,
    val voucherCode: String? = null,
    val manualDiscount: ManualDiscount? = null,
    val loyaltyConfig: LoyaltyConfig = LoyaltyConfig.Disabled,
    val loyaltyPoints: Int = 0,
    /** Số điểm tối đa khách đổi được cho giỏ hiện tại. */
    val maxLoyaltyPoints: Int = 0,
    val isValidatingVoucher: Boolean = false,
    val voucherError: String? = null,
    val sheet: CartSheet = CartSheet.None,
    val canOverridePrice: Boolean = false,
    val canManualDiscount: Boolean = false
) {
    val isEmpty: Boolean get() = items.isEmpty()
    val itemCount: Int get() = items.size
}

sealed interface CartUiEvent {
    data object OnOpenPicker : CartUiEvent
    data class OnProductPicked(val product: CatalogProduct) : CartUiEvent
    data class OnBarcodeScanned(val code: String) : CartUiEvent
    data class OnQuantityChanged(val lineId: String, val quantity: Double) : CartUiEvent
    data class OnRemoveLine(val lineId: String) : CartUiEvent

    data class OnSerialChanged(val value: String) : CartUiEvent
    data object OnSerialConfirmed : CartUiEvent

    data object OnCustomerClick : CartUiEvent
    data class OnCustomerPicked(val customer: Customer?) : CartUiEvent

    data object OnVoucherClick : CartUiEvent
    data class OnVoucherApply(val code: String) : CartUiEvent
    data object OnVoucherRemove : CartUiEvent

    data object OnManualDiscountClick : CartUiEvent
    data class OnManualDiscountSet(val amount: Long, val reason: String) : CartUiEvent
    data object OnManualDiscountRemove : CartUiEvent

    data class OnPriceOverrideClick(val lineId: String) : CartUiEvent
    data class OnPriceOverrideSet(val lineId: String, val price: Long, val reason: String) : CartUiEvent
    data class OnPriceOverrideRemove(val lineId: String) : CartUiEvent

    data class OnLoyaltyPointsChanged(val points: Int) : CartUiEvent

    data object OnClearClick : CartUiEvent
    data object OnConfirmClear : CartUiEvent
    data object OnSheetDismiss : CartUiEvent
    data object OnCheckoutClick : CartUiEvent
}

sealed interface CartUiEffect {
    data class ShowMessage(val message: String) : CartUiEffect
    data class ShowMessageRes(@StringRes val resId: Int) : CartUiEffect
    data object NavigateToCheckout : CartUiEffect
}
