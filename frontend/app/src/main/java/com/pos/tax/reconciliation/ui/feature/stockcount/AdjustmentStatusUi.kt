package com.pos.tax.reconciliation.ui.feature.stockcount

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentStatus
import com.pos.tax.reconciliation.ui.common.ChipTone

@StringRes
internal fun AdjustmentStatus.labelRes(): Int = when (this) {
    AdjustmentStatus.DRAFT -> R.string.stockcount_status_draft
    AdjustmentStatus.APPROVED -> R.string.stockcount_status_approved
    AdjustmentStatus.CANCELLED -> R.string.stockcount_status_cancelled
}

internal fun AdjustmentStatus.tone(): ChipTone = when (this) {
    AdjustmentStatus.DRAFT -> ChipTone.Warning
    AdjustmentStatus.APPROVED -> ChipTone.Success
    AdjustmentStatus.CANCELLED -> ChipTone.Neutral
}
