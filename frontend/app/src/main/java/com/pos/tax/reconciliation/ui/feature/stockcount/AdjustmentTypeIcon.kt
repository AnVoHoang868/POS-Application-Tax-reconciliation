package com.pos.tax.reconciliation.ui.feature.stockcount

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Flag
import androidx.compose.ui.graphics.vector.ImageVector
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentType

/** Biểu tượng của loại phiếu: đếm định kỳ hoặc nhập tồn đầu kỳ. */
internal fun AdjustmentType.icon(): ImageVector = when (this) {
    AdjustmentType.COUNT -> Icons.Default.Checklist
    AdjustmentType.OPENING_BALANCE -> Icons.Default.Flag
}
