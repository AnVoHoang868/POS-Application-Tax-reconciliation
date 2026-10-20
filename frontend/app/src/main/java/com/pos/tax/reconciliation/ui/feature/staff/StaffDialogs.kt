package com.pos.tax.reconciliation.ui.feature.staff

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.feature.staff.components.ResetPasswordDialog

@Composable
fun StaffDialogs(
    uiState: StaffListUiState,
    onEvent: (StaffListUiEvent) -> Unit
) {
    when (val dialog = uiState.dialog) {
        null -> Unit
        // Thêm / sửa nhân viên hiển thị ở màn riêng (StaffFormScreen) trong StaffListScreen, không còn là hộp thoại.
        is StaffDialog.Form -> Unit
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
