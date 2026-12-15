package com.pos.tax.reconciliation.ui.feature.pos.picker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.pos.StockLevel
import com.pos.tax.reconciliation.domain.model.product.CatalogProduct
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.products.components.ProductThumb
import com.pos.tax.reconciliation.ui.feature.products.formatQuantity
import java.math.BigDecimal

/**
 * Một sản phẩm trong bảng chọn: ảnh, tên, SKU, tồn bán được, giá niêm yết (tham khảo) và nhãn bảo hành/combo.
 * Hết hàng thì mờ đi và không bấm được; chưa biết tồn (mất mạng) thì vẫn chọn được, chốt đơn sẽ kiểm.
 */
@Composable
internal fun PosProductRow(product: CatalogProduct, stock: StockLevel?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val soldOut = stock?.isOut == true
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().alpha(if (soldOut) SOLD_OUT_ALPHA else 1f).clickable(enabled = !soldOut, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            ProductThumb(product.imageUrl, product.name, Modifier.size(52.dp), cornerRadius = 13.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = product.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = product.sku,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                stock?.sellable?.takeIf { !soldOut }?.let { left ->
                    Text(
                        text = stringResource(R.string.pos_stock_left, stockText(left, product.unit)),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (soldOut) {
                        AppStatusChip(stringResource(R.string.pos_stock_out), ChipTone.Error)
                    }
                    if (product.trackWarranty) {
                        AppStatusChip(stringResource(R.string.pos_tag_warranty), ChipTone.Info)
                    }
                    if (product.productType == ProductType.COMBO) {
                        AppStatusChip(stringResource(R.string.pos_tag_combo), ChipTone.Neutral)
                    }
                }
            }
            Text(
                text = CurrencyFormatter.formatVnd(product.sellingPrice),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/** "12 cái", "2,5 kg": số lượng bỏ phần thập phân thừa kèm đơn vị nếu có. */
internal fun stockText(quantity: BigDecimal, unit: String?): String =
    listOfNotNull(formatQuantity(quantity.toDouble()), unit?.takeIf { it.isNotBlank() }).joinToString(" ")

private const val SOLD_OUT_ALPHA = 0.55f
