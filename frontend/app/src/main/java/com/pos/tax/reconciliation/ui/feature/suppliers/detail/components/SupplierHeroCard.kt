package com.pos.tax.reconciliation.ui.feature.suppliers.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.supplier.Supplier
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone

/** Tên, trạng thái, ngày bắt đầu hợp tác và các nút hành động nhanh. */
@Composable
internal fun SupplierHeroCard(
    supplier: Supplier,
    canEdit: Boolean,
    onCall: () -> Unit,
    onEmail: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.fillMaxWidth()) {
        Text(
            text = supplier.name,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp)
        ) {
            if (supplier.isActive) {
                AppStatusChip(stringResource(R.string.m3_supplier_status_active), ChipTone.Success)
            } else {
                AppStatusChip(stringResource(R.string.m3_supplier_badge_inactive), ChipTone.Neutral)
            }
            IsoDate.formatDate(supplier.createdAt).takeIf { it.isNotEmpty() }?.let {
                Text(
                    stringResource(R.string.m3_supplier_since, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, start = 8.dp, end = 8.dp)
        ) {
            SupplierQuickAction(Icons.Default.Call, stringResource(R.string.m4_action_call), supplier.phone != null, onCall)
            SupplierQuickAction(Icons.Default.Email, stringResource(R.string.m4_action_email), supplier.email != null, onEmail)
            if (canEdit) SupplierQuickAction(Icons.Default.Edit, stringResource(R.string.m4_action_edit), true, onEdit)
        }
    }
}
