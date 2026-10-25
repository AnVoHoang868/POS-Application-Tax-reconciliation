package com.pos.tax.reconciliation.data.remote.dto.voucher

import com.pos.tax.reconciliation.domain.model.voucher.AvailableVoucher
import com.pos.tax.reconciliation.domain.model.voucher.DiscountType
import com.pos.tax.reconciliation.domain.model.voucher.Voucher
import com.pos.tax.reconciliation.domain.model.voucher.VoucherCheck
import com.pos.tax.reconciliation.domain.model.voucher.VoucherStatus
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class VoucherDto(
    @Json(name = "id") val id: String,
    @Json(name = "code") val code: String,
    @Json(name = "name") val name: String? = null,
    @Json(name = "discount_type") val discountType: String,
    @Json(name = "discount_value") val discountValue: Long,
    @Json(name = "max_discount_amount") val maxDiscountAmount: Long? = null,
    @Json(name = "min_order_amount") val minOrderAmount: Long = 0L,
    @Json(name = "usage_limit") val usageLimit: Int? = null,
    @Json(name = "per_customer_limit") val perCustomerLimit: Int? = null,
    @Json(name = "used_count") val usedCount: Int = 0,
    @Json(name = "start_date") val startDate: String? = null,
    @Json(name = "end_date") val endDate: String? = null,
    @Json(name = "status") val status: String = "ACTIVE"
) {
    fun toDomain() = Voucher(
        id = id, code = code, name = name,
        discountType = DiscountType.fromCode(discountType),
        discountValue = discountValue,
        maxDiscountAmount = maxDiscountAmount,
        minOrderAmount = minOrderAmount,
        usageLimit = usageLimit,
        perCustomerLimit = perCustomerLimit,
        usedCount = usedCount,
        startDate = startDate,
        endDate = endDate,
        status = VoucherStatus.fromCode(status)
    )
}

@JsonClass(generateAdapter = true)
data class VoucherCreateDto(
    @Json(name = "code") val code: String,
    @Json(name = "name") val name: String? = null,
    @Json(name = "discount_type") val discountType: String,
    @Json(name = "discount_value") val discountValue: Long,
    @Json(name = "max_discount_amount") val maxDiscountAmount: Long? = null,
    @Json(name = "min_order_amount") val minOrderAmount: Long = 0L,
    @Json(name = "usage_limit") val usageLimit: Int? = null,
    @Json(name = "per_customer_limit") val perCustomerLimit: Int? = null,
    @Json(name = "start_date") val startDate: String,
    @Json(name = "end_date") val endDate: String
)

@JsonClass(generateAdapter = true)
data class VoucherValidateRequestDto(
    @Json(name = "code") val code: String,
    @Json(name = "order_amount") val orderAmount: Long,
    @Json(name = "customer_id") val customerId: String? = null
)

@JsonClass(generateAdapter = true)
data class VoucherValidateResponseDto(
    @Json(name = "valid") val valid: Boolean = false,
    @Json(name = "discount_amount") val discountAmount: Long = 0L,
    @Json(name = "reason") val reason: String? = null,
    @Json(name = "message") val message: String? = null,
    @Json(name = "voucher_id") val voucherId: String? = null,
    @Json(name = "code") val code: String? = null
) {
    fun toDomain() = VoucherCheck(
        valid = valid, discountAmount = discountAmount, reason = reason,
        message = message, voucherId = voucherId, code = code
    )
}

/** Một dòng của GET /vouchers/available: chỉ gồm trường dùng cho bảng chọn, không có thông tin quản trị. */
@JsonClass(generateAdapter = true)
data class AvailableVoucherDto(
    @Json(name = "id") val id: String,
    @Json(name = "code") val code: String,
    @Json(name = "name") val name: String? = null,
    @Json(name = "discount_type") val discountType: String,
    @Json(name = "discount_value") val discountValue: Long,
    @Json(name = "max_discount_amount") val maxDiscountAmount: Long? = null,
    @Json(name = "min_order_amount") val minOrderAmount: Long = 0L,
    @Json(name = "end_date") val endDate: String? = null,
    @Json(name = "eligible") val eligible: Boolean = false,
    @Json(name = "estimated_discount") val estimatedDiscount: Long = 0L,
    @Json(name = "reason") val reason: String? = null
) {
    fun toDomain() = AvailableVoucher(
        id = id, code = code, name = name,
        discountType = DiscountType.fromCode(discountType),
        discountValue = discountValue,
        maxDiscountAmount = maxDiscountAmount,
        minOrderAmount = minOrderAmount,
        endDate = endDate,
        eligible = eligible,
        estimatedDiscount = estimatedDiscount,
        reason = reason
    )
}
