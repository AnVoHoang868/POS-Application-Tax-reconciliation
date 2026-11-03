package com.pos.tax.reconciliation.ui.feature.reconciliation.common

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveAction

/** Kiểu hiển thị của nhãn kết quả (thiết kế M10 mục 2.3). UNMATCHED KHÔNG đỏ: trung tính đậm kèm nhãn chữ (đã chốt). */
enum class ResultStyle { SUCCESS, WARNING, STRONG_NEUTRAL, NEUTRAL }

/** Chuỗi tiếng Việt và kiểu hiển thị cho kết quả, hành động, lý do. Thuần Kotlin (trả id chuỗi) để kiểm thử. */
object ReconLabels {

    @StringRes
    fun resultRes(result: ReconResult): Int = when (result) {
        ReconResult.MATCHED -> R.string.recon_result_matched
        ReconResult.MANUAL_CONFIRMED -> R.string.recon_result_manual_confirmed
        ReconResult.UNDERPAID -> R.string.recon_result_underpaid
        ReconResult.OVERPAID -> R.string.recon_result_overpaid
        ReconResult.UNMATCHED -> R.string.recon_result_unmatched
        ReconResult.DUPLICATE -> R.string.recon_result_duplicate
        ReconResult.UNKNOWN -> R.string.recon_result_unknown
    }

    fun resultStyle(result: ReconResult): ResultStyle = when (result) {
        ReconResult.MATCHED, ReconResult.MANUAL_CONFIRMED -> ResultStyle.SUCCESS
        ReconResult.UNDERPAID, ReconResult.OVERPAID -> ResultStyle.WARNING
        ReconResult.UNMATCHED -> ResultStyle.STRONG_NEUTRAL
        ReconResult.DUPLICATE, ReconResult.UNKNOWN -> ResultStyle.NEUTRAL
    }

    @StringRes
    fun actionRes(action: ResolveAction): Int = when (action) {
        ResolveAction.MATCH_TO_PAYMENT -> R.string.recon_action_match
        ResolveAction.RECORD_OTHER_INCOME -> R.string.recon_action_other_income
        ResolveAction.REFUND_CUSTOMER -> R.string.recon_action_refund
        ResolveAction.COLLECT_REMAINDER -> R.string.recon_action_collect_remainder
        ResolveAction.IGNORE -> R.string.recon_action_ignore
    }

    @StringRes
    fun actionDescRes(action: ResolveAction): Int = when (action) {
        ResolveAction.MATCH_TO_PAYMENT -> R.string.recon_action_match_desc
        ResolveAction.RECORD_OTHER_INCOME -> R.string.recon_action_other_income_desc
        ResolveAction.REFUND_CUSTOMER -> R.string.recon_action_refund_desc
        ResolveAction.COLLECT_REMAINDER -> R.string.recon_action_collect_remainder_desc
        ResolveAction.IGNORE -> R.string.recon_action_ignore_desc
    }

    /** Lý do chưa khớp (`discrepancy_reason`). Null nếu không có lý do hoặc mã chưa biết (không hiện mã thô). */
    @StringRes
    fun reasonRes(code: String?): Int? = when (code?.trim()?.uppercase()) {
        "NO_CODE" -> R.string.recon_reason_no_code
        "AMBIGUOUS_CODE" -> R.string.recon_reason_ambiguous_code
        "MULTIPLE_CODES" -> R.string.recon_reason_multiple_codes
        "EXPIRED_PAYMENT" -> R.string.recon_reason_expired_payment
        "NOT_PENDING" -> R.string.recon_reason_not_pending
        "ACCOUNT_MISMATCH" -> R.string.recon_reason_account_mismatch
        "ALREADY_SETTLED" -> R.string.recon_reason_already_settled
        else -> null
    }

    /** Nhãn phụ trên thẻ danh sách cho các lý do cần chú ý (thiết kế 5.1 mục 6). */
    @StringRes
    fun reasonBadgeRes(code: String?): Int? = when (code?.trim()?.uppercase()) {
        "EXPIRED_PAYMENT" -> R.string.recon_badge_expired_payment
        "AMBIGUOUS_CODE" -> R.string.recon_badge_ambiguous_code
        "MULTIPLE_CODES" -> R.string.recon_badge_multiple_codes
        else -> null
    }

    /** Trạng thái hóa đơn của khoản liên quan. Mã lạ thì null. */
    @StringRes
    fun invoiceStatusRes(code: String?): Int? = when (code?.trim()?.uppercase()) {
        "PENDING_PAYMENT" -> R.string.recon_invoice_pending_payment
        "COMPLETED" -> R.string.recon_invoice_completed
        "CANCELLED" -> R.string.recon_invoice_cancelled
        "EXPIRED" -> R.string.recon_invoice_expired
        else -> null
    }

