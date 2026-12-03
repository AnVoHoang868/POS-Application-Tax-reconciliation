package com.pos.tax.reconciliation.ui.feature.reports.components.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.InventoryFilter
import com.pos.tax.reconciliation.domain.model.reports.InventoryItem
import com.pos.tax.reconciliation.domain.model.reports.InventoryPage
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.PillChip
import com.pos.tax.reconciliation.ui.common.keepCurrencyTogether
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportShareBar
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportStat
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportListRow
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportStatTrio
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.feature.reports.formatQuantity
import com.pos.tax.reconciliation.ui.feature.reports.sharePercent
import com.pos.tax.reconciliation.ui.feature.reports.topShareOfTotal
import com.pos.tax.reconciliation.ui.feature.reports.valueShare
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

private const val TOP_STOCK_COUNT = 5

/**
 * What the stock is worth: the value and the number of products it covers, plus one sentence that matters, how much of
 * it the five biggest lines hold. The API pages the list by value, largest first, and reports the totals for the whole
 * shop, so the share is the first five rows of page one over `total_value`.
 */
@Composable
fun InventorySummary(page: InventoryPage, hasMore: Boolean) {
    val topShare = topShareOfTotal(page.items.map { it.value }, page.totalValue, hasMore, TOP_STOCK_COUNT)
    AppSurfaceCard(modifier = Modifier.testTag("rep_inventory_summary"), raised = true) {
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxWidth().padding(PosSpacing.inset).semantics(mergeDescendants = true) {}
        ) {
            ReportStatTrio(
                listOf(
                    ReportStat(stringResource(R.string.rep_inv_total_value), money(page.totalValue), emphasized = true),
                    ReportStat(stringResource(R.string.rep_inv_products), page.productCount.toString())
                )
            )
            if (topShare != null) {
                Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                    Text(
                        stringResource(R.string.rep_inv_top_share, TOP_STOCK_COUNT, sharePercent(topShare)),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold
                    )
                    ReportShareBar(topShare, Modifier.testTag("rep_inventory_top_bar"))
                }
            }
        }
    }
}

/** The three views of the stock: biggest value first, running low, sold out. One is always chosen. */
@Composable
fun InventoryTabs(selected: InventoryFilter, onSelect: (InventoryFilter) -> Unit, modifier: Modifier = Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = modifier.fillMaxWidth()) {
        InventoryFilter.entries.forEach { filter ->
            PillChip(
                stringResource(filter.labelRes()), selected = filter == selected, onClick = { onSelect(filter) },
                height = PosSize.chipHeight, modifier = Modifier.testTag("rep_inv_tab_${filter.name}")
            )
        }
    }
}

private fun InventoryFilter.labelRes() = when (this) {
    InventoryFilter.VALUE -> R.string.rep_inv_tab_value
    InventoryFilter.LOW -> R.string.rep_inv_tab_low
    InventoryFilter.OUT -> R.string.rep_inv_tab_out
}

/**
 * One product of the stock list in its own card; the whole card opens the product.
 * By value: name and stock value, "Mã · Tồn", and a bar labelled with its share of the whole stock.
 * Running low: name and the quantity left, "Mã · báo khi còn x", and a bar of the quantity against that alert level.
 * Sold out: name and "Hết hàng", the SKU under it.
 */
@Composable
fun InventoryRow(item: InventoryItem, totalValue: Long, filter: InventoryFilter, onClick: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val sku = item.sku?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.rep_top_sku, it) }
    val tag = modifier.testTag("rep_inv_${item.productId}")
    when (filter) {
        InventoryFilter.VALUE -> {
            val share = valueShare(item.value, totalValue)
            val details = listOfNotNull(
                sku, stringResource(R.string.rep_inv_row_qty, formatQuantity(item.quantity)),
                stringResource(R.string.rep_inv_row_share, sharePercent(share))
            ).joinToString(" · ")
            ReportListRow(title = item.name, value = money(item.value), secondary = details, share = share, onClick = onClick, modifier = tag)
        }
        InventoryFilter.LOW -> {
            val alert = item.minStockAlert
            val level = if (alert.signum() > 0) (item.quantity.toFloat() / alert.toFloat()).coerceIn(0f, 1f) else 0f
            val details = listOfNotNull(sku, stringResource(R.string.rep_inv_row_alert, formatQuantity(alert))).joinToString(" · ")
            ReportListRow(
                title = item.name, value = stringResource(R.string.rep_inv_row_left, formatQuantity(item.quantity)),
                valueColor = MaterialTheme.colorScheme.error, secondary = details, share = level,
                onClick = onClick, modifier = tag
            )
        }
        InventoryFilter.OUT -> ReportListRow(
            title = item.name, value = stringResource(R.string.rep_inv_row_out), valueColor = MaterialTheme.colorScheme.error,
            secondary = sku, onClick = onClick, modifier = tag
        )
    }
}
