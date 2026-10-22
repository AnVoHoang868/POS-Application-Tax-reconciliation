package com.pos.tax.reconciliation.ui.feature.imports.form.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Payments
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDateField
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.asText
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_MONEY_MAX_DIGITS
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportFormUiEvent
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportFormUiState
import com.pos.tax.reconciliation.ui.feature.imports.form.PayMode
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

/**
 * Khối "Thanh toán": chọn nhanh số tiền trả ngay, tự tính phần còn nợ; chọn tài khoản chi khi có trả tiền
 * và hạn trả khi còn nợ.
 */
@Composable
internal fun ImportPaymentBlock(
    state: ImportFormUiState,
    onEvent: (ImportFormUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val enabled = !state.isSaving
    val paid = state.paidAmount
    val paidText = when {
        state.payMode == PayMode.CUSTOM -> state.customPaid
        paid > 0 -> paid.toString()
        else -> ""
    }
    AppSectionCard(
        title = stringResource(R.string.m3i_form_section_payment),
        icon = Icons.Default.Payments,
        modifier = modifier
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            PillChip(
                stringResource(R.string.m3i_pay_none),
                state.payMode == PayMode.NONE,
                { if (enabled) onEvent(ImportFormUiEvent.OnPayModeSelected(PayMode.NONE)) }
            )
            PillChip(
                stringResource(R.string.m3i_pay_half),
                state.payMode == PayMode.HALF,
                { if (enabled) onEvent(ImportFormUiEvent.OnPayModeSelected(PayMode.HALF)) }
            )
            PillChip(
                stringResource(R.string.m3i_pay_full),
                state.payMode == PayMode.FULL,
                { if (enabled) onEvent(ImportFormUiEvent.OnPayModeSelected(PayMode.FULL)) }
            )
        }
        AppTextField(
            value = paidText,
            onValueChange = { onEvent(ImportFormUiEvent.OnPaidChanged(it)) },
            label = stringResource(R.string.m3i_field_paid),
            leadingIcon = Icons.Default.Payments,
            placeholder = stringResource(R.string.m3i_field_paid_hint),
            error = if (state.paidExceedsTotal) stringResource(R.string.m3i_err_paid_exceeds) else null,
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
            maxLength = IMPORT_MONEY_MAX_DIGITS,
            suffixText = stringResource(R.string.m3i_currency_symbol),
            thousandsSeparator = true,
            enabled = enabled
        )
        DebtSummary(debt = state.debtAmount)
        if (state.needsAccount) {
            val account = state.selectedAccount
            val balanceError = if (state.insufficientBalance && account != null) {
                stringResource(R.string.m3i_err_balance, account.name, CurrencyFormatter.formatVnd(paid))
            } else {
                state.accountError.asText()
            }
            ImportAccountSelector(
                accounts = state.accounts,
                selected = account,
                error = balanceError,
                enabled = enabled,
                onSelect = { onEvent(ImportFormUiEvent.OnAccountSelected(it)) }
            )
        }
        if (state.debtAmount > 0) {
            AppDateField(
                pickMillis = state.dueDateMillis,
                onPicked = { onEvent(ImportFormUiEvent.OnDueDatePicked(it)) },
                label = stringResource(R.string.m3i_field_due),
                error = state.dueDateError.asText(),
                enabled = enabled
            )
            if (state.dueDateMillis != null) {
                TextButton(onClick = { onEvent(ImportFormUiEvent.OnDueDateCleared) }, enabled = enabled) {
                    Text(stringResource(R.string.m3i_clear_date))
                }
            }
        }
    }
}

@Composable
private fun DebtSummary(debt: Long) {
    val color = if (debt > 0) SemanticWarning else SemanticSuccess
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = color.copy(alpha = 0.14f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Text(
                stringResource(if (debt > 0) R.string.m3i_debt_label else R.string.m3i_debt_none),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                CurrencyFormatter.formatVnd(debt),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
