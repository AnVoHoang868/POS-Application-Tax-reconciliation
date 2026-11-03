@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.pos.tax.reconciliation.ui.feature.reconciliation.manual

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnType
import com.pos.tax.reconciliation.ui.common.AmountHeroField
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookSheet
import com.pos.tax.reconciliation.ui.feature.cashbook.components.ChoiceField
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.cashbook.components.VnDatePickerDialog
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.AccountsLoad
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconErrorBlock
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconOutlinedAction
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.maskedLine
import com.pos.tax.reconciliation.ui.theme.CashflowKind

/** Các bộ điều khiển tiêu điểm và cuộn tới ô; truyền từ Screen để Content không cần ViewModel. */
class ManualFocus(
    val amount: FocusRequester = FocusRequester(),
    val description: FocusRequester = FocusRequester(),
    val sourceId: FocusRequester = FocusRequester(),
    val counterpartyName: FocusRequester = FocusRequester(),
    val counterpartyAccount: FocusRequester = FocusRequester(),
    val account: BringIntoViewRequester = BringIntoViewRequester(),
    val time: BringIntoViewRequester = BringIntoViewRequester()
)

/** Điều khiển phân đoạn "Tiền vào" | "Tiền ra" (mỗi mục >= 48dp, có nhãn chữ). */
@Composable
internal fun TypeField(state: ManualUiState, enabled: Boolean, onEvent: (ManualUiEvent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.recon_man_type_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        AppSegmentedControl(
            options = listOf(
                ManualTxnType.CREDIT to stringResource(R.string.recon_man_type_credit),
                ManualTxnType.DEBIT to stringResource(R.string.recon_man_type_debit)
            ),
            selected = state.type,
            onSelect = { onEvent(ManualUiEvent.OnTypeSelected(it)) },
            enabled = enabled
        )
        if (!state.isCredit) {
            Text(
                text = stringResource(R.string.recon_man_debit_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

/** Số tiền cỡ lớn: bàn phím số, chỉ chữ số, tối đa 14 chữ số, trần 10.000.000.000.000 đ. */
@Composable
internal fun AmountField(state: ManualUiState, enabled: Boolean, focus: ManualFocus, onEvent: (ManualUiEvent) -> Unit) {
    val error = when {
        state.amountOverMax -> stringResource(R.string.recon_man_err_amount_max)
        else -> state.errors[ManualField.AMOUNT]?.let { stringResource(it) }
    }
    val amount = state.amountInput.toLongOrNull()
    val description = if (amount == null) {
        stringResource(R.string.recon_man_amount_desc_empty)
    } else {
        stringResource(R.string.recon_man_amount_desc, MoneyInput.format(amount).removeSuffix(" đ"))
    }
    AmountHeroField(
        value = state.amountInput,
        onValueChange = { onEvent(ManualUiEvent.OnAmountChanged(it)) },
        kind = if (state.isCredit) CashflowKind.Income else CashflowKind.Expense,
        label = stringResource(R.string.recon_man_amount_label),
        unit = stringResource(R.string.recon_man_amount_suffix),
        placeholder = stringResource(R.string.recon_man_hint_amount),
        amountDescription = description,
        error = error,
        helper = stringResource(R.string.recon_man_amount_helper),
        enabled = enabled,
        modifier = Modifier.focusRequester(focus.amount)
    )
}

/** Ô chọn tài khoản BANK cùng các trạng thái tải, lỗi, rỗng. Chọn sẵn khi chỉ có một tài khoản. */
@Composable
internal fun AccountField(state: ManualUiState, enabled: Boolean, focus: ManualFocus, onEvent: (ManualUiEvent) -> Unit) {
    Column(Modifier.bringIntoViewRequester(focus.account), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            state.accountsLoad == AccountsLoad.ERROR -> ReconErrorBlock(message = stringResource(R.string.recon_man_account_load_error)) {
                ReconOutlinedAction(
                    text = stringResource(R.string.recon_common_retry),
                    onClick = { onEvent(ManualUiEvent.OnRetryAccounts) }
                )
            }
            state.accountsLoad == AccountsLoad.READY && state.accounts.isEmpty() -> {
                Text(
                    text = stringResource(R.string.recon_man_account_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(text = stringResource(R.string.recon_man_no_account), style = MaterialTheme.typography.bodyLarge)
                if (state.canOpenAccounts) {
                    ReconOutlinedAction(
                        text = stringResource(R.string.recon_common_open_accounts),
                        onClick = { onEvent(ManualUiEvent.OnOpenAccountsClicked) }
                    )
                }
            }
            else -> {
                val selected = state.selectedAccount
                ChoiceField(
                    label = stringResource(R.string.recon_man_account_label),
                    value = selected?.name,
                    placeholder = stringResource(
                        if (state.accountsLoad == AccountsLoad.LOADING) R.string.recon_man_account_loading
                        else R.string.recon_man_hint_account
                    ),
                    helper = selected?.maskedLine(),
                    error = state.errors[ManualField.ACCOUNT]?.let { stringResource(it) },
                    enabled = enabled && state.accountsLoad == AccountsLoad.READY,
                    onClick = { onEvent(ManualUiEvent.OnOpenAccountSheet) }
                )
            }
        }
    }
}

/** Thời điểm giao dịch: mặc định "Bây giờ"; chọn bằng bộ chọn ngày rồi giờ (không gõ tay). */
@Composable
internal fun TimeField(state: ManualUiState, enabled: Boolean, focus: ManualFocus, onEvent: (ManualUiEvent) -> Unit) {
    val picked = state.timeMillis
    Column(Modifier.bringIntoViewRequester(focus.time), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ChoiceField(
            label = stringResource(R.string.recon_man_time_label),
            value = picked?.let { VnTime.formatDateTimeMillis(it) } ?: stringResource(R.string.recon_man_time_now),
            placeholder = stringResource(R.string.recon_man_time_now),
            error = state.errors[ManualField.TIME]?.let { stringResource(it) },
            enabled = enabled,
            onClick = { onEvent(ManualUiEvent.OnOpenTimePicker) }
        )
        if (picked != null) {
            TextButton(
                onClick = { if (enabled) onEvent(ManualUiEvent.OnResetTime) },
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.recon_man_time_reset)) }
        }
    }
}

/** Nội dung, mã giao dịch nguồn, tên và tài khoản đối tác (hai ô sau không bắt buộc). */
@Composable
internal fun TextFields(state: ManualUiState, enabled: Boolean, focus: ManualFocus, onEvent: (ManualUiEvent) -> Unit) {
    val descCounter = if (state.description.length >= ManualTxnRules.DESCRIPTION_COUNTER_FROM) {
        stringResource(R.string.recon_man_desc_counter, state.description.length, ManualTxnRules.MAX_DESCRIPTION)
    } else null
    AppTextField(
        value = state.description,
        onValueChange = { onEvent(ManualUiEvent.OnDescriptionChanged(it)) },
        label = stringResource(if (state.isCredit) R.string.recon_man_desc_label else R.string.recon_man_desc_label_optional),
        placeholder = stringResource(R.string.recon_man_desc_hint),
        helper = descCounter,
        error = state.errors[ManualField.DESCRIPTION]?.let { stringResource(it) },
        enabled = enabled,
        maxLength = ManualTxnRules.MAX_DESCRIPTION,
        singleLine = false,
        minLines = 3,
        modifier = Modifier.focusRequester(focus.description)
    )
    AppTextField(
        value = state.sourceId,
        onValueChange = { onEvent(ManualUiEvent.OnSourceIdChanged(it)) },
        label = stringResource(R.string.recon_man_srcid_label),
        helper = stringResource(R.string.recon_man_srcid_helper),
        error = state.errors[ManualField.SOURCE_ID]?.let { stringResource(it) },
        enabled = enabled,
        maxLength = ManualTxnRules.MAX_SOURCE_ID,
        modifier = Modifier.focusRequester(focus.sourceId)
    )
    Text(
        text = stringResource(R.string.recon_man_group_counterparty),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 4.dp)
    )
    AppTextField(
        value = state.counterpartyName,
        onValueChange = { onEvent(ManualUiEvent.OnCounterpartyNameChanged(it)) },
        label = stringResource(R.string.recon_man_cp_name_label),
        error = state.errors[ManualField.COUNTERPARTY_NAME]?.let { stringResource(it) },
        enabled = enabled,
        maxLength = ManualTxnRules.MAX_NAME,
        modifier = Modifier.focusRequester(focus.counterpartyName)
    )
    AppTextField(
        value = state.counterpartyAccount,
        onValueChange = { onEvent(ManualUiEvent.OnCounterpartyAccountChanged(it)) },
        label = stringResource(R.string.recon_man_cp_account_label),
        helper = stringResource(R.string.recon_man_cp_account_helper),
        error = state.errors[ManualField.COUNTERPARTY_ACCOUNT]?.let { stringResource(it) },
        enabled = enabled,
        keyboardType = KeyboardType.Number,
        imeAction = ImeAction.Done,
        maxLength = ManualTxnRules.MAX_COUNTERPARTY_ACCOUNT,
        modifier = Modifier.focusRequester(focus.counterpartyAccount)
    )
}

/** Bảng đáy chọn tài khoản và bộ chọn ngày giờ. */
@Composable
internal fun ManualSheets(state: ManualUiState, onEvent: (ManualUiEvent) -> Unit) {
    when (state.sheet) {
        ManualSheet.ACCOUNT -> CashbookSheet(
            title = stringResource(R.string.recon_man_account_sheet_title),
            onDismiss = { onEvent(ManualUiEvent.OnDismissSheet) }
        ) {
            state.accounts.forEach { option ->
                SheetOptionRow(
                    text = option.name,
                    supporting = option.maskedLine(),
                    selected = option.id == state.selectedAccountId,
                    onClick = { onEvent(ManualUiEvent.OnAccountSelected(option.id)) }
                )
            }
        }
        ManualSheet.DATE_TIME -> ManualTimePickFlow(
            nowMillis = state.nowMillis,
            current = state.timeMillis,
            onPicked = { onEvent(ManualUiEvent.OnTimePicked(it)) },
            onDismiss = { onEvent(ManualUiEvent.OnDismissSheet) }
        )
        null -> Unit
    }
}

/**
 * Chọn thời điểm: bộ chọn ngày giới hạn [01/01/2020, ngày của now + 5 phút] giờ Việt Nam, rồi nhập giờ. Nút "Chọn" mờ kèm
 * lỗi khi thời điểm ghép được trước 2020 hoặc quá now + 5 phút (Q-M10-22).
 */
@Composable
internal fun ManualTimePickFlow(nowMillis: Long, current: Long?, onPicked: (Long) -> Unit, onDismiss: () -> Unit) {
    var pickedDate by remember { mutableStateOf<VnDate?>(null) }
    val date = pickedDate
    if (date == null) {
        VnDatePickerDialog(
            initial = VnDate.fromMillis(current ?: nowMillis),
            minDate = ManualTxnRules.MIN_DATE,
            maxDate = ManualTxnRules.maxPickableDate(nowMillis),
            confirmLabel = stringResource(R.string.recon_man_time_pick_next),
            onPicked = { pickedDate = it },
            onDismiss = onDismiss
        )
        return
    }
    val seed = current ?: nowMillis
    val minuteOfDay = (Math.floorMod(seed + VnDate.OFFSET_MS, VnDate.DAY_MS) / 60_000L).toInt()
    val state = rememberTimePickerState(initialHour = minuteOfDay / 60, initialMinute = minuteOfDay % 60, is24Hour = true)
    val candidate = date.startMillis() + (state.hour * 60L + state.minute) * 60_000L
    val check = ManualTxnRules.checkTime(candidate, nowMillis)
    AppDialog(
        title = stringResource(R.string.recon_man_time_pick_time_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.recon_man_time_ok),
        onConfirm = { if (check == TimeCheck.OK) onPicked(candidate) },
        dismissLabel = stringResource(R.string.recon_common_cancel),
        confirmEnabled = check == TimeCheck.OK
    ) {
        Text(date.toDisplay(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        TimeInput(state = state)
        if (check != TimeCheck.OK) {
            Text(
                text = stringResource(if (check == TimeCheck.TOO_OLD) R.string.recon_man_time_err_old else R.string.recon_man_time_err_future),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/** Khối lỗi cấp biểu mẫu (mất kết nối, bận, không tìm thấy...). "Thử lại" gửi lại cùng id; trùng id thì có "Về tổng quan". */
@Composable
internal fun ManualIssueBlock(state: ManualUiState, onEvent: (ManualUiEvent) -> Unit) {
    val issue = state.formIssue ?: return
    ReconErrorBlock(message = stringResource(issueRes(issue))) {
        if (state.canRetry) {
            ReconOutlinedAction(
                text = stringResource(R.string.recon_common_retry),
                onClick = { onEvent(ManualUiEvent.OnRetrySend) },
                enabled = state.isOnline && !state.isReadOnly && !state.isSubmitting,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (issue == ManualIssue.DUPLICATE_ID) {
            ReconOutlinedAction(
                text = stringResource(R.string.recon_man_done_hub),
                onClick = { onEvent(ManualUiEvent.OnGoHubClicked) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

internal fun issueRes(issue: ManualIssue): Int = when (issue) {
    ManualIssue.UNKNOWN_OUTCOME -> R.string.recon_man_net_error
    ManualIssue.IMPORT_IN_PROGRESS -> R.string.recon_man_err_import_in_progress
    ManualIssue.TIMEOUT -> R.string.recon_man_err_timeout
    ManualIssue.LOCK_CONFLICT -> R.string.recon_man_err_lock_conflict
    ManualIssue.STATE_CONFLICT -> R.string.recon_man_err_state_conflict
    ManualIssue.BUSY -> R.string.recon_man_err_busy
    ManualIssue.NOT_FOUND -> R.string.recon_man_err_not_found
    ManualIssue.DUPLICATE_ID -> R.string.recon_man_err_duplicate_id
    ManualIssue.VALIDATION -> R.string.recon_man_err_validation
    ManualIssue.GENERIC -> R.string.recon_man_err_generic
}

internal fun hintRes(hint: ManualHint): Int = when (hint) {
    ManualHint.OFFLINE -> R.string.recon_imp_hint_offline
    ManualHint.EXPIRED -> R.string.recon_imp_hint_expired
    ManualHint.LOADING_ACCOUNTS -> R.string.recon_man_hint_loading
    ManualHint.NO_ACCOUNT -> R.string.recon_man_no_account
    ManualHint.AMOUNT -> R.string.recon_man_hint_amount
    ManualHint.ACCOUNT -> R.string.recon_man_hint_account
    ManualHint.DESCRIPTION -> R.string.recon_man_hint_desc
    ManualHint.TIME -> R.string.recon_man_time_err_future
}
