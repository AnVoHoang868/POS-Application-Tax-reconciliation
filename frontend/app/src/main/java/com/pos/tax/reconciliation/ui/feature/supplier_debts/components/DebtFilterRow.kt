package com.pos.tax.reconciliation.ui.feature.supplier_debts.components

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
import com.pos.tax.reconciliation.ui.feature.supplier_debts.DebtQuickFilter

/** Bộ lọc nhanh theo trạng thái; chọn một cái tại một thời điểm. */
@Composable
internal fun DebtFilterRow(selected: DebtQuickFilter, onSelect: (DebtQuickFilter) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
    ) {
        DebtQuickFilter.entries.forEach { filter ->
            val label = when (filter) {
                DebtQuickFilter.ALL -> R.string.m7_filter_all
                DebtQuickFilter.OVERDUE -> R.string.m7_filter_overdue
                DebtQuickFilter.UNPAID -> R.string.m7_filter_unpaid
                DebtQuickFilter.PARTIAL -> R.string.m7_filter_partial
                DebtQuickFilter.PAID -> R.string.m7_filter_paid
            }
            PillChip(stringResource(label), selected == filter, { onSelect(filter) })
        }
    }
}
