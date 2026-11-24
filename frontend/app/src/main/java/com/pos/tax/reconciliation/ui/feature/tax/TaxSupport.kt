package com.pos.tax.reconciliation.ui.feature.tax

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.TaxErrorCode
import kotlinx.coroutines.flow.combine

/** Tên đối số điều hướng và khóa kết quả của M11. */
const val ARG_TAX_YEAR = "year"
const val ARG_TAX_DECLARATION_ID = "declarationId"
const val ARG_TAX_PREVIEW_TYPE = "type"
const val ARG_TAX_PREVIEW_NO = "no"

/** Tham số tùy chọn của route chi tiết: thông báo một lần khi vừa mở ([DeclarationNotice.code]). */
const val ARG_TAX_NOTICE = "notice"

/** Khóa kết quả S2 -> S1 qua savedStateHandle của mục back stack: năm hồ sơ vừa lưu. */
const val KEY_TAX_PROFILE_SAVED_YEAR = "tax_profile_saved_year"

/** Lý do một lần tải thất bại (chặn hiển thị khi chưa có dữ liệu). */
enum class TaxLoadError { Network, RuleSetMissing, Entitlement, Generic }

private const val CODE_ENTITLEMENT_REQUIRED = "ENTITLEMENT_REQUIRED"

/** Phân loại lỗi tải theo mã; lỗi 401/403 chung do bộ xử lý toàn cục lo, ở đây chỉ chọn cách hiển thị. */
fun AppError.toTaxLoadError(): TaxLoadError = when (this) {
    is AppError.Network -> TaxLoadError.Network
    is AppError.Api -> when {
        code == TaxErrorCode.TAX_RULE_SET_MISSING || code == TaxErrorCode.TAX_RULE_SET_AMBIGUOUS -> TaxLoadError.RuleSetMissing
        code == CODE_ENTITLEMENT_REQUIRED -> TaxLoadError.Entitlement
        else -> TaxLoadError.Generic
    }
    else -> TaxLoadError.Generic
}

@StringRes
fun TaxLoadError.messageRes(): Int = when (this) {
    TaxLoadError.Network -> R.string.m11_err_network
    TaxLoadError.RuleSetMissing -> R.string.m11_err_rule_set_missing
    TaxLoadError.Entitlement -> R.string.m11_entitlement_message
    TaxLoadError.Generic -> R.string.m11_err_generic
}

/** Lỗi nhẹ (Snackbar) khi thao tác thất bại, theo mã/loại lỗi. */
@StringRes
fun AppError.toTaxMessageRes(): Int = when {
    this is AppError.Network && isTimeout -> R.string.m11_err_timeout
    this is AppError.Network -> R.string.m11_err_network
    this is AppError.Api && code == TaxErrorCode.PERMISSION_DENIED -> R.string.m11_permission_denied_snack
    else -> toTaxLoadError().messageRes()
}

/** Tên trường lỗi `details.fields` của VALIDATION_FAILED (mảng {field, message}), chỉ phần cuối của đường dẫn. */
fun AppError.validationFields(): Set<String> {
    val api = this as? AppError.Api ?: return emptySet()
    if (api.code != TaxErrorCode.VALIDATION_FAILED) return emptySet()
    val fields = api.details?.get("fields") as? List<*> ?: return emptySet()
    return fields.mapNotNull { (it as? Map<*, *>)?.get("field") as? String }.map { it.substringAfterLast('.') }.toSet()
}

/** `details.<key>` dạng chuỗi (declaration_id, reason...), null nếu không có. */
fun AppError.detailString(key: String): String? =
    ((this as? AppError.Api)?.details?.get(key) as? String)?.takeIf { it.isNotBlank() }

/** Quyền và gói của người dùng hiện tại, gom một chỗ cho ViewModel của cả ba màn. */
data class TaxAccess(
    val permissionsLoaded: Boolean = false,
    val canView: Boolean = false,
    val canManage: Boolean = false,
    val isReadOnly: Boolean = false
)

fun PermissionChecker.currentTaxAccess(): TaxAccess = TaxAccess(
    permissionsLoaded = loaded.value,
    canView = canViewTax(),
    canManage = canManageTax(),
    isReadOnly = subscriptionReadOnly.value
)

/** Luồng quyền/gói; phát lại mỗi khi cờ quyền, tình trạng nạp hoặc thuê bao đổi. */
fun PermissionChecker.taxAccessFlow() =
    combine(loaded, permissions, subscriptionReadOnly) { _, _, _ -> currentTaxAccess() }

/** Năm hiện tại theo giờ Việt Nam. */
fun AppClock.vnToday(): VnDate = VnDate.fromMillis(nowMillis())
