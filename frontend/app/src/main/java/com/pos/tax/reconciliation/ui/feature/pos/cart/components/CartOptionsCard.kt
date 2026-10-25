package com.pos.tax.reconciliation.ui.feature.pos.cart.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.feature.pos.cart.CartUiState

/**
 * Một thẻ gộp khách hàng và giảm giá, đặt cuối danh sách giỏ hàng: hai khối này chỉ cần chạm khi chốt đơn
 * nên không chiếm chỗ trên thanh công cụ. Chỉ là phần trình bày, mọi thao tác đi qua callback.
 */
@Composable
internal fun CartOptionsCard(
    state: CartUiState,
    onCustomerClick: () -> Unit,
    onCustomerClear: () -> Unit,
    onVoucherClick: () -> Unit,
    onVoucherRemove: () -> Unit,
    onManualClick: () -> Unit,
    onManualRemove: () -> Unit,
    onPointsChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.animateContentSize()) {
            CartCustomerRow(
                customer = state.customer,
                showPoints = state.loyaltyConfig.isEnabled,
                onClick = onCustomerClick,
                onClear = onCustomerClear
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            CartDiscountBlock(
                state = state,
                onVoucherClick = onVoucherClick,
                onVoucherRemove = onVoucherRemove,
                onManualClick = onManualClick,
                onManualRemove = onManualRemove,
                onPointsChange = onPointsChange,
                modifier = Modifier.padding(14.dp)
            )
        }
    }
}
