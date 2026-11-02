package com.pos.tax.reconciliation.ui.feature.returns.detail.components

import androidx.compose.foundation.layout.Arrangement
import com.pos.tax.reconciliation.ui.feature.returns.statusIcon
import com.pos.tax.reconciliation.ui.feature.returns.statusAccent
import androidx.compose.ui.Alignment
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.returns.ReturnOrder
import com.pos.tax.reconciliation.domain.model.returns.ReturnStatus

/** Thông tin duyệt: ghi chú chờ duyệt, người/thời điểm duyệt hoặc từ chối, lý do từ chối và điểm tích lũy. */
@Composable
internal fun ReturnApprovalInfo(order: ReturnOrder, modifier: Modifier = Modifier) {
    val hasLoyalty = order.loyaltyPointsReversed > 0 || order.loyaltyPointsRestored > 0
    val visible = order.status != ReturnStatus.COMPLETED || order.approvedBy != null || hasLoyalty
    if (!visible) return
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    order.status.statusIcon(),
                    contentDescription = null,
                    tint = order.status.statusAccent(),
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.returns_detail_approval_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            when (order.status) {
                ReturnStatus.PENDING_APPROVAL -> Text(
                    text = stringResource(R.string.returns_detail_pending_note),
                    style = MaterialTheme.typography.bodyMedium
                )
                ReturnStatus.COMPLETED -> {
                    order.approvedBy?.takeIf { it.isNotBlank() }?.let {
                        ReturnInfoRow(stringResource(R.string.returns_detail_approved_by), it)
                    }
                    IsoDate.formatDateTime(order.approvedAt).takeIf { it.isNotBlank() }?.let {
                        ReturnInfoRow(stringResource(R.string.returns_detail_approved_at), it)
                    }
                }
                ReturnStatus.REJECTED -> {
                    IsoDate.formatDateTime(order.rejectedAt).takeIf { it.isNotBlank() }?.let {
                        ReturnInfoRow(stringResource(R.string.returns_detail_rejected_at), it)
                    }
                    order.rejectReason?.takeIf { it.isNotBlank() }?.let {
                        ReturnInfoRow(stringResource(R.string.returns_detail_reject_reason), it)
                    }
                }
            }
            if (hasLoyalty) {
                Text(
                    text = stringResource(R.string.returns_detail_loyalty_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (order.loyaltyPointsReversed > 0) {
                    Text(
                        text = stringResource(R.string.returns_detail_loyalty_reversed, order.loyaltyPointsReversed),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (order.loyaltyPointsRestored > 0) {
                    Text(
                        text = stringResource(R.string.returns_detail_loyalty_restored, order.loyaltyPointsRestored),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}
