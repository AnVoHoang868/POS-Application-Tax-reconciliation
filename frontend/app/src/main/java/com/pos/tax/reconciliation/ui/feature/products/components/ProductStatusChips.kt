package com.pos.tax.reconciliation.ui.feature.products.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.ui.feature.products.formatQuantity
import com.pos.tax.reconciliation.ui.theme.SemanticWarning
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Hàng nhãn trạng thái của sản phẩm: tồn kho (đổi màu khi sắp hết / hết) và trạng thái ngừng bán. */
@Composable
internal fun ProductStatusChips(product: Product, modifier: Modifier = Modifier) {
    val qty = product.sellableQuantity
    val outOfStock = product.productType == ProductType.GOODS && product.isInventoryTracked && product.stockQuantity <= 0.0
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        when {
            outOfStock -> StatusBadge(stringResource(R.string.m2_badge_out_of_stock), MaterialTheme.colorScheme.error)
            product.productType != ProductType.SERVICE && qty != null -> {
                val unit = product.unit?.takeIf { it.isNotBlank() } ?: stringResource(R.string.m2_unit_default)
                StatusBadge(
                    text = stringResource(R.string.m2_stock_label, formatQuantity(qty), unit),
                    color = if (product.isLowStock) SemanticWarning else neutral
                )
            }
        }
        if (product.isLowStock && !outOfStock) {
            StatusBadge(stringResource(R.string.m2_badge_low_stock), SemanticWarning)
        }
        if (product.businessStatus == BusinessStatus.STOP_SELLING) {
            StatusBadge(stringResource(R.string.m2_status_stop_selling), MaterialTheme.colorScheme.error)
        }
    }
}
