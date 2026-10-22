package com.pos.tax.reconciliation.ui.feature.imports.list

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
internal fun ImportFilterRow(selected: ImportQuickFilter, onSelect: (ImportQuickFilter) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
    ) {
        ImportQuickFilter.entries.forEach { filter ->
            val label = when (filter) {
                ImportQuickFilter.ALL -> R.string.m3i_filter_all
                ImportQuickFilter.COMPLETED -> R.string.m3i_filter_completed
                ImportQuickFilter.CANCELLED -> R.string.m3i_filter_cancelled
            }
            PillChip(stringResource(label), selected == filter, { onSelect(filter) })
        }
    }
}
