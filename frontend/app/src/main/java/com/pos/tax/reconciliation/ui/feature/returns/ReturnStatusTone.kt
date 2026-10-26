package com.pos.tax.reconciliation.ui.feature.returns

import com.pos.tax.reconciliation.domain.model.returns.ReturnStatus
import com.pos.tax.reconciliation.ui.common.ChipTone

internal fun ReturnStatus.tone(): ChipTone = when (this) {
    ReturnStatus.PENDING_APPROVAL -> ChipTone.Warning
    ReturnStatus.COMPLETED -> ChipTone.Success
    ReturnStatus.REJECTED -> ChipTone.Error
}
