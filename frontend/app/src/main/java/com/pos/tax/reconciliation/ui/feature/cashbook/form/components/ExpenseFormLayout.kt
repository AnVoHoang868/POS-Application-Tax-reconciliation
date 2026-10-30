package com.pos.tax.reconciliation.ui.feature.cashbook.form.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.CashflowActionButton
import com.pos.tax.reconciliation.ui.common.cashflowIcon
import com.pos.tax.reconciliation.ui.feature.cashbook.components.toKind
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.cashbook.form.ExpenseFormLimits
import com.pos.tax.reconciliation.ui.feature.cashbook.form.ExpenseFormUiEvent
import com.pos.tax.reconciliation.ui.feature.cashbook.form.ExpenseFormUiState
import com.pos.tax.reconciliation.ui.feature.cashbook.form.FormFocus

@Composable
internal fun FormTopBar(type: ExpenseType, onNavigateBack: () -> Unit) {
    AppHero {
        AppHeroTopBar(
            title = stringResource(if (type == ExpenseType.EXPENSE) R.string.m9_form_title_expense else R.string.m9_form_title_income),
            onBack = onNavigateBack,
            bottomPadding = 8.dp
        )
        // Dải nhận diện loại: biểu tượng + chữ (không chỉ dựa vào màu), trắng alpha 0,20 trên nền hero.
        Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.Center) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.20f)).padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Icon(cashflowIcon(type.toKind()), contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                Text(
                    stringResource(if (type == ExpenseType.EXPENSE) R.string.m9_form_doc_expense_chip else R.string.m9_form_doc_income_chip),
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White
                )
            }
        }
    }
}

/** Thanh đáy: dòng gợi ý việc còn thiếu (ẩn khi đủ điều kiện) và nút Lưu 56dp màu theo loại; đang gửi: "Đang lưu…". */
@Composable
internal fun FormBottomBar(uiState: ExpenseFormUiState, onEvent: (ExpenseFormUiEvent) -> Unit) {
    AppBottomActionBar(Modifier.imePadding()) {
        val hint = uiState.blockHint ?: uiState.missingHint ?: R.string.m9_form_need_loading.takeIf { uiState.listsLoading }
        if (hint != null && !uiState.isSubmitting) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                Text(stringResource(hint), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        CashflowActionButton(
            kind = uiState.type.toKind(),
            text = stringResource(
                when {
                    uiState.isSubmitting -> R.string.m9_form_saving
                    uiState.type == ExpenseType.EXPENSE -> R.string.m9_form_save_expense
                    else -> R.string.m9_form_save_income
                }
            ),
            onClick = { onEvent(ExpenseFormUiEvent.OnSubmitClicked) },
            modifier = Modifier.fillMaxWidth(),
            enabled = uiState.canSubmit || uiState.isSubmitting,
            loading = uiState.isSubmitting
        )
    }
}

/** Số tiền hero, rồi hai nhóm "Phân loại" (danh mục, tài khoản) và "Chi tiết" (thời điểm, người nhận/nộp, ghi chú). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FormFieldsColumn(
    uiState: ExpenseFormUiState,
    focus: FormFocus,
    onEvent: (ExpenseFormUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val inputsEnabled = !uiState.inputsLocked && !uiState.isSubmitting
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        FormErrorBlocks(uiState, onEvent)
        AmountField(uiState, inputsEnabled, focus, onEvent)
        AppSectionCard(title = stringResource(R.string.m9_form_group_classify), icon = Icons.Default.Category) {
            CategoryField(uiState, inputsEnabled, focus, onEvent)
            AccountField(uiState, inputsEnabled, focus, onEvent)
        }
        AppSectionCard(title = stringResource(R.string.m9_form_group_detail), icon = Icons.Default.EditNote) {
            TimeField(uiState, inputsEnabled, focus, onEvent)
            RecipientAndNoteFields(uiState, inputsEnabled, focus, onEvent)
        }
    }
}

@Composable
private fun RecipientAndNoteFields(
    uiState: ExpenseFormUiState,
    enabled: Boolean,
    focus: FormFocus,
    onEvent: (ExpenseFormUiEvent) -> Unit
) {
    val isExpense = uiState.type == ExpenseType.EXPENSE
    AppTextField(
        value = uiState.recipient,
        onValueChange = { onEvent(ExpenseFormUiEvent.OnRecipientChanged(it)) },
        label = stringResource(if (isExpense) R.string.m9_form_recipient_expense else R.string.m9_form_recipient_income),
        placeholder = stringResource(R.string.m9_form_optional_hint),
        error = uiState.recipientError?.let { stringResource(it) },
        enabled = enabled,
        maxLength = ExpenseFormLimits.MAX_RECIPIENT,
        modifier = Modifier.focusRequester(focus.recipient)
    )
    AppTextField(
        value = uiState.note,
        onValueChange = { onEvent(ExpenseFormUiEvent.OnNoteChanged(it)) },
        label = stringResource(R.string.m9_form_note_label),
        placeholder = stringResource(R.string.m9_form_note_hint),
        helper = if (uiState.note.length >= ExpenseFormLimits.NOTE_COUNTER_FROM) {
            stringResource(R.string.m9_form_counter, uiState.note.length, ExpenseFormLimits.MAX_NOTE)
        } else null,
        error = uiState.noteError?.let { stringResource(it) },
        enabled = enabled,
        maxLength = ExpenseFormLimits.MAX_NOTE,
        singleLine = false,
        minLines = 3,
        imeAction = ImeAction.Done,
        modifier = Modifier.focusRequester(focus.note)
    )
}
