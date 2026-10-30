package com.pos.tax.reconciliation.ui.feature.returns.create.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.toDisplayString
import com.pos.tax.reconciliation.domain.model.returns.ReturnableLine

/** Ghi chú combo trả nguyên gói kèm danh sách thành phần (chỉ hiển thị, không chọn riêng). */
@Composable
internal fun ReturnComboChildren(children: List<ReturnableLine>, modifier: Modifier = Modifier) {
    Column(modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = stringResource(R.string.returns_create_combo_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        children.forEach { child ->
            Text(
                text = stringResource(R.string.returns_create_combo_child, child.productName, child.quantity.toDisplayString()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
