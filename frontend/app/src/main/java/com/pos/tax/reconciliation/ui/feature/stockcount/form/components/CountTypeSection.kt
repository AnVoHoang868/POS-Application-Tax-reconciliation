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

/** Thẻ thông tin phiếu: loại phiếu (đếm định kỳ / tồn đầu kỳ, khóa khi sửa vì loại không đổi được) và lý do. */
@Composable
internal fun CountTypeSection(
    selected: AdjustmentType,
    reason: String,
    enabled: Boolean,
    typeEnabled: Boolean,
    onSelect: (AdjustmentType) -> Unit,
    onReasonChange: (String) -> Unit,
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
            enabled = typeEnabled
        )
        if (selected == AdjustmentType.OPENING_BALANCE) {
            Text(
                text = stringResource(R.string.stockcount_form_type_opening_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        CountReasonField(value = reason, enabled = enabled, onValueChange = onReasonChange)
    }
}
