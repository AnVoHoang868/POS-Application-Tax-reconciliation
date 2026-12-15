package com.pos.tax.reconciliation.ui.feature.pos

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import com.pos.tax.reconciliation.domain.model.pos.OverpaidStatus
import com.pos.tax.reconciliation.domain.model.pos.PaymentMethod
import com.pos.tax.reconciliation.domain.model.pos.PaymentStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolutionAction
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.reconciliation.actionLabelRes

/** Nhãn hiển thị dùng chung cho các màn bán hàng. */
@StringRes
internal fun PaymentMethod.labelRes(): Int = when (this) {
    PaymentMethod.CASH -> R.string.pos_method_cash
    PaymentMethod.VIETQR -> R.string.pos_method_vietqr
    PaymentMethod.BANK_TRANSFER -> R.string.pos_method_bank_transfer
    PaymentMethod.CARD -> R.string.pos_method_card
    PaymentMethod.E_WALLET -> R.string.pos_method_e_wallet
}

@StringRes
internal fun InvoiceStatus.labelRes(): Int = when (this) {
    InvoiceStatus.PENDING_PAYMENT -> R.string.pos_status_pending
    InvoiceStatus.COMPLETED -> R.string.pos_status_completed
    InvoiceStatus.CANCELLED -> R.string.pos_status_cancelled
}

internal fun InvoiceStatus.tone(): ChipTone = when (this) {
    InvoiceStatus.PENDING_PAYMENT -> ChipTone.Warning
    InvoiceStatus.COMPLETED -> ChipTone.Success
    InvoiceStatus.CANCELLED -> ChipTone.Neutral
}

@StringRes
internal fun PaymentStatus.labelRes(): Int = when (this) {
    PaymentStatus.PENDING -> R.string.pos_pay_status_pending
    PaymentStatus.CONFIRMED -> R.string.pos_pay_status_confirmed
    PaymentStatus.CANCELLED -> R.string.pos_pay_status_cancelled
    PaymentStatus.EXPIRED -> R.string.pos_pay_status_expired
    PaymentStatus.REFUNDED -> R.string.pos_pay_status_refunded
}

internal fun PaymentStatus.tone(): ChipTone = when (this) {
    PaymentStatus.PENDING -> ChipTone.Warning
    PaymentStatus.CONFIRMED -> ChipTone.Success
    PaymentStatus.CANCELLED, PaymentStatus.EXPIRED -> ChipTone.Neutral
    PaymentStatus.REFUNDED -> ChipTone.Info
}

/** Tiền chuyển thừa còn chờ chủ cửa hàng xử lý thì vàng (cần chú ý), đã xử lý thì xám. */
internal fun OverpaidStatus?.overpaidTone(): ChipTone =
    if (this == OverpaidStatus.RESOLVED) ChipTone.Neutral else ChipTone.Warning

/** Nhãn cách xử lý phần thừa (dùng chung nhãn hành động của màn Đối soát); null khi chưa xử lý hoặc mã lạ. */
@StringRes
internal fun overpaidResolutionRes(code: String?): Int? = ResolutionAction.fromCode(code)?.let(::actionLabelRes)
