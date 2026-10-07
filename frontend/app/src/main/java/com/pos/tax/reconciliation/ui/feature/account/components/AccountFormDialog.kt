package com.pos.tax.reconciliation.ui.feature.account.components

import com.pos.tax.reconciliation.ui.common.clearFocusOnTapOutside
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.ui.feature.account.AccountUiEvent
import com.pos.tax.reconciliation.ui.feature.account.AccountUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountFormDialog(
    uiState: AccountUiState,
    onEvent: (AccountUiEvent) -> Unit
) {
    if (!uiState.showCreateEditDialog) return

    val isEditing = uiState.isEditing
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = {
            if (!uiState.isSubmittingForm) {
                onEvent(AccountUiEvent.OnDismissCreateEditDialog)
            }
        },
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearFocusOnTapOutside()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Sheet Title
            Text(
                text = if (isEditing) stringResource(id = R.string.account_dialog_title_edit)
                else stringResource(id = R.string.account_dialog_title_create),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Name Field
            OutlinedTextField(
                value = uiState.formName,
                onValueChange = { onEvent(AccountUiEvent.OnFormNameChanged(it)) },
                label = { Text(stringResource(id = R.string.account_form_name_label)) },
                placeholder = { Text(stringResource(id = R.string.account_form_name_placeholder)) },
                isError = uiState.formNameError != null,
                supportingText = uiState.formNameError?.let { { Text(it) } },
                singleLine = true,
                enabled = !uiState.isSubmittingForm,
                modifier = Modifier.fillMaxWidth()
            )

            // Account Type Selection Chips
            Text(
                text = stringResource(id = R.string.account_form_type_label),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AccountType.entries.forEach { type ->
                    val selected = uiState.formType == type
                    FilterChip(
                        selected = selected,
                        onClick = {
                            if (!isEditing && !uiState.isSubmittingForm) {
                                onEvent(AccountUiEvent.OnFormTypeChanged(type))
                            }
                        },
                        label = {
                            Text(
                                when (type) {
                                    AccountType.CASH -> stringResource(id = R.string.account_summary_cash)
                                    AccountType.BANK -> stringResource(id = R.string.account_summary_bank)
                                    AccountType.E_WALLET -> stringResource(id = R.string.account_summary_wallet)
                                }
                            )
                        },
                        enabled = !isEditing && !uiState.isSubmittingForm
                    )
                }
            }

            // Additional details for Bank / Wallet
            if (uiState.formType == AccountType.BANK || uiState.formType == AccountType.E_WALLET) {
                OutlinedTextField(
                    value = uiState.formAccountNumber,
                    onValueChange = { onEvent(AccountUiEvent.OnFormAccountNumberChanged(it)) },
                    label = { Text(stringResource(id = R.string.account_form_acc_number_label)) },
                    leadingIcon = { Icon(Icons.Default.CreditCard, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = uiState.formBankError != null,
                    supportingText = uiState.formBankError?.let { { Text(it) } },
                    enabled = !uiState.isSubmittingForm,
                    modifier = Modifier.fillMaxWidth()
                )

                if (uiState.formType == AccountType.BANK) {
                    OutlinedTextField(
                        value = uiState.formBankCode,
                        onValueChange = { onEvent(AccountUiEvent.OnFormBankCodeChanged(it.uppercase())) },
                        label = { Text(stringResource(id = R.string.m1_acc_form_bank_code_label)) },
                        leadingIcon = { Icon(Icons.Default.AccountBalance, contentDescription = null) },
                        singleLine = true,
                        isError = uiState.formBankError != null,
                        enabled = !uiState.isSubmittingForm,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = uiState.formBankName,
                    onValueChange = { onEvent(AccountUiEvent.OnFormBankNameChanged(it)) },
                    label = { Text(stringResource(id = R.string.account_form_bank_name_label)) },
                    leadingIcon = { Icon(Icons.Default.AccountBalance, contentDescription = null) },
                    singleLine = true,
                    enabled = !uiState.isSubmittingForm,
                    modifier = Modifier.fillMaxWidth()
                )

                if (uiState.formType == AccountType.BANK) {
                    OutlinedTextField(
                        value = uiState.formBranch,
                        onValueChange = { onEvent(AccountUiEvent.OnFormBranchChanged(it)) },
                        label = { Text(stringResource(id = R.string.account_form_branch_label)) },
                        leadingIcon = { Icon(Icons.Default.LocationCity, contentDescription = null) },
                        singleLine = true,
                        enabled = !uiState.isSubmittingForm,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = uiState.formAccountHolderName,
                    onValueChange = { onEvent(AccountUiEvent.OnFormHolderNameChanged(it)) },
                    label = { Text(stringResource(id = R.string.account_form_holder_label)) },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    singleLine = true,
                    enabled = !uiState.isSubmittingForm,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Initial Balance with Live Currency Formatting (Only allowed on Create)
            if (!isEditing) {
                OutlinedTextField(
                    value = uiState.formInitialBalance,
                    onValueChange = { input ->
                        val digits = input.filter { it.isDigit() }
                        onEvent(AccountUiEvent.OnFormInitialBalanceChanged(digits))
                    },
                    label = { Text(stringResource(id = R.string.account_form_initial_balance_label)) },
                    leadingIcon = { Icon(Icons.Default.Payments, contentDescription = null) },
                    visualTransformation = CurrencyAmountVisualTransformation(),
                    isError = uiState.formInitialBalanceError != null,
                    supportingText = uiState.formInitialBalanceError?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    enabled = !uiState.isSubmittingForm,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Is Default Switch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(id = R.string.account_form_is_default_label),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = uiState.formIsDefault,
                    onCheckedChange = { onEvent(AccountUiEvent.OnFormIsDefaultChanged(it)) },
                    enabled = !uiState.isSubmittingForm
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { onEvent(AccountUiEvent.OnDismissCreateEditDialog) },
                    enabled = !uiState.isSubmittingForm,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(stringResource(id = R.string.account_btn_cancel))
                }

                Button(
                    onClick = { onEvent(AccountUiEvent.OnSubmitForm) },
                    enabled = !uiState.isSubmittingForm && uiState.formName.isNotBlank(),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                ) {
                    if (uiState.isSubmittingForm) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = if (isEditing) stringResource(id = R.string.account_btn_save)
                        else stringResource(id = R.string.account_btn_submit_create)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}
