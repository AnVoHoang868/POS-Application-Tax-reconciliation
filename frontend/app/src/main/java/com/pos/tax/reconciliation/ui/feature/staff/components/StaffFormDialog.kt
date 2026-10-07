package com.pos.tax.reconciliation.ui.feature.staff.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.staff.StaffDialog
import com.pos.tax.reconciliation.ui.feature.staff.StaffListUiEvent
import com.pos.tax.reconciliation.ui.feature.staff.StaffListUiState
import com.pos.tax.reconciliation.ui.feature.staff.roleLabelRes

@Composable
internal fun StaffFormDialog(
    form: StaffDialog.Form,
    uiState: StaffListUiState,
    onEvent: (StaffListUiEvent) -> Unit
) {
    val creating = form.editing == null
    val busy = uiState.isSubmitting

    AppDialog(
        title = stringResource(
            id = if (creating) R.string.m1_staff_form_title_create else R.string.m1_staff_form_title_edit
        ),
        icon = if (creating) Icons.Default.PersonAdd else Icons.Default.Edit,
        loading = busy,
        confirmLabel = stringResource(
            id = if (creating) R.string.m1_staff_btn_create else R.string.m1_staff_btn_save
        ),
        dismissLabel = stringResource(id = R.string.m1_btn_cancel),
        onConfirm = { onEvent(StaffListUiEvent.OnSubmitForm) },
        onDismiss = { onEvent(StaffListUiEvent.OnDismissDialog) }
    ) {
        AppTextField(
            value = form.fullName,
            onValueChange = { onEvent(StaffListUiEvent.OnFullNameChanged(it)) },
            label = stringResource(id = R.string.m1_staff_form_full_name),
            leadingIcon = Icons.Default.Person,
            error = form.errors.fullName,
            capitalization = KeyboardCapitalization.Words,
            maxLength = 255,
            enabled = !busy
        )
        AppTextField(
            value = form.email,
            onValueChange = { onEvent(StaffListUiEvent.OnEmailChanged(it)) },
            label = stringResource(id = R.string.m1_staff_form_email),
            leadingIcon = Icons.Default.AlternateEmail,
            error = form.errors.email,
            keyboardType = KeyboardType.Email,
            maxLength = 255,
            enabled = !busy
        )
        if (creating) {
            AppTextField(
                value = form.username,
                onValueChange = { onEvent(StaffListUiEvent.OnUsernameChanged(it)) },
                label = stringResource(id = R.string.m1_staff_form_username),
                leadingIcon = Icons.Default.Badge,
                error = form.errors.username,
                maxLength = 100,
                enabled = !busy
            )
        }
        AppTextField(
            value = form.phone,
            onValueChange = { onEvent(StaffListUiEvent.OnPhoneChanged(it)) },
            label = stringResource(id = R.string.m1_staff_form_phone),
            leadingIcon = Icons.Default.Phone,
            error = form.errors.phone,
            keyboardType = KeyboardType.Phone,
            imeAction = if (creating) ImeAction.Next else ImeAction.Done,
            maxLength = 20,
            enabled = !busy
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(id = R.string.m1_staff_form_role),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(UserRole.STAFF, UserRole.MANAGER).forEach { role ->
                    FilterChip(
                        selected = form.role == role,
                        onClick = { onEvent(StaffListUiEvent.OnRoleChanged(role)) },
                        enabled = !busy,
                        label = { Text(stringResource(id = roleLabelRes(role))) }
                    )
                }
            }
        }

        if (creating) {
            AppTextField(
                value = form.password,
                onValueChange = { onEvent(StaffListUiEvent.OnPasswordChanged(it)) },
                label = stringResource(id = R.string.m1_staff_form_password),
                leadingIcon = Icons.Default.Key,
                error = form.errors.password,
                helper = stringResource(id = R.string.m1_staff_password_note),
                imeAction = ImeAction.Done,
                maxLength = 100,
                enabled = !busy
            )
            GenerateButton(enabled = !busy) { onEvent(StaffListUiEvent.OnGeneratePassword) }
        }

        val catalog = uiState.catalog
        if (catalog != null) {
            PermissionSection(
                flags = catalog.delegableFlags,
                selected = form.permissions,
                enabled = !busy,
                onToggle = { onEvent(StaffListUiEvent.OnPermissionToggled(it)) }
            )
        }
    }
}
