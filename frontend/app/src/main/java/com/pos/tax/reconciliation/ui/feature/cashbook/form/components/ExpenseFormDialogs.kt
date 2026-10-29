@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.pos.tax.reconciliation.ui.feature.cashbook.form.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.account.components.accountTypeLabel
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookBanners
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookSheet
import com.pos.tax.reconciliation.ui.feature.cashbook.components.ChoiceField
import com.pos.tax.reconciliation.ui.feature.cashbook.components.RetryButton
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.cashbook.components.VnDatePickerDialog
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatSignedAmount
import kotlinx.coroutines.delay
import com.pos.tax.reconciliation.ui.feature.cashbook.form.*
import androidx.compose.ui.text.style.TextAlign
import com.pos.tax.reconciliation.ui.common.DashedDivider
import com.pos.tax.reconciliation.ui.common.DetailRow
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.cashflowIcon
import com.pos.tax.reconciliation.ui.feature.cashbook.components.toKind
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.amountTextColor

@Composable
internal fun FormDialogs(uiState: ExpenseFormUiState, onEvent: (ExpenseFormUiEvent) -> Unit) {
    val isExpense = uiState.type == ExpenseType.EXPENSE
    if (uiState.showConfirm) {
        // Hộp xác nhận trước khi ghi: không có số dư. Đang gửi thì khóa, không đóng được.
        AppDialog(
            title = stringResource(if (isExpense) R.string.m9_form_confirm_title_expense else R.string.m9_form_confirm_title_income),
            onDismiss = { onEvent(ExpenseFormUiEvent.OnConfirmDismiss) },
            confirmLabel = stringResource(if (isExpense) R.string.m9_form_confirm_ok_expense else R.string.m9_form_confirm_ok_income),
            onConfirm = { onEvent(ExpenseFormUiEvent.OnConfirmSubmit) },
            dismissLabel = stringResource(R.string.m9_form_confirm_back),
            loading = uiState.isSubmitting,
            icon = cashflowIcon(uiState.type.toKind()),
            centered = true
        ) {
            ConfirmReceipt(uiState)
        }
    }
    if (uiState.showDiscard) {
        AppDialog(
            title = stringResource(R.string.m9_form_unsaved_title),
            onDismiss = { onEvent(ExpenseFormUiEvent.OnDiscardDismiss) },
            confirmLabel = stringResource(R.string.m9_form_unsaved_discard),
            onConfirm = { onEvent(ExpenseFormUiEvent.OnDiscardConfirm) },
            dismissLabel = stringResource(R.string.m9_form_unsaved_keep),
            icon = Icons.Default.Warning,
            destructive = true
        ) {
            Text(stringResource(R.string.m9_form_unsaved_message), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * Nội dung hộp xác nhận kiểu biên lai: số tiền lớn có dấu căn giữa (co chữ, không cắt), loại phiếu, đường đứt nét,
 * rồi các hàng nhãn - giá trị (font lớn xếp dọc). Không có số dư.
 */
@Composable
private fun ConfirmReceipt(uiState: ExpenseFormUiState) {
    val isExpense = uiState.type == ExpenseType.EXPENSE
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        DashedDivider()
        uiState.amount?.let {
            MoneyText(
                formatSignedAmount(uiState.type, it),
                style = MoneyTextStyles.hero(),
                color = amountTextColor(uiState.type.toKind()),
                autoSize = true,
                textAlign = TextAlign.Center,
                fillWidth = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(
            stringResource(if (isExpense) R.string.m9_doc_expense else R.string.m9_doc_income),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        DashedDivider()
        DetailRow(stringResource(R.string.m9_form_confirm_category), uiState.category?.name.orEmpty())
        DetailRow(
            stringResource(R.string.m9_form_confirm_account),
            uiState.account?.let { "${it.name} · ${accountTypeLabel(it.accountType)}" }.orEmpty()
        )
        DetailRow(
            stringResource(R.string.m9_form_confirm_time),
            uiState.timeMillis?.let { VnTime.formatDateTimeMillis(it) } ?: stringResource(R.string.m9_form_time_now)
        )
        if (uiState.recipient.isNotBlank()) {
            DetailRow(
                stringResource(if (isExpense) R.string.m9_form_confirm_party_expense else R.string.m9_form_confirm_party_income),
                uiState.recipient.trim()
            )
        }
    }
}
