@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.pos.tax.reconciliation.ui.feature.cashbook.form.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Label
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AmountHeroField
import com.pos.tax.reconciliation.ui.common.AppIconTile
import com.pos.tax.reconciliation.ui.common.ChoiceCard
import com.pos.tax.reconciliation.ui.common.CashflowIconTile
import com.pos.tax.reconciliation.ui.common.fadingEdges
import com.pos.tax.reconciliation.ui.feature.account.components.accountTypeLabel
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.components.RetryButton
import com.pos.tax.reconciliation.ui.feature.cashbook.components.toKind
import com.pos.tax.reconciliation.ui.feature.cashbook.form.ExpenseFormUiEvent
import com.pos.tax.reconciliation.ui.feature.cashbook.form.ExpenseFormUiState
import com.pos.tax.reconciliation.ui.feature.cashbook.form.ExpenseTimeRules
import com.pos.tax.reconciliation.ui.feature.cashbook.form.FormFocus
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip

private val QUICK_AMOUNTS = listOf(50_000L, 100_000L, 500_000L)

/**
 * Ô số tiền hero nằm trên cùng: nền tonal theo loại, định dạng ngàn khi gõ, chip cộng nhanh (cộng dồn, có "Xóa").
 * Chip chỉ thay đổi số trong ô; luôn qua hộp xác nhận trước khi ghi.
 */
