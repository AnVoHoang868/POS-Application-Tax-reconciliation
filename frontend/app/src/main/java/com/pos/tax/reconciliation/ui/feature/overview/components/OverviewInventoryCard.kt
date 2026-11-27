package com.pos.tax.reconciliation.ui.feature.overview.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.Overview
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Stock card: stock value, products low on stock and products about to expire, one tappable row each. Low stock and
 * near expiry open the product list, the value opens the stock report (so does the corner link).
 */
@Composable
fun OverviewInventoryCard(
    overview: ReportSection<Overview>,
    onRetry: () -> Unit,
    onOpenValue: () -> Unit,
    onOpenProducts: () -> Unit,
    modifier: Modifier = Modifier
) {
    OverviewCard(stringResource(R.string.ov_inv_title), tag = "ov_inventory", onDetail = onOpenValue, modifier = modifier) {
        OverviewSectionBody(overview, onRetry) { data ->
            StockRow(stringResource(R.string.ov_inv_value), money(data.inventoryValue), onOpenValue, "ov_inv_value")
            StockRow(stringResource(R.string.ov_inv_low), stringResource(R.string.ov_inv_products, data.lowStockCount), onOpenProducts, "ov_inv_low")
            StockRow(stringResource(R.string.ov_inv_expiry), stringResource(R.string.ov_inv_products, data.nearExpiryCount), onOpenProducts, "ov_inv_expiry")
        }
    }
}

@Composable
private fun StockRow(label: String, value: String, onClick: () -> Unit, tag: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = PosSize.touch)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .testTag(tag)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(PosSize.iconSmall)
        )
    }
}