    /** Lý do hành động xử lý bị chặn hoặc lỗi, thành chuỗi tiếng Việt riêng cho từng mã (không dùng thông báo của máy chủ). */
    @StringRes
    fun issueRes(issue: ReconIssue): Int = when (issue) {
        ReconIssue.NETWORK -> R.string.recon_err_network
        ReconIssue.GENERIC -> R.string.recon_err_generic
        ReconIssue.UNKNOWN_OUTCOME -> R.string.recon_det_net_error
        ReconIssue.ENTITLEMENT_REQUIRED -> R.string.recon_plan_unsupported_title
        ReconIssue.SUBSCRIPTION_READ_ONLY -> R.string.recon_banner_read_only
        ReconIssue.PERMISSION_DENIED -> R.string.recon_common_no_permission
        ReconIssue.NOT_FOUND -> R.string.recon_err_not_found
        ReconIssue.VALIDATION_NOTE -> R.string.recon_det_err_note_short
        ReconIssue.VALIDATION_PAYMENT -> R.string.recon_det_err_pick_suggestion
        ReconIssue.VALIDATION_CATEGORY -> R.string.recon_det_err_pick_category
        ReconIssue.VALIDATION_OTHER -> R.string.recon_err_validation
        ReconIssue.ALREADY_RESOLVED -> R.string.recon_err_already_resolved
        ReconIssue.NOT_ALLOWED -> R.string.recon_err_not_allowed
        ReconIssue.AMOUNT_MISMATCH -> R.string.recon_err_amount_mismatch_generic
        ReconIssue.PAYMENT_ACCOUNT_MISMATCH -> R.string.recon_err_payment_account_mismatch
        ReconIssue.INVOICE_NOT_PENDING -> R.string.recon_err_invoice_not_pending
        ReconIssue.PAYMENT_NOT_PENDING -> R.string.recon_err_payment_not_pending
        ReconIssue.CATEGORY_INACTIVE -> R.string.recon_err_category_inactive
        ReconIssue.LOCK_TIMEOUT -> R.string.recon_err_lock_timeout
        ReconIssue.RATE_LIMITED -> R.string.recon_err_rate_limited
        ReconIssue.TIMEOUT -> R.string.recon_err_timeout
        ReconIssue.STATE_CHANGED -> R.string.recon_err_settled_elsewhere
    }
}

/** Định dạng tiền, ngày, tuổi ngày theo giờ Việt Nam. Thuần Kotlin. */
object ReconFormat {

    /** "1.409.651 đ". */
    fun money(amount: Long): String = MoneyInput.format(amount)

    /** Tiền vào có dấu "+" ("+279.000 đ"); số âm giữ dấu "-" (chênh lệch). */
    fun signedMoney(amount: Long): String = if (amount > 0) "+${MoneyInput.format(amount)}" else MoneyInput.format(amount)

    /** "dd/MM/yyyy HH:mm" giờ Việt Nam; rỗng nếu không đọc được. */
    fun dateTime(iso: String?): String = VnTime.formatDateTime(iso)

    /** "HH:mm" giờ Việt Nam. */
    fun time(iso: String?): String = VnTime.formatTime(iso)

    /** Số ngày (theo ngày lịch giờ Việt Nam) từ [iso] tới [nowMillis]; null nếu không đọc được; không âm. */
    fun daysSince(iso: String?, nowMillis: Long): Int? {
        val then = VnTime.dateOf(iso) ?: return null
        val today = VnDate.fromMillis(nowMillis)
        return (today.epochDay - then.epochDay).coerceAtLeast(0L).toInt()
    }

    /** Nhóm ngày của danh sách: hôm nay, hôm qua hoặc ngày cụ thể (theo `transaction_time` giờ Việt Nam). */
    fun dayKey(iso: String?): VnDate? = VnTime.dateOf(iso)

    fun isValidIso(iso: String?): Boolean = IsoDate.toMillis(iso) != null
}

/** Chênh lệch gợi ý (điểm cơ bản, 100 = 1%) thành chữ phần trăm: 0 -> "0", 150 -> "1,5", 99 -> "0,99". */
object BasisPoints {
    fun percentText(bp: Int): String {
        val safe = bp.coerceAtLeast(0)
        val whole = safe / 100
        val frac = safe % 100
        if (frac == 0) return whole.toString()
        val fracText = frac.toString().padStart(2, '0').trimEnd('0')
        return "$whole,$fracText"
    }
}
