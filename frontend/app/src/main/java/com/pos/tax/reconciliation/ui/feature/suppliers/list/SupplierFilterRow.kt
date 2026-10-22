package com.pos.tax.reconciliation.ui.feature.suppliers.list

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip

@Composable
internal fun SupplierFilterRow(selected: SupplierQuickFilter, onSelect: (SupplierQuickFilter) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
    ) {
        SupplierQuickFilter.entries.forEach { filter ->
            val label = when (filter) {
                SupplierQuickFilter.ALL -> R.string.m3_suppliers_filter_all
                SupplierQuickFilter.ACTIVE -> R.string.m3_suppliers_filter_active
                SupplierQuickFilter.INACTIVE -> R.string.m3_suppliers_filter_inactive
                SupplierQuickFilter.HAS_DEBT -> R.string.m3_suppliers_filter_debt
            }
            PillChip(stringResource(label), selected == filter, { onSelect(filter) })
        }
    }
}
