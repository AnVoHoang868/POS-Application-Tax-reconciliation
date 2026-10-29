package com.pos.tax.reconciliation.ui.feature.cashbook

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookErrorCode
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType

/** Tên đối số điều hướng và khóa kết quả của M9. */
const val ARG_EXPENSE_TYPE = "type"
const val ARG_EXPENSE_ID = "expenseId"
const val ARG_CREATE_TYPE = "createType"

/** Khóa kết quả S5 -> S2 qua savedStateHandle của mục back stack: id danh mục vừa tạo. */
const val KEY_CREATED_CATEGORY_ID = "created_category_id"

/**
 * Thông báo "Đã ghi phiếu ... · Xem" chuyển từ form sang danh sách phiếu qua savedStateHandle của mục back stack
 * (không dùng singleton nên không sót lại sau đăng xuất, SEC-M9-06).
 */
@kotlinx.parcelize.Parcelize
data class PostedNotice(val expenseId: String, val code: String, val amount: Long, val type: ExpenseType) : android.os.Parcelable

/** Khóa kết quả form -> danh sách phiếu: [PostedNotice] vừa ghi. */
const val KEY_POSTED_NOTICE = "posted_notice"

/** Trạng thái tải một danh sách phụ (danh mục, tài khoản) của một màn. */
enum class LoadState { Loading, Loaded, Error }

/** Lỗi mạng, hết giờ hoặc không rõ: chưa biết máy chủ đã ghi hay chưa. */
internal fun AppError.isUnknownOutcome(): Boolean = when (this) {
    is AppError.Network, is AppError.Unknown -> true
    is AppError.Api -> httpStatus >= 500
}

/** Thông báo nhẹ cho lỗi tải dữ liệu, theo mã. */
@StringRes
internal fun AppError.loadErrorRes(fallback: Int): Int = when (this) {
    is AppError.Network -> R.string.m9_err_network
    else -> fallback
}

/** Tên trường lỗi `details.fields` của VALIDATION_FAILED (mảng {field, message}); trả về tập tên trường. */
internal fun AppError.validationFields(): Set<String> {
    val api = this as? AppError.Api ?: return emptySet()
    if (api.code != CashbookErrorCode.VALIDATION_FAILED) return emptySet()
    val fields = api.details?.get("fields") as? List<*> ?: return emptySet()
    return fields.mapNotNull { (it as? Map<*, *>)?.get("field") as? String }.map { it.substringAfterLast('.') }.toSet()
}

