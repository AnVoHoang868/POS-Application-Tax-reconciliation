package com.pos.tax.reconciliation.ui.feature.stockcount.form.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentType
import com.pos.tax.reconciliation.ui.feature.stockcount.labelRes
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl

/** Chọn loại phiếu (đếm định kỳ / tồn đầu kỳ). Khóa khi sửa phiếu có sẵn vì loại không đổi được. */
@Composable
internal fun CountTypeSection(
    selected: AdjustmentType,
    enabled: Boolean,
    onSelect: (AdjustmentType) -> Unit,
    modifier: Modifier = Modifier
) {
    AppSectionCard(
        title = stringResource(R.string.stockcount_form_type_title),
        icon = Icons.Default.Inventory2,
        modifier = modifier
    ) {
        AppSegmentedControl(
            options = AdjustmentType.entries.map { it to stringResource(it.labelRes()) },
            selected = selected,
            onSelect = onSelect,
            enabled = enabled
        )
        if (selected == AdjustmentType.OPENING_BALANCE) {
            Text(
                text = stringResource(R.string.stockcount_form_type_opening_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
