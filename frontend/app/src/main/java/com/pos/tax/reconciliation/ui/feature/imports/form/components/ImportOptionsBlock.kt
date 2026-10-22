package com.pos.tax.reconciliation.ui.feature.imports.form.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDateField
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.asText
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_NOTE_MAX_LENGTH
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportFormUiEvent
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportFormUiState

/** Khối "Tùy chọn" thu gọn mặc định: ngày nhập (lùi tối đa 30 ngày) và ghi chú. */
@Composable
internal fun ImportOptionsBlock(
    state: ImportFormUiState,
    onEvent: (ImportFormUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val enabled = !state.isSaving
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable { onEvent(ImportFormUiEvent.OnToggleOptions) }
                    .padding(horizontal = 16.dp)
            ) {
                Icon(Icons.Default.Tune, null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    stringResource(R.string.m3i_form_section_options),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (!state.optionsExpanded) {
                    Text(
                        stringResource(R.string.m3i_form_options_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    if (state.optionsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.optionsExpanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                ) {
                    AppDateField(
                        pickMillis = state.importDateMillis,
                        onPicked = { onEvent(ImportFormUiEvent.OnImportDatePicked(it)) },
                        label = stringResource(R.string.m3i_field_import_date),
                        error = state.importDateError.asText(),
                        enabled = enabled
                    )
                    if (state.importDateMillis != null) {
                        TextButton(onClick = { onEvent(ImportFormUiEvent.OnImportDateCleared) }, enabled = enabled) {
                            Text(stringResource(R.string.m3i_clear_date))
                        }
                    }
                    AppTextField(
                        value = state.note,
                        onValueChange = { onEvent(ImportFormUiEvent.OnNoteChanged(it)) },
                        label = stringResource(R.string.m3i_field_note),
                        leadingIcon = Icons.Default.Description,
                        helper = stringResource(R.string.m1_field_optional),
                        maxLength = IMPORT_NOTE_MAX_LENGTH,
                        singleLine = false,
                        imeAction = ImeAction.Default,
                        capitalization = KeyboardCapitalization.Sentences,
                        enabled = enabled
                    )
                }
            }
        }
    }
}
