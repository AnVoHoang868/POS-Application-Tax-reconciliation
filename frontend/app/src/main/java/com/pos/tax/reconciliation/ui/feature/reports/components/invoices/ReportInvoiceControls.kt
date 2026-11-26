package com.pos.tax.reconciliation.ui.feature.reports.components.invoices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.PaymentFilter
import com.pos.tax.reconciliation.ui.common.AppBottomSheet
import com.pos.tax.reconciliation.ui.common.AppSearchField
import com.pos.tax.reconciliation.ui.common.PillChip
import com.pos.tax.reconciliation.ui.common.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.reports.paymentLabelRes
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Search box (invoice code or customer phone) and the "Lọc" chip; the chip shows a badge while a filter is on. */
@Composable
fun InvoiceSearchRow(
    query: String,
    onQueryChange: (String) -> Unit,
    filterActive: Boolean,
    onOpenFilter: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = modifier.fillMaxWidth()
    ) {
        AppSearchField(
            query = query, onQueryChange = onQueryChange,
            placeholder = stringResource(R.string.rep_inv_search_hint), clearDescription = stringResource(R.string.pos_picker_clear),
            modifier = Modifier.weight(1f).testTag("rep_inv_search")
        )
        PillChip(
            stringResource(R.string.rep_filter), selected = filterActive, onClick = onOpenFilter,
            height = PosSize.chipHeight, leadingIcon = Icons.Default.FilterList, badge = if (filterActive) 1 else null,
            modifier = Modifier.testTag("rep_filter_button")
        )
    }
}

/** Bottom sheet that picks the payment method; the choice applies to the chart and the list at once. */
@Composable
fun PaymentFilterSheet(selected: PaymentFilter, onSelect: (PaymentFilter) -> Unit, onDismiss: () -> Unit) {
    AppBottomSheet(title = stringResource(R.string.rep_filter_pay_title), onDismiss = onDismiss) {
        PaymentFilter.entries.forEach { option ->
            SheetOptionRow(
                text = stringResource(paymentLabelRes(option)), selected = option == selected, onClick = { onSelect(option) },
                modifier = Modifier.testTag("rep_filter_${option.name}")
            )
        }
    }
}
