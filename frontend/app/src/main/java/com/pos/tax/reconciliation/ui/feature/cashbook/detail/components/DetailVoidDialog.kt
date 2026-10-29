package com.pos.tax.reconciliation.ui.feature.cashbook.detail.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.cashbook.Expense
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.CashflowIconTile
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatSignedAmount
import com.pos.tax.reconciliation.ui.feature.cashbook.components.toKind
import com.pos.tax.reconciliation.ui.feature.cashbook.detail.ExpenseDetailUiEvent
import com.pos.tax.reconciliation.ui.feature.cashbook.detail.ExpenseDetailUiState
import com.pos.tax.reconciliation.ui.feature.cashbook.detail.VoidDialogState
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.warningContent

/** Hộp hủy phiếu (S4): tông nguy hiểm theo theme, tóm tắt phiếu, hệ quả, lý do; mọi lỗi hiện TRONG hộp. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun VoidDialog(
    expense: Expense,
    dialog: VoidDialogState,
    uiState: ExpenseDetailUiState,
    onEvent: (ExpenseDetailUiEvent) -> Unit
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AppDialog(
        title = stringResource(R.string.m9_void_title, expense.code),
        onDismiss = { onEvent(ExpenseDetailUiEvent.OnVoidDismiss) },
        confirmLabel = stringResource(if (dialog.networkError) R.string.m9_void_retry else R.string.m9_void_confirm),
        onConfirm = { onEvent(ExpenseDetailUiEvent.OnVoidConfirm) },
        dismissLabel = stringResource(R.string.m9_void_keep),
        loading = dialog.isVoiding,
        confirmEnabled = dialog.reasonValid && !dialog.blocked && uiState.voidEnabled,
        icon = Icons.Default.WarningAmber,
        destructive = true,
        centered = true
    ) {
        // Bàn phím mở thì ẩn tóm tắt (mã và số tiền vẫn có trong tiêu đề và đoạn hệ quả) để hộp không phải cuộn mất đầu.
        if (!WindowInsets.isImeVisible) VoidSummary(expense)
        VoidConsequence(expense)
        AppTextField(
            value = dialog.reason,
            onValueChange = { onEvent(ExpenseDetailUiEvent.OnVoidReasonChanged(it)) },
            label = stringResource(R.string.m9_void_reason_label),
            placeholder = stringResource(R.string.m9_void_reason_hint),
            helper = stringResource(R.string.m9_form_counter, dialog.reason.length, 500),
            error = dialog.reasonError?.let { stringResource(it) },
            enabled = !dialog.isVoiding && !dialog.blocked,
            maxLength = 500,
            singleLine = false,
            minLines = 3,
            imeAction = ImeAction.Done,
            modifier = Modifier.focusRequester(focus)
        )
        VoidError(dialog.errorRes)
    }
}

/** Thẻ tóm tắt để xác nhận đúng phiếu: tile, mã · danh mục, số tiền. */
@Composable
private fun VoidSummary(expense: Expense) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CashflowIconTile(expense.type.toKind(), size = 24.dp)
            Text(
                "${expense.code} · ${expense.category.name}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                formatSignedAmount(expense.type, expense.amount).replace(" đ", " đ"),
                style = MoneyTextStyles.row(),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/** Hệ quả của việc hủy; chỉ nêu số tiền của phiếu, không nêu số dư. */
@Composable
private fun VoidConsequence(expense: Expense) {
    val message = stringResource(
        if (expense.type == ExpenseType.EXPENSE) R.string.m9_void_message_expense else R.string.m9_void_message_income,
        expense.account.name, MoneyInput.format(expense.amount)
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Default.Info, contentDescription = null, tint = warningContent(), modifier = Modifier.padding(top = 2.dp).size(20.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.87f))
    }
}

@Composable
private fun VoidError(errorRes: Int?) {
    val scheme = MaterialTheme.colorScheme
    val last = remember { intArrayOf(0) }
    if (errorRes != null) last[0] = errorRes
    AnimatedVisibility(
        visible = errorRes != null,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        Surface(shape = RoundedCornerShape(12.dp), color = scheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = scheme.onErrorContainer, modifier = Modifier.size(20.dp))
                if (last[0] != 0) Text(stringResource(last[0]), style = MaterialTheme.typography.bodyMedium, color = scheme.onErrorContainer)
            }
        }
    }
}
