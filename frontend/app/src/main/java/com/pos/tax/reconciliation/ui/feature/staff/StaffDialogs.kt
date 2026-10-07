package com.pos.tax.reconciliation.ui.feature.staff

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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
import com.pos.tax.reconciliation.ui.common.DialogMessage

@Composable
fun StaffDialogs(
    uiState: StaffListUiState,
    onEvent: (StaffListUiEvent) -> Unit
) {
    when (val dialog = uiState.dialog) {
        null -> Unit
        is StaffDialog.Form -> StaffFormDialog(dialog, uiState, onEvent)
        is StaffDialog.ResetPassword -> ResetPasswordDialog(dialog, uiState.isSubmitting, onEvent)
        is StaffDialog.ConfirmLock -> {
            val locking = dialog.user.status.equals("ACTIVE", ignoreCase = true)
            val name = dialog.user.fullName.ifEmpty { dialog.user.username }
            AppDialog(
                title = stringResource(id = if (locking) R.string.m1_staff_lock_title else R.string.m1_staff_unlock_title),
                icon = if (locking) Icons.Default.Lock else Icons.Default.LockOpen,
                destructive = locking,
                loading = uiState.isSubmitting,
                confirmLabel = stringResource(id = if (locking) R.string.m1_staff_btn_lock else R.string.m1_staff_btn_unlock),
                dismissLabel = stringResource(id = R.string.m1_btn_cancel),
                onConfirm = { onEvent(StaffListUiEvent.OnConfirmLock) },
                onDismiss = { onEvent(StaffListUiEvent.OnDismissDialog) }
            ) {
                DialogMessage(
                    stringResource(
                        id = if (locking) R.string.m1_staff_lock_msg else R.string.m1_staff_unlock_msg,
                        name
                    )
                )
            }
        }
        is StaffDialog.ConfirmDelete -> AppDialog(
            title = stringResource(id = R.string.m1_staff_delete_title),
            icon = Icons.Default.Delete,
            destructive = true,
            loading = uiState.isSubmitting,
            confirmLabel = stringResource(id = R.string.m1_btn_delete),
            dismissLabel = stringResource(id = R.string.m1_btn_cancel),
            onConfirm = { onEvent(StaffListUiEvent.OnConfirmDelete) },
            onDismiss = { onEvent(StaffListUiEvent.OnDismissDialog) }
        ) {
            DialogMessage(
                stringResource(
                    id = R.string.m1_staff_delete_msg,
                    dialog.user.fullName.ifEmpty { dialog.user.username }
                )
            )
        }
    }
}

@Composable
private fun ResetPasswordDialog(
    dialog: StaffDialog.ResetPassword,
    isSubmitting: Boolean,
    onEvent: (StaffListUiEvent) -> Unit
) {
    AppDialog(
        title = stringResource(id = R.string.m1_staff_reset_title),
        icon = Icons.Default.Key,
        loading = isSubmitting,
        confirmLabel = stringResource(id = R.string.m1_staff_reset_confirm),
        dismissLabel = stringResource(id = R.string.m1_btn_cancel),
        onConfirm = { onEvent(StaffListUiEvent.OnConfirmResetPassword) },
        onDismiss = { onEvent(StaffListUiEvent.OnDismissDialog) }
    ) {
        DialogMessage(
            stringResource(
                id = R.string.m1_staff_reset_desc,
                dialog.user.fullName.ifEmpty { dialog.user.username }
            )
        )
        AppTextField(
            value = dialog.password,
            onValueChange = { onEvent(StaffListUiEvent.OnResetPasswordChanged(it)) },
            label = stringResource(id = R.string.m1_staff_form_password),
            leadingIcon = Icons.Default.Key,
            error = dialog.error,
            helper = stringResource(id = R.string.m1_password_rule_hint),
            imeAction = ImeAction.Done,
            onImeAction = { onEvent(StaffListUiEvent.OnConfirmResetPassword) },
            maxLength = 100,
            enabled = !isSubmitting
        )
        GenerateButton(enabled = !isSubmitting) { onEvent(StaffListUiEvent.OnGenerateResetPassword) }
    }
}

@Composable
private fun GenerateButton(enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(6.dp))
        Text(stringResource(id = R.string.m1_staff_generate))
    }
}

@Composable
private fun StaffFormDialog(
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

@Composable
private fun PermissionSection(
    flags: Collection<String>,
    selected: Collection<String>,
    enabled: Boolean,
    onToggle: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = stringResource(id = R.string.m1_staff_permissions_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(id = R.string.m1_staff_permissions_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
            )
            flags.forEach { flag ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = permissionLabel(flag),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    Switch(
                        checked = flag in selected,
                        onCheckedChange = { onToggle(flag) },
                        enabled = enabled
                    )
                }
            }
        }
    }
}

@Composable
fun permissionLabel(flag: String): String {
    val res = when (flag) {
        "sale.create" -> R.string.m1_perm_sale_create
        "price.override" -> R.string.m1_perm_price_override
        "discount.manual" -> R.string.m1_perm_discount_manual
        "payment.confirm_manual" -> R.string.m1_perm_payment_confirm_manual
        "return.create" -> R.string.m1_perm_return_create
        "return.approve" -> R.string.m1_perm_return_approve
        "product.write" -> R.string.m1_perm_product_write
        "customer.manage" -> R.string.m1_perm_customer_manage
        "import.create" -> R.string.m1_perm_import_create
        "debt.pay" -> R.string.m1_perm_debt_pay
        "stock.count" -> R.string.m1_perm_stock_count
        "stock.adjust.approve" -> R.string.m1_perm_stock_adjust_approve
        "cashbook.write" -> R.string.m1_perm_cashbook_write
        "account.manage" -> R.string.m1_perm_account_manage
        "reconciliation.manage" -> R.string.m1_perm_reconciliation_manage
        "report.view" -> R.string.m1_perm_report_view
        "tax.manage" -> R.string.m1_perm_tax_manage
        "ai.use" -> R.string.m1_perm_ai_use
        "user.manage" -> R.string.m1_perm_user_manage
        else -> null
    }
    return if (res != null) stringResource(id = res) else flag
}
