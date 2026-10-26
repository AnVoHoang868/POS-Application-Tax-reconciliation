package com.pos.tax.reconciliation.ui.feature.returns

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.returns.RefundMethod

@StringRes
internal fun RefundMethod.labelRes(): Int = when (this) {
    RefundMethod.CASH -> R.string.returns_method_cash
    RefundMethod.BANK_TRANSFER -> R.string.returns_method_bank_transfer
}
