package com.pos.tax.reconciliation.ui.feature.staff

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole

@Composable
fun InviteStaffDialog(
    uiState: StaffListUiState,
    onEvent: (StaffListUiEvent) -> Unit
) {
    if (!uiState.showInviteDialog) return

    AlertDialog(
        onDismissRequest = { if (!uiState.isInviting) onEvent(StaffListUiEvent.OnDismissInviteDialog) },
        title = {
            Text(
                text = stringResource(id = R.string.staff_invite_dialog_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = uiState.inviteEmail,
                    onValueChange = { onEvent(StaffListUiEvent.OnInviteEmailChanged(it)) },
                    label = { Text(stringResource(id = R.string.staff_email_label)) },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                    isError = uiState.inviteEmailError != null,
                    supportingText = uiState.inviteEmailError?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    enabled = !uiState.isInviting,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = uiState.inviteFullName,
                    onValueChange = { onEvent(StaffListUiEvent.OnInviteFullNameChanged(it)) },
                    label = { Text(stringResource(id = R.string.staff_name_label)) },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    singleLine = true,
                    enabled = !uiState.isInviting,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = stringResource(id = R.string.staff_role_label),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    RadioButton(
                        selected = uiState.inviteRole == UserRole.STAFF,
                        onClick = { onEvent(StaffListUiEvent.OnInviteRoleChanged(UserRole.STAFF)) },
                        enabled = !uiState.isInviting
                    )
                    Text(text = stringResource(id = R.string.staff_role_staff))
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = uiState.inviteRole == UserRole.MANAGER,
                        onClick = { onEvent(StaffListUiEvent.OnInviteRoleChanged(UserRole.MANAGER)) },
                        enabled = !uiState.isInviting
                    )
                    Text(text = stringResource(id = R.string.staff_role_manager))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onEvent(StaffListUiEvent.OnSubmitInvite) },
                enabled = !uiState.isInviting
            ) {
                if (uiState.isInviting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(id = R.string.staff_btn_send_invite))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onEvent(StaffListUiEvent.OnDismissInviteDialog) },
                enabled = !uiState.isInviting
            ) {
                Text(stringResource(id = R.string.common_cancel))
            }
        }
    )
}
