package com.pos.tax.reconciliation.ui.feature.pos.cart

import com.pos.tax.reconciliation.domain.model.customer.Customer
import com.pos.tax.reconciliation.domain.model.pos.CartItem
import com.pos.tax.reconciliation.domain.model.pos.ManualDiscount
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** Trạng thái giỏ hàng đang soạn. Mọi số tiền suy ra từ đây chỉ là tạm tính (BR-POS-01). */
data class PosCartState(
    val items: List<CartItem> = emptyList(),
    val customer: Customer? = null,
    /** Mã voucher đã được máy chủ xác nhận hợp lệ cho giỏ hiện tại. */
    val voucherCode: String? = null,
    val voucherDiscount: Long = 0L,
    val manualDiscount: ManualDiscount? = null,
    val loyaltyPoints: Int = 0,
    val note: String = "",
    /** Giỏ thuộc người dùng nào; đổi người đăng nhập thì giỏ cũ bị bỏ. */
    val ownerUserId: String? = null
)

/**
 * Kho giỏ hàng dùng chung giữa màn bán hàng và màn thanh toán. Chỉ giữ trong bộ nhớ: không có giỏ nháp
 * lưu máy (ứng dụng chỉ online, AGENT_FRONTEND quy tắc 6).
 */
@Singleton
class PosCartStore @Inject constructor() {
    private val _state = MutableStateFlow(PosCartState())
    val state: StateFlow<PosCartState> = _state.asStateFlow()

    val current: PosCartState get() = _state.value

    fun update(transform: (PosCartState) -> PosCartState) = _state.update(transform)

    /** Bỏ giỏ khi người dùng khác đăng nhập trên máy. */
    fun ensureOwner(userId: String?) {
        if (_state.value.ownerUserId != userId) _state.value = PosCartState(ownerUserId = userId)
    }

    /** Xóa giỏ (sau khi chốt đơn thành công hoặc người dùng chọn xóa). */
    fun clear() {
        _state.update { PosCartState(ownerUserId = it.ownerUserId) }
    }
}
