package com.pos.tax.reconciliation.ui.feature.tax.components

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.TaxWarning

/** Mã cảnh báo đặc biệt: vừa có nhãn riêng, vừa quyết định cách hiển thị ở màn khác. */
const val WARNING_SOURCE_CHANGED = "SOURCE_CHANGED_AFTER_FINALIZE"
const val WARNING_PROVISIONAL_PAID_REQUIRED = "PROVISIONAL_PAID_REQUIRED"
const val WARNING_EXPENSE_EXCEEDS = "EXPENSE_EXCEEDS_REVENUE"
private const val WARNING_EXEMPT_EXCEEDED = "EXEMPT_THRESHOLD_EXCEEDED"
private const val WARNING_OVER_PCT_MAX = "OVER_PCT_MAX"
private const val WARNING_PIT_REDUCTION_LOST = "PIT_REDUCTION_LOST"

/**
 * Bảng tra mã cảnh báo của máy chủ sang chuỗi tiếng Việt (khớp `books/warning_labels.py`). Mã không có trong bảng
 * hiện "Cảnh báo (mã X)", không bỏ qua. Bảng này được test phủ mọi mã backend.
 */
val TAX_WARNING_LABELS: Map<String, Int> = mapOf(
    "NEAR_EXEMPT_THRESHOLD" to R.string.m11_warn_near_exempt_threshold,
    WARNING_EXEMPT_EXCEEDED to R.string.m11_warn_exempt_threshold_exceeded,
    "NEAR_PCT_MAX" to R.string.m11_warn_near_pct_max,
    WARNING_OVER_PCT_MAX to R.string.m11_warn_over_pct_max,
    "PIT_REDUCTION_NEAR_LIMIT" to R.string.m11_warn_pit_reduction_near_limit,
    WARNING_PIT_REDUCTION_LOST to R.string.m11_warn_pit_reduction_lost,
    "NEGATIVE_QUARTER_VAT" to R.string.m11_warn_negative_quarter_vat,
    "NEGATIVE_QUARTER_PIT" to R.string.m11_warn_negative_quarter_pit,
    "NEGATIVE_QUARTER_PROVISIONAL" to R.string.m11_warn_negative_quarter_provisional,
    "NEGATIVE_NET_REVENUE" to R.string.m11_warn_negative_net_revenue,
    "NEGATIVE_NET_COGS" to R.string.m11_warn_negative_net_cogs,
    "UNSUPPORTED_INDUSTRY" to R.string.m11_warn_unsupported_industry,
    "VAT_RATE_UNVERIFIED" to R.string.m11_warn_vat_rate_unverified,
    "VAT_REDUCTION_NOT_APPLIED" to R.string.m11_warn_vat_reduction_not_applied,
    "PROVISIONAL_IS_SUGGESTION" to R.string.m11_warn_provisional_is_suggestion,
    WARNING_PROVISIONAL_PAID_REQUIRED to R.string.m11_warn_provisional_paid_required,
    "SETTLEMENT_NOT_REQUIRED" to R.string.m11_warn_settlement_not_required,
    "YEAR_WITHIN_EXEMPT" to R.string.m11_warn_year_within_exempt,
    "REVENUE_BACK_UNDER_EXEMPT" to R.string.m11_warn_revenue_back_under_exempt,
    "PROFILE_MISSING" to R.string.m11_warn_profile_missing,
    "PRIOR_YEAR_REVENUE_MISSING" to R.string.m11_warn_prior_year_revenue_missing,
    "EINVOICE_REGISTRATION_REQUIRED" to R.string.m11_warn_einvoice_registration_required,
    "EINVOICE_REGISTRATION_OVERDUE" to R.string.m11_warn_einvoice_registration_overdue,
    "EINVOICE_MISSING" to R.string.m11_warn_einvoice_missing,
    "SNAPSHOT_RATE_MISMATCH" to R.string.m11_warn_snapshot_rate_mismatch,
    "EXPENSES_EXCLUDED" to R.string.m11_warn_expenses_excluded,
    "DUPLICATE_DOCUMENT_REF" to R.string.m11_warn_duplicate_document_ref,
    "METHOD_CONFLICT" to R.string.m11_warn_method_conflict,
    WARNING_SOURCE_CHANGED to R.string.m11_warn_source_changed_after_finalize,
    WARNING_EXPENSE_EXCEEDS to R.string.m11_warn_expense_exceeds_revenue,
    "DEDUCTION_OVERLAP_COGS" to R.string.m11_warn_deduction_overlap_cogs,
    "BANK_LINES_UNRESOLVED" to R.string.m11_warn_bank_lines_unresolved,
    "MANUAL_PAYMENTS_UNVERIFIED" to R.string.m11_warn_manual_payments_unverified,
    "OTHER_INCOME_UNCLASSIFIED" to R.string.m11_warn_other_income_unclassified
)

/** Chuỗi của một mã cảnh báo, null nếu chưa biết. */
@StringRes
fun taxWarningLabelRes(code: String): Int? = TAX_WARNING_LABELS[code]

/** Số tiền trong `params` (chuỗi của máy chủ) sang dạng hiển thị; không đọc được thì giữ nguyên. */
private fun String?.asMoneyParam(): String = this?.toLongOrNull()?.let { MoneyInput.format(it) } ?: this.orEmpty()

private fun String?.asDateParam(): String = VnDate.parse(this)?.toDisplay() ?: this.orEmpty()

/** Tham số điền vào chuỗi của mã cảnh báo, đúng thứ tự `%1$s`, `%2$s`. Thuần Kotlin để test. */
fun taxWarningArgs(w: TaxWarning): List<String> {
    val p = w.params
    return when (w.code) {
        WARNING_EXEMPT_EXCEEDED, WARNING_PIT_REDUCTION_LOST -> listOf(p["quarter"] ?: w.quarter?.toString().orEmpty())
        "UNSUPPORTED_INDUSTRY" -> listOf(p["industry_code"].orEmpty(), p["revenue"].asMoneyParam())
        "EINVOICE_REGISTRATION_REQUIRED", "EINVOICE_REGISTRATION_OVERDUE" -> listOf(p["deadline"].asDateParam())
        "EINVOICE_MISSING", "SNAPSHOT_RATE_MISMATCH", "EXPENSES_EXCLUDED" -> listOf(p["count"].orEmpty())
        "DUPLICATE_DOCUMENT_REF" -> listOf(p["document_ref"].orEmpty(), p["count"].orEmpty())
        "BANK_LINES_UNRESOLVED", "MANUAL_PAYMENTS_UNVERIFIED", "OTHER_INCOME_UNCLASSIFIED" ->
            listOf(p["count"].orEmpty(), p["amount"].asMoneyParam())
        else -> emptyList()
    }
}

/** Câu bổ sung "Năm sau bắt buộc theo lợi nhuận" của OVER_PCT_MAX khi máy chủ báo `method_forced_next_year`. */
fun taxWarningHasForcedNextYear(w: TaxWarning): Boolean =
    w.code == WARNING_OVER_PCT_MAX && w.params["method_forced_next_year"] == "true"

/** Có thêm tiền tố "Quý q:" không (EXEMPT_THRESHOLD_EXCEEDED đã nói rõ quý trong câu). */
fun taxWarningNeedsQuarterPrefix(w: TaxWarning): Boolean = w.quarter != null && w.code != WARNING_EXEMPT_EXCEEDED && w.code != WARNING_PIT_REDUCTION_LOST
