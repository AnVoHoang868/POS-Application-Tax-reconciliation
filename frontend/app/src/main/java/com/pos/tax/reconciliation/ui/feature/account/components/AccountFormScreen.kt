package com.pos.tax.reconciliation.ui.feature.account.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.account.AccountUiEvent
import com.pos.tax.reconciliation.ui.feature.account.AccountUiState

/** Màn thêm / sửa tài khoản (toàn màn hình). Dùng lại toàn bộ sự kiện và kiểm tra của ViewModel. */
@Composable
fun AccountFormScreen(
    uiState: AccountUiState,
    onEvent: (AccountUiEvent) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val editing = uiState.isEditing
    val busy = uiState.isSubmittingForm
    val needsBank = uiState.formType == AccountType.BANK || uiState.formType == AccountType.E_WALLET

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(if (editing) R.string.account_dialog_title_edit else R.string.account_dialog_title_create),
                    onBack = { if (!busy) onEvent(AccountUiEvent.OnDismissCreateEditDialog) }
                )
            }
        },
        bottomBar = {
            AppBottomActionBar {
                AppPrimaryButton(
                    text = stringResource(if (editing) R.string.account_btn_save else R.string.account_btn_submit_create),
                    onClick = { onEvent(AccountUiEvent.OnSubmitForm) },
                    enabled = !busy && uiState.formName.isNotBlank(),
                    loading = busy,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SectionLabel(stringResource(R.string.account_form_type_label))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                AccountType.entries.forEach { type ->
                    TypeCard(
                        type = type,
                        selected = uiState.formType == type,
                        enabled = !editing && !busy,
                        onClick = { onEvent(AccountUiEvent.OnFormTypeChanged(type)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (editing) {
                Text(
                    text = stringResource(R.string.acc_ui_type_locked),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SectionLabel(stringResource(R.string.acc_ui_section_info))
            FormCard {
                AppTextField(
                    value = uiState.formName,
                    onValueChange = { onEvent(AccountUiEvent.OnFormNameChanged(it)) },
                    label = stringResource(R.string.account_form_name_label),
                    maxLength = 255,
                    placeholder = stringResource(R.string.account_form_name_placeholder),
                    error = uiState.formNameError,
                    enabled = !busy,
                    capitalization = KeyboardCapitalization.Sentences,
                    modifier = Modifier.fillMaxWidth()
                )
                if (needsBank) {
                    AppTextField(
                        value = uiState.formAccountNumber,
                        onValueChange = { onEvent(AccountUiEvent.OnFormAccountNumberChanged(it)) },
                        label = stringResource(R.string.account_form_acc_number_label),
                        maxLength = 100,
                        error = uiState.formBankError,
                        enabled = !busy,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (uiState.formType == AccountType.BANK) {
                        AppTextField(
                            value = uiState.formBankCode,
                            onValueChange = { onEvent(AccountUiEvent.OnFormBankCodeChanged(it.uppercase())) },
                            label = stringResource(R.string.m1_acc_form_bank_code_label),
                            maxLength = 20,
                            enabled = !busy,
                            capitalization = KeyboardCapitalization.Characters,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    AppTextField(
                        value = uiState.formBankName,
                        onValueChange = { onEvent(AccountUiEvent.OnFormBankNameChanged(it)) },
                        label = stringResource(R.string.account_form_bank_name_label),
                        maxLength = 100,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (uiState.formType == AccountType.BANK) {
                        AppTextField(
                            value = uiState.formBranch,
                            onValueChange = { onEvent(AccountUiEvent.OnFormBranchChanged(it)) },
                            label = stringResource(R.string.account_form_branch_label),
                            maxLength = 255,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    AppTextField(
                        value = uiState.formAccountHolderName,
                        onValueChange = { onEvent(AccountUiEvent.OnFormHolderNameChanged(it)) },
                        label = stringResource(R.string.account_form_holder_label),
                        maxLength = 255,
                        enabled = !busy,
                        capitalization = KeyboardCapitalization.Words,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            SectionLabel(stringResource(R.string.acc_ui_section_balance))
            FormCard {
                if (!editing) {
                    AppTextField(
                        value = uiState.formInitialBalance,
                        onValueChange = { onEvent(AccountUiEvent.OnFormInitialBalanceChanged(it.filter(Char::isDigit).take(15))) },
                        label = stringResource(R.string.account_form_initial_balance_label),
                        maxLength = 15,
                        error = uiState.formInitialBalanceError,
                        enabled = !busy,
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                        thousandsSeparator = true,
                        suffixText = "đ",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.account_form_is_default_label),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            stringResource(R.string.acc_ui_default_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiState.formIsDefault,
                        onCheckedChange = { onEvent(AccountUiEvent.OnFormIsDefaultChanged(it)) },
                        enabled = !busy
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
internal fun FormCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
    }
}

@Composable
private fun TypeCard(
    type: AccountType,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val style = accountTypeStyle(type)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) style.container else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) style.tint else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.alpha(if (enabled || selected) 1f else 0.5f)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(style.icon, null, tint = if (selected) style.tint else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(26.dp))
            Text(
                text = stringResource(style.labelRes),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (selected) style.tint else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
