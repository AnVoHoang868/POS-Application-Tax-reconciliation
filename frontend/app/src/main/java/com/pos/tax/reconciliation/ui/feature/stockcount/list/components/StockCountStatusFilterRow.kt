package com.pos.tax.reconciliation.ui.feature.stockcount.list.components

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
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentStatus
import com.pos.tax.reconciliation.ui.feature.stockcount.labelRes
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip

/** Hàng chip lọc theo trạng thái phiếu; chọn lại "Tất cả" để bỏ lọc. */
@Composable
internal fun StockCountStatusFilterRow(
    selected: AdjustmentStatus?,
    onSelect: (AdjustmentStatus?) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
    ) {
        PillChip(stringResource(R.string.stockcount_list_filter_all), selected == null, { onSelect(null) })
        AdjustmentStatus.entries.forEach { status ->
            PillChip(stringResource(status.labelRes()), selected == status, { onSelect(status) })
        }
    }
}
