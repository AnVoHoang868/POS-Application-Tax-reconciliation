package com.pos.tax.reconciliation.ui.feature.stockcount

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentType

@StringRes
internal fun AdjustmentType.labelRes(): Int = when (this) {
    AdjustmentType.COUNT -> R.string.stockcount_type_count
    AdjustmentType.OPENING_BALANCE -> R.string.stockcount_type_opening
}
