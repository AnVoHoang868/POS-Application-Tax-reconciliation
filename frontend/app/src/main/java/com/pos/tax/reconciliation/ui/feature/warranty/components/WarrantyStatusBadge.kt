package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.pos.tax.reconciliation.ui.feature.warranty.toKind
import com.pos.tax.reconciliation.ui.theme.warrantyTone

@StringRes
fun warrantyStatusLabel(status: WarrantyStatus): Int = when (status) {
    WarrantyStatus.ACTIVE -> R.string.m6_status_active
    WarrantyStatus.EXPIRING -> R.string.m6_status_expiring
    WarrantyStatus.EXPIRED -> R.string.m6_status_expired
    WarrantyStatus.RETURNED -> R.string.m6_status_returned
    WarrantyStatus.NO_WARRANTY -> R.string.m6_status_no_warranty
}

fun warrantyStatusIcon(status: WarrantyStatus): ImageVector = when (status) {
    WarrantyStatus.ACTIVE -> Icons.Default.VerifiedUser
    WarrantyStatus.EXPIRING -> Icons.Default.Schedule
    WarrantyStatus.EXPIRED -> Icons.Default.EventBusy
    WarrantyStatus.RETURNED -> Icons.Default.Undo
    WarrantyStatus.NO_WARRANTY -> Icons.Default.RemoveCircleOutline
}

/**
 * Huy hiệu trạng thái: nhãn chữ + biểu tượng riêng + tông theo trạng thái (không chỉ màu). Không phải vùng chạm;
 * rộng tối đa 150dp và cho nhãn xuống 2 dòng ("Không có hạn bảo hành" dài). Màn cha đọc nhãn, nên ở đây bỏ ngữ nghĩa.
 */
@Composable
fun WarrantyStatusBadge(status: WarrantyStatus, modifier: Modifier = Modifier) {
    val tone = warrantyTone(status.toKind())
    Surface(
        shape = RoundedCornerShape(50),
        color = tone.container,
        border = tone.outline?.let { BorderStroke(1.dp, it) },
        modifier = modifier.widthIn(max = 150.dp).clearAndSetSemantics {}
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.heightIn(min = 28.dp).padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Icon(warrantyStatusIcon(status), contentDescription = null, tint = tone.content, modifier = Modifier.size(16.dp))
            Text(
                stringResource(warrantyStatusLabel(status)),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = tone.content,
                maxLines = 2
            )
        }
    }
}
