package com.pos.tax.reconciliation.ui.feature.pos.cart.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.pos.CartEstimate
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter

/**
 * Thanh tổng tiền cố định ở đáy màn bán hàng. Số tiền là tạm tính; số chính thức theo hóa đơn máy chủ trả.
 * Mất mạng thì khóa nút (chỉ online, AGENT_FRONTEND quy tắc 6).
 */
@Composable
internal fun CartSummaryBar(
    estimate: CartEstimate,
    enabled: Boolean,
    isOnline: Boolean,
    onCheckout: () -> Unit,
    bottomInset: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp, modifier = modifier) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + bottomInset)
        ) {
            EstimateRows(estimate)
            SummaryLine(stringResource(R.string.pos_summary_payable), CurrencyFormatter.formatVnd(estimate.payable), emphasized = true)
            Text(
                text = stringResource(R.string.pos_summary_estimate_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!isOnline) {
                Text(
                    text = stringResource(R.string.pos_offline_block),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            AppPrimaryButton(
                text = stringResource(R.string.pos_checkout_btn),
                onClick = onCheckout,
                enabled = enabled && isOnline
            )
        }
    }
}
