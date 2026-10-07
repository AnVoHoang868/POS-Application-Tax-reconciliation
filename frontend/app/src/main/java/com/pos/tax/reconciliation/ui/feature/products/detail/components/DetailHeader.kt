package com.pos.tax.reconciliation.ui.feature.products.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.products.components.StatusBadge
import com.pos.tax.reconciliation.ui.feature.products.labelRes
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess

/** Tên, nhãn loại / trạng thái bán và giá bán. */
@Composable
internal fun DetailHeader(product: Product) {
    val onSale = product.businessStatus == BusinessStatus.ON_SALE
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(product.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusBadge(stringResource(product.productType.labelRes()), MaterialTheme.colorScheme.primary)
            StatusBadge(
                text = stringResource(if (onSale) R.string.m2_status_on_sale else R.string.m2_status_stop_selling),
                color = if (onSale) SemanticSuccess else MaterialTheme.colorScheme.error
            )
        }
        Text(
            CurrencyFormatter.formatVnd(product.sellingPrice),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
