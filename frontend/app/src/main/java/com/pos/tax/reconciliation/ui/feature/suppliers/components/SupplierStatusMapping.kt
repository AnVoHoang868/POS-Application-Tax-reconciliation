package com.pos.tax.reconciliation.ui.feature.suppliers.components

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.ChipTone

@StringRes
internal fun receiptStatusRes(status: String): Int = when (status.uppercase()) {
    "COMPLETED" -> R.string.m3_receipt_status_completed
    "CANCELLED" -> R.string.m3_receipt_status_cancelled
    else -> R.string.m3_status_other
}

internal fun receiptStatusTone(status: String): ChipTone = when (status.uppercase()) {
    "COMPLETED" -> ChipTone.Success
    "CANCELLED" -> ChipTone.Neutral
    else -> ChipTone.Neutral
}

@StringRes
internal fun debtStatusRes(status: String): Int = when (status.uppercase()) {
    "UNPAID" -> R.string.m3_debt_status_unpaid
    "PARTIAL" -> R.string.m3_debt_status_partial
    "PAID" -> R.string.m3_debt_status_paid
    else -> R.string.m3_status_other
}

internal fun debtStatusTone(status: String): ChipTone = when (status.uppercase()) {
    "UNPAID" -> ChipTone.Error
    "PARTIAL" -> ChipTone.Warning
    "PAID" -> ChipTone.Success
    else -> ChipTone.Neutral
}
