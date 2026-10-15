package com.pos.tax.reconciliation.ui.feature.vouchers

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.voucher.DiscountType
import com.pos.tax.reconciliation.domain.model.voucher.Voucher
import com.pos.tax.reconciliation.domain.model.voucher.VoucherStatus
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter

/** Mô tả mức giảm, ví dụ "Giảm 10%" hoặc "Giảm 50.000 đ". */
@Composable
fun Voucher.discountText(): String = when (discountType) {
    DiscountType.PERCENT -> stringResource(R.string.m4_voucher_discount_percent, discountValue.toString())
    DiscountType.FIXED_AMOUNT -> stringResource(R.string.m4_voucher_discount_fixed, CurrencyFormatter.formatVnd(discountValue))
}

@StringRes
fun VoucherStatus.labelRes(): Int = when (this) {
    VoucherStatus.ACTIVE -> R.string.m4_voucher_status_active
    VoucherStatus.INACTIVE -> R.string.m4_voucher_status_inactive
    VoucherStatus.EXPIRED -> R.string.m4_voucher_status_expired
}

/** Chuyển mã lý do của POST /vouchers/validate thành chuỗi hiển thị. */
@StringRes
fun voucherReasonRes(reason: String?): Int = when (reason) {
    "VOUCHER_NOT_FOUND" -> R.string.m4_voucher_reason_not_found
    "VOUCHER_INACTIVE" -> R.string.m4_voucher_reason_inactive
    "VOUCHER_NOT_STARTED" -> R.string.m4_voucher_reason_not_started
    "VOUCHER_EXPIRED" -> R.string.m4_voucher_reason_expired
    "VOUCHER_MIN_ORDER_NOT_MET" -> R.string.m4_voucher_reason_min_order
    "VOUCHER_USAGE_EXCEEDED" -> R.string.m4_voucher_reason_usage_exceeded
    "VOUCHER_CUSTOMER_LIMIT_EXCEEDED" -> R.string.m4_voucher_reason_customer_limit
    else -> R.string.m4_voucher_reason_unknown
}

/** Số tiền rút gọn cho nhãn nhỏ: 500 -> "500", 50.000 -> "50K", 1.500.000 -> "1,5M". */
fun compactVnd(value: Long): String {
    fun withDecimal(whole: Long, tenths: Long, unit: String) =
        if (tenths > 0) "$whole,$tenths$unit" else "$whole$unit"
    return when {
        value >= 1_000_000L -> withDecimal(value / 1_000_000L, (value % 1_000_000L) / 100_000L, "M")
        value >= 1_000L -> withDecimal(value / 1_000L, (value % 1_000L) / 100L, "K")
        else -> value.toString()
    }
}

/**
 * Khoảng thời gian gọn: "01/10 – 31/10/2026". Bỏ năm ở ngày bắt đầu khi hai ngày cùng năm
 * (định dạng đầu vào là dd/MM/yyyy). Thiếu một đầu thì ghép nguyên văn như cũ.
 */
fun shortPeriod(start: String, end: String): String {
    val year = end.takeLast(5)
    val sameYear = start.length == 10 && end.length == 10 && start.endsWith(year)
    val head = if (sameYear) start.dropLast(5) else start
    return "$head \u2013 $end"
}
