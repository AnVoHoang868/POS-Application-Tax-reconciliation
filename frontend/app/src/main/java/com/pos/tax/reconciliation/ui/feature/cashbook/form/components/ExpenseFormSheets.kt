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

@Composable
internal fun FormSheets(uiState: ExpenseFormUiState, onEvent: (ExpenseFormUiEvent) -> Unit) {
    when (uiState.sheet) {
        FormSheet.CATEGORY -> CashbookSheet(
            title = stringResource(R.string.m9_form_sheet_category_title),
            onDismiss = { onEvent(ExpenseFormUiEvent.OnDismissSheet) }
        ) {
            uiState.categories.forEach { c ->
                SheetOptionRow(
                    text = c.name,
                    selected = uiState.category?.id == c.id,
                    onClick = { onEvent(ExpenseFormUiEvent.OnCategorySelected(c.id)) }
                )
            }
        }
        FormSheet.ACCOUNT -> CashbookSheet(
            title = stringResource(R.string.m9_form_sheet_account_title),
            onDismiss = { onEvent(ExpenseFormUiEvent.OnDismissSheet) }
        ) {
            // Chỉ tài khoản ACTIVE; mỗi hàng tên, ngân hàng nếu có, loại. Không số dư.
            uiState.accounts.forEach { a ->
                val detail = listOfNotNull(accountTypeLabel(a.accountType), a.bankName?.takeIf { it.isNotBlank() }).joinToString(" · ")
                SheetOptionRow(
                    text = a.name,
                    supporting = detail,
                    selected = uiState.account?.id == a.id,
                    onClick = { onEvent(ExpenseFormUiEvent.OnAccountSelected(a.id)) }
                )
            }
        }
        FormSheet.DATE_TIME -> TimePickFlow(
            nowMillis = uiState.nowMillis,
            current = uiState.timeMillis,
            onPicked = { onEvent(ExpenseFormUiEvent.OnTimePicked(it)) },
            onDismiss = { onEvent(ExpenseFormUiEvent.OnDismissSheet) }
        )
        null -> Unit
    }
}

/**
 * Chọn thời điểm: Date Picker giới hạn [hôm nay − 30, hôm nay] giờ Việt Nam, rồi nhập giờ.
 * Nếu chọn hôm nay thì giờ không được vượt hiện tại (nút "Chọn" mờ kèm lỗi trong hộp).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimePickFlow(
    nowMillis: Long,
    current: Long?,
    onPicked: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val today = VnDate.fromMillis(nowMillis)
    val earliest = today.plusDays(-ExpenseTimeRules.MAX_BACK_DAYS)
    var pickedDate by remember { mutableStateOf<VnDate?>(null) }
    val date = pickedDate
    if (date == null) {
        VnDatePickerDialog(
            initial = current?.let { VnDate.fromMillis(it) } ?: today,
            minDate = earliest,
            maxDate = today,
            confirmLabel = stringResource(R.string.m9_form_time_pick_next),
            onPicked = { pickedDate = it },
            onDismiss = onDismiss
        )
        return
    }
    val seed = current ?: nowMillis
    val minuteOfDay = (Math.floorMod(seed + VnDate.OFFSET_MS, VnDate.DAY_MS) / 60_000L).toInt()
    val state = rememberTimePickerState(initialHour = minuteOfDay / 60, initialMinute = minuteOfDay % 60, is24Hour = true)
    val candidate = date.startMillis() + (state.hour * 60L + state.minute) * 60_000L
    val valid = ExpenseTimeRules.isInRange(candidate, nowMillis)
    AppDialog(
        title = stringResource(R.string.m9_form_time_pick_time_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.m4_date_pick_confirm),
        onConfirm = { if (valid) onPicked(candidate) },
        dismissLabel = stringResource(R.string.m1_btn_cancel),
        confirmEnabled = valid
    ) {
        Text(date.toDisplay(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        TimeInput(state = state)
        if (!valid) {
            Text(
                stringResource(R.string.m9_form_time_err_future),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