@Composable
internal fun AmountField(
    uiState: ExpenseFormUiState,
    enabled: Boolean,
    focus: FormFocus,
    onEvent: (ExpenseFormUiEvent) -> Unit
) {
    val error = when {
        uiState.amountOverMax -> stringResource(R.string.m9_form_amount_err_max)
        else -> uiState.amountError?.let { stringResource(it) }
    }
    val amount = uiState.amountInput.toLongOrNull()
    val description = if (amount == null) {
        stringResource(R.string.m9_form_amount_desc_empty)
    } else {
        stringResource(R.string.m9_form_amount_desc, MoneyInput.format(amount).removeSuffix(" đ"))
    }
    AmountHeroField(
        value = uiState.amountInput,
        onValueChange = { onEvent(ExpenseFormUiEvent.OnAmountChanged(it)) },
        kind = uiState.type.toKind(),
        label = stringResource(R.string.m9_form_amount_label),
        unit = stringResource(R.string.m9_form_amount_suffix),
        placeholder = stringResource(R.string.m9_form_amount_hint),
        amountDescription = description,
        error = error,
        helper = stringResource(R.string.m9_form_amount_helper),
        enabled = enabled,
        modifier = Modifier.focusRequester(focus.amount),
        footer = { QuickAmountChips(uiState.amountInput, enabled, onEvent) }
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun QuickAmountChips(current: String, enabled: Boolean, onEvent: (ExpenseFormUiEvent) -> Unit) {

    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        QUICK_AMOUNTS.forEach { delta ->
            val next = MoneyInput.quickAdd(current, delta)
            val label = stringResource(R.string.m9_form_quick_add, MoneyInput.format(delta).removeSuffix(" đ"))
            val desc = stringResource(R.string.m9_form_quick_add_desc, MoneyInput.format(delta).removeSuffix(" đ"))
            PillChip(
                label = label,
                selected = false,
                onClick = { if (enabled && next != null) onEvent(ExpenseFormUiEvent.OnAmountChanged(next)) },
                modifier = Modifier.alpha(if (enabled && next != null) 1f else 0.38f).semantics { contentDescription = desc }
            )
        }
        if (current.isNotEmpty()) {
            PillChip(
                label = stringResource(R.string.m9_form_amount_clear),
                selected = false,
                onClick = { if (enabled) onEvent(ExpenseFormUiEvent.OnAmountChanged("")) },
                leadingIcon = Icons.Default.Close,
                modifier = Modifier.alpha(if (enabled) 1f else 0.38f)
            )
        }
    }
}

/** Danh mục: thẻ chọn có tile theo loại; rỗng thì khối nhỏ kèm "Tạo danh mục" (chỉ người quản lý) hoặc gợi ý. */
@Composable
internal fun CategoryField(
    uiState: ExpenseFormUiState,
    enabled: Boolean,
    focus: FormFocus,
    onEvent: (ExpenseFormUiEvent) -> Unit
) {
    val canCreate = !uiState.isReadOnly && uiState.isOnline
    Column(Modifier.bringIntoViewRequester(focus.category), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            uiState.categoriesState == LoadState.Error -> {
                Text(stringResource(R.string.m9_form_category_label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.m9_form_load_error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                RetryButton(stringResource(R.string.m9_retry), { onEvent(ExpenseFormUiEvent.OnRetryLoad) })
            }
            uiState.categoriesState == LoadState.Loaded && uiState.categories.isEmpty() -> {
                Text(stringResource(R.string.m9_form_category_label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(
                        if (uiState.type == ExpenseType.EXPENSE) R.string.m9_form_category_empty_expense else R.string.m9_form_category_empty_income
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (uiState.canManageCategories) {
                    Button(
                        onClick = { onEvent(ExpenseFormUiEvent.OnCreateCategoryClicked) },
                        enabled = canCreate && enabled,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text(stringResource(R.string.m9_form_category_create_cta)) }
                } else {
                    // Không có quyền quản lý danh mục: chỉ gợi ý nhờ quản lý, không có nút tạo.
                    Text(
                        stringResource(R.string.m9_form_category_ask_manager),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            else -> ChoiceCard(
                label = stringResource(R.string.m9_form_category_label),
                value = uiState.category?.name,
                placeholder = stringResource(R.string.m9_form_category_placeholder),
                onClick = { onEvent(ExpenseFormUiEvent.OnOpenCategorySheet) },
                leading = {
                    if (uiState.category != null) {
                        CashflowIconTile(uiState.type.toKind(), size = 36.dp, iconOverride = Icons.Default.Label)
                    } else {
                        val scheme = MaterialTheme.colorScheme
                        AppIconTile(Icons.Default.Label, scheme.surfaceContainerHigh, scheme.onSurfaceVariant, size = 36.dp)
                    }
                },
                error = uiState.categoryError?.let { stringResource(it) },
                enabled = enabled && uiState.categoriesState == LoadState.Loaded
            )
        }
    }
}

@Composable
internal fun AccountField(
    uiState: ExpenseFormUiState,
    enabled: Boolean,
    focus: FormFocus,
    onEvent: (ExpenseFormUiEvent) -> Unit
) {
    Column(Modifier.bringIntoViewRequester(focus.account), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            uiState.accountsState == LoadState.Error -> {
                Text(stringResource(R.string.m9_form_account_label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.m9_form_load_error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                RetryButton(stringResource(R.string.m9_retry), { onEvent(ExpenseFormUiEvent.OnRetryLoad) })
            }
            uiState.accountsState == LoadState.Loaded && uiState.accounts.isEmpty() -> {
                Text(stringResource(R.string.m9_form_account_label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.m9_form_account_empty), style = MaterialTheme.typography.bodyMedium)
                // Chỉ ADMIN (account.manage) mới tạo được tài khoản: gợi ý chỉ hiện cho người đó (CR-M9-02).
                if (uiState.canManageAccounts) {
                    Text(
                        stringResource(R.string.m9_form_account_empty_admin_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            else -> AccountPicker(uiState, enabled, onEvent)
        }
    }
}

/**
 * Thời điểm: hàng chip chọn một "Bây giờ" | "Hôm qua" | "Chọn ngày…". "Bây giờ" = không gửi `expense_time`;
 * "Hôm qua" = hôm qua, giờ-phút hiện tại; "Chọn ngày…" mở Date/Time Picker và hiện giá trị đã chọn.
 */
@Composable
internal fun TimeField(
    uiState: ExpenseFormUiState,
    enabled: Boolean,
    focus: FormFocus,
    onEvent: (ExpenseFormUiEvent) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val picked = uiState.timeMillis
    val today = VnDate.fromMillis(uiState.nowMillis.takeIf { it > 0 } ?: System.currentTimeMillis())
    val pickedDate = picked?.let { VnDate.fromMillis(it) }
    val isYesterday = pickedDate != null && pickedDate == today.plusDays(-1)
    val customLabel = if (picked != null && !isYesterday) VnTime.formatDateTimeMillis(picked)
    else stringResource(R.string.m9_form_time_pick)
    Column(Modifier.bringIntoViewRequester(focus.time), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.m9_form_time_label),
            style = MaterialTheme.typography.labelLarge,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        val scroll = rememberScrollState()
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().fadingEdges(scroll).horizontalScroll(scroll)
        ) {
            PillChip(
                label = stringResource(R.string.m9_form_time_now),
                selected = picked == null,
                onClick = { if (enabled) onEvent(ExpenseFormUiEvent.OnResetTime) }
            )
            PillChip(
                label = stringResource(R.string.m9_form_time_yesterday),
                selected = isYesterday,
                onClick = { if (enabled) onEvent(ExpenseFormUiEvent.OnPickYesterday) }
            )
            PillChip(
                label = customLabel,
                selected = picked != null && !isYesterday,
                onClick = { if (enabled) onEvent(ExpenseFormUiEvent.OnOpenTimePicker) }
            )
        }
        val error = uiState.timeError?.let { stringResource(it) }
        Text(
            error ?: stringResource(R.string.m9_form_time_helper),
            style = if (error != null) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
            color = if (error != null) scheme.error else scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}
