package com.pos.tax.reconciliation.ui.feature.pos.cart.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.pos.CartEstimate
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter

/**
 * Thanh tổng tiền cố định ở đáy màn bán hàng: một dòng "Khách phải trả" cùng nút Thanh toán.
 * Chi tiết (tổng tiền hàng, từng khoản giảm, ghi chú tạm tính) thu gọn, chạm vào số tiền để mở.
 * Số tiền là tạm tính; số chính thức theo hóa đơn máy chủ trả. Mất mạng thì khóa nút (chỉ online).
 */
@Composable
internal fun CartSummaryBar(
    estimate: CartEstimate,
    enabled: Boolean,
    isOnline: Boolean,
    onCheckout: () -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp, modifier = modifier) {
        Column(
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp + bottomInset)
                .animateContentSize()
        ) {
            AnimatedVisibility(visible = expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                ) {
                    EstimateRows(estimate)
                    Text(
                        text = stringResource(R.string.pos_summary_estimate_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!isOnline) {
                Text(
                    text = stringResource(R.string.pos_offline_block),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PayableToggle(
                    payable = estimate.payable,
                    expanded = expanded,
                    onToggle = { expanded = !expanded },
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = onCheckout,
                    enabled = enabled && isOnline,
                    modifier = Modifier.height(52.dp)
                ) {
                    Text(
                        text = stringResource(R.string.pos_checkout_btn),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/** Dòng "Khách phải trả" kèm mũi tên; cả khối là vùng chạm để mở/thu gọn chi tiết. */
@Composable
private fun PayableToggle(
    payable: Long,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.pos_summary_toggle_details),
                onClick = onToggle
            ),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = stringResource(R.string.pos_summary_payable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = CurrencyFormatter.formatVnd(payable),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
