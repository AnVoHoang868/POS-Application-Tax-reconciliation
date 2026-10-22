package com.pos.tax.reconciliation.ui.feature.imports.form.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportFormLine
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportLineError

/** Khối "Hàng nhập": danh sách dòng hàng và nút thêm hàng. */
@Composable
internal fun ImportLinesBlock(
    lines: List<ImportFormLine>,
    enabled: Boolean,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    modifier: Modifier = Modifier,
    lineError: ImportLineError? = null
) {
    AppSectionCard(
        title = stringResource(R.string.m3i_form_section_lines),
        icon = Icons.Default.Inventory2,
        modifier = modifier
    ) {
        if (lines.isEmpty()) {
            Text(
                stringResource(R.string.m3i_form_lines_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.Start) {
                lines.forEach { line ->
                    val message = lineError?.takeIf { it.key == line.key }
                        ?.let { stringResource(it.resId, *it.args.toTypedArray()) }
                    ImportLineCard(line, enabled, onEdit = { onEdit(line.key) }, error = message)
                }
            }
        }
        AppOutlinedButton(
            text = stringResource(R.string.m3i_form_add_line),
            onClick = onAdd,
            enabled = enabled,
            leadingIcon = Icons.Default.Add,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
