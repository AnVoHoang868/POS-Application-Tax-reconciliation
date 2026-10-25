package com.pos.tax.reconciliation.domain.model.voucher

enum class DiscountType(val code: String) {
    PERCENT("PERCENT"),
    FIXED_AMOUNT("FIXED_AMOUNT");

    companion object {
        fun fromCode(code: String): DiscountType = entries.firstOrNull { it.code == code } ?: FIXED_AMOUNT
    }
}

enum class VoucherStatus(val code: String) {
    ACTIVE("ACTIVE"),
    INACTIVE("INACTIVE"),
    EXPIRED("EXPIRED");

    companion object {
        fun fromCode(code: String): VoucherStatus = entries.firstOrNull { it.code == code } ?: INACTIVE
    }
}

data class Voucher(
    val id: String,
    val code: String,
    val name: String?,
    val discountType: DiscountType,
    /** PERCENT: 1..100; FIXED_AMOUNT: số tiền đồng. */
    val discountValue: Long,
    val maxDiscountAmount: Long?,
    val minOrderAmount: Long,
    val usageLimit: Int?,
    val perCustomerLimit: Int?,
    val usedCount: Int,
    /** ISO-8601 từ máy chủ. */
    val startDate: String?,
    val endDate: String?,
    val status: VoucherStatus
) {
    /** Đã có lượt dùng: máy chủ khóa mã và loại giảm giá. */
    val isUsed: Boolean get() = usedCount > 0
}

data class VoucherFilter(
    val query: String = "",
    val status: VoucherStatus? = null
)

data class VoucherForm(
    val code: String,
    val name: String?,
    val discountType: DiscountType,
    val discountValue: Long,
    val maxDiscountAmount: Long?,
    val minOrderAmount: Long,
    val usageLimit: Int?,
    val perCustomerLimit: Int?,
    /** ISO-8601 (UTC hoặc có múi giờ). */
    val startDate: String,
    val endDate: String
)

/** Kết quả POST /vouchers/validate. FE chỉ hiển thị, không tự tính giảm giá. */
data class VoucherCheck(
    val valid: Boolean,
    val discountAmount: Long,
    val reason: String?,
    val message: String?,
    val voucherId: String?,
    val code: String?
)

/**
 * Voucher đang hiệu lực kèm kết quả kiểm tra cho giỏ hiện tại (GET /vouchers/available).
 * Số giảm chỉ để hiển thị; số chính thức do POST /vouchers/validate và lúc chốt đơn.
 */
data class AvailableVoucher(
    val id: String,
    val code: String,
    val name: String?,
    val discountType: DiscountType,
    val discountValue: Long,
    val maxDiscountAmount: Long?,
    val minOrderAmount: Long,
    /** ISO-8601 từ máy chủ; null = không hết hạn. */
    val endDate: String?,
    /** Áp dụng được cho giỏ hiện tại. */
    val eligible: Boolean,
    val estimatedDiscount: Long,
    /** Mã lý do khi chưa áp dụng được, ví dụ VOUCHER_MIN_ORDER_NOT_MET. */
    val reason: String?
)
