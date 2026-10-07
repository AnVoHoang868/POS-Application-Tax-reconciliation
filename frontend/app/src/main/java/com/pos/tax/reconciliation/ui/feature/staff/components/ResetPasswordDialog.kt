package com.pos.tax.reconciliation.ui.feature.staff.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.feature.staff.StaffDialog
import com.pos.tax.reconciliation.ui.feature.staff.StaffListUiEvent

@Composable
internal fun ResetPasswordDialog(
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
