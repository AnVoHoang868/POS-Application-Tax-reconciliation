package com.pos.tax.reconciliation.ui.feature.pos.cart

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.domain.model.customer.Customer
import com.pos.tax.reconciliation.domain.model.pos.CartEstimate
import com.pos.tax.reconciliation.domain.model.pos.CartItem
import com.pos.tax.reconciliation.domain.model.pos.ManualDiscount
import com.pos.tax.reconciliation.domain.model.pos.StockLevel
import com.pos.tax.reconciliation.domain.model.pos.StockShortage
import com.pos.tax.reconciliation.domain.model.product.CatalogProduct
import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig
import com.pos.tax.reconciliation.ui.common.FieldError

/** Hộp thoại hoặc bảng đang mở trên màn bán hàng. */
sealed interface CartSheet {
    data object None : CartSheet
    data object Picker : CartSheet
    data object CustomerPicker : CartSheet
    data object ManualDiscountForm : CartSheet
    data object ConfirmClear : CartSheet

    /** Đổi giá bán của một dòng (cần quyền `price.override`). */
    data class PriceOverride(val lineId: String) : CartSheet

    /** Nhập serial cho một đơn vị hàng có bảo hành. */
    data class Serial(
        val product: CatalogProduct,
        val draft: String = "",
        val error: FieldError? = null
    ) : CartSheet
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
    val sheet: CartSheet = CartSheet.None,
    val canManualDiscount: Boolean = false,
    /** price.override: được đổi giá bán của dòng hàng. */
    val canOverridePrice: Boolean = false,
    /** Sản phẩm trong giỏ vượt tồn bán được theo lần hỏi máy chủ gần nhất, theo mã sản phẩm. */
    val shortages: Map<String, StockShortage> = emptyMap(),
    /** Đang hỏi tồn trước khi sang màn thanh toán. */
    val isCheckingStock: Boolean = false
) {
    val isEmpty: Boolean get() = items.isEmpty()
    val itemCount: Int get() = items.size
}

sealed interface CartUiEvent {
    data object OnOpenPicker : CartUiEvent
    /** [stock]: tồn bán được bảng chọn đã biết; null thì ViewModel tự hỏi máy chủ. */
    data class OnProductPicked(val product: CatalogProduct, val stock: StockLevel? = null) : CartUiEvent
    data class OnBarcodeScanned(val code: String) : CartUiEvent
    data class OnQuantityChanged(val lineId: String, val quantity: Double) : CartUiEvent
    data class OnRemoveLine(val lineId: String) : CartUiEvent

    data class OnPriceOverrideClick(val lineId: String) : CartUiEvent
    data class OnPriceOverrideSet(val lineId: String, val price: Long, val reason: String) : CartUiEvent
    data class OnPriceOverrideClear(val lineId: String) : CartUiEvent

    data class OnSerialChanged(val value: String) : CartUiEvent
    data object OnSerialConfirmed : CartUiEvent

    data object OnCustomerClick : CartUiEvent
    data class OnCustomerPicked(val customer: Customer?) : CartUiEvent

    data object OnVoucherRemove : CartUiEvent

    data object OnManualDiscountClick : CartUiEvent
    data class OnManualDiscountSet(val amount: Long, val reason: String) : CartUiEvent
    data object OnManualDiscountRemove : CartUiEvent

    data class OnLoyaltyPointsChanged(val points: Int) : CartUiEvent

    data object OnClearClick : CartUiEvent
    data object OnConfirmClear : CartUiEvent
    data object OnSheetDismiss : CartUiEvent
    data object OnCheckoutClick : CartUiEvent
}

sealed interface CartUiEffect {
    data class ShowMessage(val message: String) : CartUiEffect
    data class ShowMessageRes(@StringRes val resId: Int) : CartUiEffect
    /** Không đủ hàng: thêm vào giỏ hoặc sang thanh toán bị chặn. */
    data class ShowShortages(val shortages: List<StockShortage>) : CartUiEffect
    data object NavigateToCheckout : CartUiEffect
}
