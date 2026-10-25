package com.pos.tax.reconciliation.ui.feature.pos.checkout.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.pos.PaymentDraft
import com.pos.tax.reconciliation.domain.model.pos.PaymentMethod
import com.pos.tax.reconciliation.domain.model.pos.PaymentOption
import com.pos.tax.reconciliation.domain.model.pos.PaymentPlanner
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.pos.labelRes

private const val MONEY_DIGITS = 12

/** Một khoản thanh toán đang soạn: phương thức, tài khoản nhận, số tiền, và (tiền mặt) số khách đưa. */
@Composable
internal fun PaymentDraftCard(
    draft: PaymentDraft,
    methods: List<PaymentMethod>,
    accounts: List<PaymentOption>,
    canRemove: Boolean,
    onMethodChange: (PaymentMethod) -> Unit,
    onAccountChange: (String) -> Unit,
    onAmountChange: (Long) -> Unit,
    /** Số tiền sẽ điền khi bấm "Điền nốt"; null thì không hiện chip (khoản này đã đủ hoặc không còn gì để điền). */
    fillAmount: Long?,
    onFillRemaining: () -> Unit,
    onTenderedChange: (Long?) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState())
                ) {
                    methods.forEach { method ->
                        FilterChip(
                            selected = draft.method == method,
                            onClick = { onMethodChange(method) },
                            label = { Text(stringResource(method.labelRes())) }
                        )
                    }
                }
                if (canRemove) {
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Default.Close, stringResource(R.string.pos_payment_remove))
                    }
                }
            }
            if (accounts.size > 1) {
                Text(
                    stringResource(R.string.pos_payment_account),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    accounts.forEach { account ->
                        FilterChip(
                            selected = draft.accountId == account.id,
                            onClick = { onAccountChange(account.id) },
                            label = { Text(account.name) }
                        )
                    }
                }
            } else if (accounts.size == 1) {
                Text(
                    text = stringResource(R.string.pos_payment_into_account, accounts.first().name),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AppTextField(
                value = if (draft.amount > 0) draft.amount.toString() else "",
                onValueChange = { onAmountChange(it.filter { c -> c.isDigit() }.take(MONEY_DIGITS).toLongOrNull() ?: 0L) },
                label = stringResource(R.string.pos_payment_amount),
                keyboardType = KeyboardType.Number,
                maxLength = MONEY_DIGITS,
                suffixText = stringResource(R.string.pos_currency_suffix),
                thousandsSeparator = true
            )
            if (fillAmount != null) {
                AssistChip(
                    onClick = onFillRemaining,
                    label = { Text(stringResource(R.string.pos_payment_fill_amount, CurrencyFormatter.formatVnd(fillAmount))) }
                )
            }
            if (draft.method == PaymentMethod.CASH) CashTendered(draft, onTenderedChange)
            if (draft.method.isTransfer) {
                Text(
                    text = stringResource(R.string.pos_payment_transfer_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CashTendered(draft: PaymentDraft, onTenderedChange: (Long?) -> Unit) {
    val suggestions = PaymentPlanner.cashSuggestions(draft.amount)
    val tendered = draft.tenderedAmount
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppTextField(
            value = tendered?.toString().orEmpty(),
            onValueChange = { onTenderedChange(it.filter { c -> c.isDigit() }.take(MONEY_DIGITS).toLongOrNull()) },
            label = stringResource(R.string.pos_cash_given_label),
            keyboardType = KeyboardType.Number,
            maxLength = MONEY_DIGITS,
            suffixText = stringResource(R.string.pos_currency_suffix),
            thousandsSeparator = true,
            error = if (!PaymentPlanner.isTenderedValid(draft)) stringResource(R.string.pos_cash_given_too_low) else null
        )
        if (suggestions.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                suggestions.forEach { value ->
                    AssistChip(
                        onClick = { onTenderedChange(value) },
                        label = { Text(CurrencyFormatter.formatVnd(value)) }
                    )
                }
            }
        }
        if (draft.change > 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.pos_cash_return_label), style = MaterialTheme.typography.bodyMedium)
                Text(
                    CurrencyFormatter.formatVnd(draft.change),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
