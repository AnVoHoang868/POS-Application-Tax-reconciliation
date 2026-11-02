package com.pos.tax.reconciliation.ui.feature.stockcount.form.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.stockcount.formatStockCountDate
import com.pos.tax.reconciliation.ui.feature.stockcount.form.CountBatchChoice

/** Một lô để chọn: mã lô và hạn dùng. Không hiện tồn của lô (đếm mù). */
@Composable
internal fun BatchChoiceRow(
    choice: CountBatchChoice,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val expiry = formatStockCountDate(choice.expiryDate)
    val label = if (expiry.isNotEmpty()) {
        stringResource(R.string.stockcount_editor_batch_item, choice.code, expiry)
    } else {
        stringResource(R.string.stockcount_form_line_batch, choice.code)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp)
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}
