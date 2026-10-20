package com.pos.tax.reconciliation.ui.feature.products.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.products.formatQuantity
import com.pos.tax.reconciliation.ui.feature.products.labelRes
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

private val ServiceTone = Color(0xFF2F6FB5)
private val ComboTone = Color(0xFF6A4BB0)

/**
 * Thẻ sản phẩm dùng ở danh sách. Giá nằm bên trái, tồn kho cùng hàng ở bên phải
 * (chữ xám khi bình thường, nhãn vàng khi sắp hết, nhãn đỏ khi hết hàng). Loại sản phẩm chỉ hiện
 * khi không phải hàng hóa. Hết hàng làm mờ nhẹ ảnh; ngừng bán làm mờ cả thẻ.
 */
@Composable
fun ProductCard(
    product: Product,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val stopped = product.businessStatus == BusinessStatus.STOP_SELLING
    val outOfStock = product.productType == ProductType.GOODS && product.isInventoryTracked && product.stockQuantity <= 0.0
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (stopped) 0.62f else 1f)
            .clickable(onClick = onClick)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(10.dp).height(IntrinsicSize.Min)
        ) {
            ProductThumb(product.primaryImageUrl, product.name, Modifier.size(68.dp).alpha(if (outOfStock) 0.85f else 1f))
            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.Top),
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                Column(Modifier.weight(1f, fill = true), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = product.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = if (stopped) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = product.sku,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        when (product.productType) {
                            ProductType.SERVICE -> StatusBadge(stringResource(product.productType.labelRes()), ServiceTone)
                            ProductType.COMBO -> StatusBadge(stringResource(product.productType.labelRes()), ComboTone)
                            ProductType.GOODS -> Unit
                        }
                    }
                    if (stopped) {
                        StatusBadge(stringResource(R.string.m2_status_stop_selling), MaterialTheme.colorScheme.error, Modifier.padding(top = 2.dp))
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = CurrencyFormatter.formatVnd(product.sellingPrice),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    StockInfo(product, outOfStock, Modifier.weight(1f, fill = false))
                }
            }
        }
    }
}

/** Tồn kho ở góc phải hàng giá; dịch vụ không có tồn kho nên không hiện gì. */
@Composable
private fun StockInfo(product: Product, outOfStock: Boolean, modifier: Modifier = Modifier) {
    if (outOfStock) {
        StockPill(stringResource(R.string.m2_badge_out_of_stock), MaterialTheme.colorScheme.error, modifier)
        return
    }
    val qty = product.sellableQuantity ?: return
    val unit = product.unit?.takeIf { it.isNotBlank() } ?: stringResource(R.string.m2_unit_default)
    val amount = formatQuantity(qty)
    when {
        product.productType == ProductType.COMBO ->
            StockText(stringResource(R.string.prod_ui_combo_available, amount, unit), modifier)
        product.isLowStock ->
            StockPill(stringResource(R.string.prod_ui_stock_low, amount, unit), SemanticWarning, modifier)
        else -> StockText(stringResource(R.string.m2_stock_label, amount, unit), modifier)
    }
}

@Composable
private fun StockText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

@Composable
private fun StockPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
