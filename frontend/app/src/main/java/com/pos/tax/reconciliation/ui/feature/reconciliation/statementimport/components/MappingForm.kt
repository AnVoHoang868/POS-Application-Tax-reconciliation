package com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.MappingDraft
import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.MappingField
import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.MappingIssue
import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.MappingValidation
import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.MoneyMode
import com.pos.tax.reconciliation.ui.theme.PosSpacing

private const val HEADER_DIGITS = 3
private const val COLUMN_DIGITS = 2

/**
 * Column setup of the statement. Column numbers are 1-based as in a spreadsheet. Fields of the money layout that is not
 * selected are hidden. Required-field errors appear only after the first preview attempt ([showErrors]); wrong numbers
 * and duplicates show at once.
 */
@Composable
fun MappingForm(
    draft: MappingDraft,
    validation: MappingValidation,
    showErrors: Boolean,
    enabled: Boolean,
    onFieldChange: (MappingField, String) -> Unit,
    onModeChange: (MoneyMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.m), modifier = modifier.fillMaxWidth().testTag("recon_mapping_form")) {
        Text(stringResource(R.string.m10_rec_import_columns_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        NumberField(MappingField.HeaderRow, draft.headerRow, R.string.m10_rec_import_field_header, validation, showErrors, enabled, onFieldChange, HEADER_DIGITS, helperRes = R.string.m10_rec_import_field_header_helper)
        NumberField(MappingField.Date, draft.date, R.string.m10_rec_import_field_date, validation, showErrors, enabled, onFieldChange)
        NumberField(MappingField.Description, draft.description, R.string.m10_rec_import_field_description, validation, showErrors, enabled, onFieldChange)
        AppSegmentedControl(
            options = listOf(
                MoneyMode.CreditDebit to stringResource(R.string.m10_rec_import_mode_credit_debit),
                MoneyMode.SignedAmount to stringResource(R.string.m10_rec_import_mode_signed)
            ),
            selected = draft.mode,
            onSelect = onModeChange,
            enabled = enabled,
            modifier = Modifier.testTag("recon_money_mode")
        )
        if (draft.mode == MoneyMode.CreditDebit) {
            NumberField(MappingField.Credit, draft.credit, R.string.m10_rec_import_field_credit, validation, showErrors, enabled, onFieldChange)
            NumberField(MappingField.Debit, draft.debit, R.string.m10_rec_import_field_debit, validation, showErrors, enabled, onFieldChange)
        } else {
            NumberField(MappingField.Amount, draft.amount, R.string.m10_rec_import_field_amount, validation, showErrors, enabled, onFieldChange)
        }
        NumberField(MappingField.Balance, draft.balance, R.string.m10_rec_import_field_balance, validation, showErrors, enabled, onFieldChange)
        NumberField(MappingField.Reference, draft.reference, R.string.m10_rec_import_field_reference, validation, showErrors, enabled, onFieldChange, imeAction = ImeAction.Done)
    }
}

@Composable
private fun NumberField(
    field: MappingField,
    value: String,
    labelRes: Int,
    validation: MappingValidation,
    showErrors: Boolean,
    enabled: Boolean,
    onChange: (MappingField, String) -> Unit,
    maxDigits: Int = COLUMN_DIGITS,
    helperRes: Int? = null,
    imeAction: ImeAction = ImeAction.Next
) {
    val issue = validation.errors[field]?.takeIf { it != MappingIssue.Required || showErrors }
    AppTextField(
        value = value,
        // Only digits are accepted: the field cannot hold anything that is not a column number.
        onValueChange = { onChange(field, it.filter { c -> c in '0'..'9' }.take(maxDigits)) },
        label = stringResource(labelRes),
        error = issue?.let { stringResource(issueRes(field, it)) },
        helper = helperRes?.let { stringResource(it) },
        enabled = enabled,
        keyboardType = KeyboardType.Number,
        imeAction = imeAction,
        maxLength = maxDigits,
        modifier = Modifier.testTag("recon_field_${field.name}")
    )
}

private fun issueRes(field: MappingField, issue: MappingIssue): Int = when (issue) {
    MappingIssue.Required -> R.string.m10_rec_import_issue_required
    MappingIssue.Duplicate -> R.string.m10_rec_import_issue_duplicate
    MappingIssue.OutOfRange ->
        if (field == MappingField.HeaderRow) R.string.m10_rec_import_issue_range_header else R.string.m10_rec_import_issue_range_column
}
