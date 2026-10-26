package com.pos.tax.reconciliation.ui.feature.stockcount.form.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppTextField

private const val REASON_MAX_LENGTH = 500

/** Lý do / ghi chú của phiếu (không bắt buộc). */
@Composable
internal fun CountReasonField(
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    AppTextField(
        value = value,
        onValueChange = onValueChange,
        label = stringResource(R.string.stockcount_form_reason_label),
        placeholder = stringResource(R.string.stockcount_form_reason_placeholder),
        enabled = enabled,
        imeAction = ImeAction.Done,
        maxLength = REASON_MAX_LENGTH,
        singleLine = false,
        modifier = modifier
    )
}
