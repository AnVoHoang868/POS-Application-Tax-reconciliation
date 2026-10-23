package com.pos.tax.reconciliation.ui.feature.pos.cart.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.pos.CartEstimate
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.pos.cart.CartUiState

/** Voucher, giảm giá thủ công (theo quyền) và đổi điểm tích lũy (khi cửa hàng bật và khách có điểm). */
@Composable
internal fun CartDiscountBlock(
    state: CartUiState,
    onVoucherClick: () -> Unit,
    onVoucherRemove: () -> Unit,
    onManualClick: () -> Unit,
    onManualRemove: () -> Unit,
    onPointsChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    AppSectionCard(
        title = stringResource(R.string.pos_discount_section),
        icon = Icons.Default.LocalOffer,
        modifier = modifier
    ) {
        DiscountRow(
            label = stringResource(R.string.pos_discount_voucher),
            valueText = state.voucherCode?.let { "$it · -${CurrencyFormatter.formatVnd(state.estimate.voucherDiscount)}" },
            actionLabel = stringResource(R.string.pos_discount_add),
            onAdd = onVoucherClick,
            onRemove = onVoucherRemove,
            loading = state.isValidatingVoucher
        )
        if (state.canManualDiscount) {
            DiscountRow(
                label = stringResource(R.string.pos_discount_manual),
                valueText = state.manualDiscount?.let { "-${CurrencyFormatter.formatVnd(state.estimate.manualDiscount)}" },
                actionLabel = stringResource(R.string.pos_discount_add),
                onAdd = onManualClick,
                onRemove = onManualRemove,
                onEdit = onManualClick
            )
        }
        if (state.loyaltyConfig.isEnabled && state.customer != null && state.maxLoyaltyPoints > 0) {
            LoyaltyRow(
                points = state.loyaltyPoints,
                maxPoints = state.maxLoyaltyPoints,
                discount = state.estimate.loyaltyDiscount,
                onChange = onPointsChange
            )
        }
    }
}

@Composable
private fun DiscountRow(
    label: String,
    valueText: String?,
    actionLabel: String,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    onEdit: (() -> Unit)? = null,
    loading: Boolean = false
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (valueText != null) {
            Text(
                valueText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            if (onEdit != null) {
                OutlinedButton(onClick = onEdit) { Text(stringResource(R.string.pos_discount_edit)) }
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Close, stringResource(R.string.pos_discount_remove))
            }
        } else {
            OutlinedButton(onClick = onAdd, enabled = !loading) { Text(actionLabel) }
        }
    }
}

@Composable
private fun LoyaltyRow(points: Int, maxPoints: Int, discount: Long, onChange: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.pos_discount_points), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { onChange(points - 1) }, enabled = points > 0, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Remove, stringResource(R.string.pos_line_decrease))
            }
            Text(points.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            IconButton(onClick = { onChange(points + 1) }, enabled = points < maxPoints, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Add, stringResource(R.string.pos_line_increase))
            }
        }
        Text(
            text = stringResource(R.string.pos_discount_points_hint, maxPoints, CurrencyFormatter.formatVnd(discount)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Tóm tắt giảm giá dùng chung: chỉ hiện khoản có giá trị. */
@Composable
internal fun EstimateRows(estimate: CartEstimate) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SummaryLine(stringResource(R.string.pos_summary_total), CurrencyFormatter.formatVnd(estimate.total))
        if (estimate.voucherDiscount > 0) SummaryLine(stringResource(R.string.pos_discount_voucher), "-" + CurrencyFormatter.formatVnd(estimate.voucherDiscount))
        if (estimate.manualDiscount > 0) SummaryLine(stringResource(R.string.pos_discount_manual), "-" + CurrencyFormatter.formatVnd(estimate.manualDiscount))
        if (estimate.loyaltyDiscount > 0) SummaryLine(stringResource(R.string.pos_discount_points), "-" + CurrencyFormatter.formatVnd(estimate.loyaltyDiscount))
    }
}

@Composable
internal fun SummaryLine(label: String, value: String, emphasized: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = if (emphasized) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Normal,
            color = if (emphasized) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = if (emphasized) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}
