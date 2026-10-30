package com.pos.tax.reconciliation.ui.feature.returns

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.returns.ReturnStatus

@StringRes
internal fun ReturnStatus.labelRes(): Int = when (this) {
    ReturnStatus.PENDING_APPROVAL -> R.string.returns_status_pending
    ReturnStatus.COMPLETED -> R.string.returns_status_completed
    ReturnStatus.REJECTED -> R.string.returns_status_rejected
}
