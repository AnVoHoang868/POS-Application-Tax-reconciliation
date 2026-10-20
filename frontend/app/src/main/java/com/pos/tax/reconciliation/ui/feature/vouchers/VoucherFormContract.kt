package com.pos.tax.reconciliation.ui.feature.vouchers

import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.voucher.DiscountType
import com.pos.tax.reconciliation.ui.common.FieldError

const val VOUCHER_CODE_MAX_LENGTH = 100
const val VOUCHER_NAME_MAX_LENGTH = 255
const val VOUCHER_MONEY_MAX_LENGTH = 12
const val VOUCHER_LIMIT_MAX_LENGTH = 9
const val VOUCHER_PERCENT_MAX_LENGTH = 3

data class VoucherFormErrors(
    val code: FieldError? = null,
    val value: FieldError? = null,
    val usageLimit: FieldError? = null,
    val perCustomerLimit: FieldError? = null,
    val startDate: FieldError? = null,
    val endDate: FieldError? = null
) {
    val isValid: Boolean
        get() = code == null && value == null && usageLimit == null && perCustomerLimit == null &&
            startDate == null && endDate == null
}

data class VoucherFormUiState(
    val isEdit: Boolean = false,
    /** discount.manual: được tạo và sửa voucher. */
    val canWrite: Boolean = false,
    val isLoading: Boolean = false,
    val loadError: String? = null,
    val isSaving: Boolean = false,
    /** Voucher đã được dùng: máy chủ khóa mã và loại giảm giá. */
    val isLocked: Boolean = false,
    val confirmDelete: Boolean = false,
    val isDeleting: Boolean = false,
    val code: String = "",
    val name: String = "",
    val discountType: DiscountType = DiscountType.PERCENT,
    val value: String = "",
    val maxDiscount: String = "",
    val minOrder: String = "",
    val usageLimit: String = "",
    val perCustomerLimit: String = "",
    /** Mốc ngày của DatePicker (00:00 UTC của ngày chọn). */
    val startPick: Long? = null,
    val endPick: Long? = null,
    /** Ngày gốc từ máy chủ; nếu người dùng không đổi ngày thì gửi lại nguyên giá trị gốc. */
    val originalStartIso: String? = null,
    val originalEndIso: String? = null,
    /** Lỗi hiện ra dưới ô; chỉ điền sau khi người dùng đã chạm vào ô hoặc bấm Lưu. */
    val errors: VoucherFormErrors = VoucherFormErrors()
) {
    /** Chỉ xóa được voucher chưa từng dùng; máy chủ vẫn kiểm tra lại (409 VOUCHER_IN_USE). */
    val canDelete: Boolean
        get() = isEdit && canWrite && !isLocked && !isLoading && !isSaving

    /** Nút Lưu chỉ bật khi toàn bộ dữ liệu hợp lệ (UIRule 3.3). */
    val canSubmit: Boolean
        get() = canWrite && !isSaving && !isLoading && VoucherFormValidator.validate(this).isValid
}

/** Quy tắc kiểm tra form voucher, thuần Kotlin để kiểm thử (khớp ràng buộc của máy chủ). */
object VoucherFormValidator {
    private val CODE_REGEX = Regex("^[A-Za-z0-9_\\-]+$")

    fun validate(s: VoucherFormUiState) = VoucherFormErrors(
        code = code(s.code),
        value = value(s.discountType, s.value),
        usageLimit = limit(s.usageLimit),
        perCustomerLimit = limit(s.perCustomerLimit),
        startDate = if (s.startPick == null) FieldError.Res(R.string.m4_voucher_error_start_required) else null,
        endDate = endDate(s.startPick, s.endPick)
    )

    fun code(value: String): FieldError? = when {
        value.isBlank() -> FieldError.Res(R.string.m4_voucher_error_code_required)
        !CODE_REGEX.matches(value) -> FieldError.Res(R.string.m4_voucher_error_code_format)
        else -> null
    }

    fun value(type: DiscountType, raw: String): FieldError? {
        val number = raw.toLongOrNull() ?: return FieldError.Res(R.string.m4_voucher_error_value_required)
        return when {
            type == DiscountType.PERCENT && number !in 1..100 -> FieldError.Res(R.string.m4_voucher_error_percent_range)
            number < 1 -> FieldError.Res(R.string.m4_voucher_error_value_min)
            else -> null
        }
    }

    /** Để trống = không giới hạn; có giá trị thì phải từ 1 trở lên. */
    fun limit(raw: String): FieldError? {
        if (raw.isBlank()) return null
        val number = raw.toLongOrNull() ?: return FieldError.Res(R.string.m4_voucher_error_limit_min)
        return if (number < 1) FieldError.Res(R.string.m4_voucher_error_limit_min) else null
    }

    fun endDate(startPick: Long?, endPick: Long?): FieldError? = when {
        endPick == null -> FieldError.Res(R.string.m4_voucher_error_end_required)
        startPick != null && endPick < startPick -> FieldError.Res(R.string.m4_voucher_error_date_order)
        else -> null
    }
}

sealed interface VoucherFormUiEvent {
    data object OnRetryLoad : VoucherFormUiEvent
    data class OnCodeChanged(val value: String) : VoucherFormUiEvent
    data class OnNameChanged(val value: String) : VoucherFormUiEvent
    data class OnTypeChanged(val type: DiscountType) : VoucherFormUiEvent
    data class OnValueChanged(val value: String) : VoucherFormUiEvent
    data class OnMaxDiscountChanged(val value: String) : VoucherFormUiEvent
    data class OnMinOrderChanged(val value: String) : VoucherFormUiEvent
    data class OnUsageLimitChanged(val value: String) : VoucherFormUiEvent
    data class OnPerCustomerChanged(val value: String) : VoucherFormUiEvent
    data class OnStartDateChanged(val pickMillis: Long) : VoucherFormUiEvent
    data class OnEndDateChanged(val pickMillis: Long) : VoucherFormUiEvent
    data object OnSubmit : VoucherFormUiEvent
    data object OnRandomCode : VoucherFormUiEvent
    data object OnDeleteClick : VoucherFormUiEvent
    data object OnConfirmDelete : VoucherFormUiEvent
    data object OnDismissDelete : VoucherFormUiEvent
}

sealed interface VoucherFormUiEffect {
    data class ShowToast(val message: String) : VoucherFormUiEffect
    data object Saved : VoucherFormUiEffect
    data object Deleted : VoucherFormUiEffect
}
