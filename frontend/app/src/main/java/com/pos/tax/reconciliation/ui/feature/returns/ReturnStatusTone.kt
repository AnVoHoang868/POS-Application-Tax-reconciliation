package com.pos.tax.reconciliation.ui.feature.returns

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.pos.tax.reconciliation.domain.model.returns.ReturnStatus
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

internal fun ReturnStatus.tone(): ChipTone = when (this) {
    ReturnStatus.PENDING_APPROVAL -> ChipTone.Warning
    ReturnStatus.COMPLETED -> ChipTone.Success
    ReturnStatus.REJECTED -> ChipTone.Error
}

/** Biểu tượng đại diện trạng thái phiếu, dùng ở thẻ danh sách, bộ lọc và đầu chi tiết. */
internal fun ReturnStatus.statusIcon(): ImageVector = when (this) {
    ReturnStatus.PENDING_APPROVAL -> Icons.Default.Schedule
    ReturnStatus.COMPLETED -> Icons.Default.CheckCircle
    ReturnStatus.REJECTED -> Icons.Default.Cancel
}

/** Màu nhấn theo trạng thái (cùng bảng màu với nhãn trạng thái). */
@Composable
internal fun ReturnStatus.statusAccent(): Color = when (this) {
    ReturnStatus.PENDING_APPROVAL -> SemanticWarning
    ReturnStatus.COMPLETED -> SemanticSuccess
    ReturnStatus.REJECTED -> MaterialTheme.colorScheme.error
}
