package com.pos.tax.reconciliation.ui.feature.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Password
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.security.BiometricHelper
import com.pos.tax.reconciliation.core.security.PinCheck
import com.pos.tax.reconciliation.core.security.PinHasher
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppPinField
import com.pos.tax.reconciliation.ui.common.DialogMessage

@Composable
private fun BiometricRow(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Text(
            text = stringResource(R.string.m1_lock_enable_biometric),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Hộp thoại đặt PIN mới (kèm tùy chọn sinh trắc khi thiết bị hỗ trợ). */
@Composable
fun SetPinDialog(
    title: String,
    description: String?,
    requireCurrentPin: Boolean,
    currentPinError: String?,
    dismissLabel: String,
    onConfirm: (currentPin: String, newPin: String, biometric: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val bioAvailable = remember { BiometricHelper.isAvailable(context) }
    var current by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf(bioAvailable) }
    var showError by remember { mutableStateOf(false) }

    val invalid = !PinHasher.isValidPin(pin)
    val mismatch = pin != confirm
    val currentInvalid = requireCurrentPin && !PinHasher.isValidPin(current)

    AppDialog(
        title = title,
        icon = Icons.Default.Lock,
        onDismiss = onDismiss,
        dismissLabel = dismissLabel,
        confirmLabel = stringResource(R.string.m1_lock_save),
        onConfirm = {
            if (invalid || mismatch || currentInvalid) showError = true
            else onConfirm(current, pin, bio && bioAvailable)
        }
    ) {
        if (description != null) DialogMessage(description)
        if (requireCurrentPin) {
            AppPinField(
                value = current,
                onValueChange = { current = it },
                label = stringResource(R.string.m1_lock_current_pin),
                error = currentPinError
            )
        }
        AppPinField(
            value = pin,
            onValueChange = { pin = it },
            label = stringResource(R.string.m1_lock_new_pin),
            error = if (showError && invalid) stringResource(R.string.m1_lock_pin_invalid) else null
        )
        AppPinField(
            value = confirm,
            onValueChange = { confirm = it },
            label = stringResource(R.string.m1_lock_confirm_pin),
            error = if (showError && !invalid && mismatch) stringResource(R.string.m1_lock_pin_mismatch) else null,
            imeAction = ImeAction.Done
        )
        if (bioAvailable) BiometricRow(bio) { bio = it }
    }
}

/** Lần đầu sau đăng nhập: mời đặt PIN (có thể để sau). Đặt trong màn hình chính. */
@Composable
fun AppLockSetupPrompt(viewModel: AppLockViewModel = hiltViewModel()) {
    val lock by viewModel.lockState.collectAsState()
    val loggedIn by viewModel.isLoggedIn.collectAsState()
    val dismissed by viewModel.setupDismissed.collectAsState()
    if (!lock.loaded || lock.pinSet || !loggedIn || dismissed) return
    SetPinDialog(
        title = stringResource(R.string.m1_lock_setup_title),
        description = stringResource(R.string.m1_lock_setup_desc),
        requireCurrentPin = false, currentPinError = null,
        dismissLabel = stringResource(R.string.m1_lock_later),
        onConfirm = { _, pin, bio -> viewModel.setPin(pin, bio) {} },
        onDismiss = { viewModel.dismissSetup() }
    )
}

private enum class LockSettingsMode { MENU, CHANGE, DISABLE }

/** Cài đặt khóa ứng dụng: đặt PIN, đổi PIN, bật/tắt sinh trắc, tắt khóa. */
@Composable
fun AppLockSettingsDialog(onDismiss: () -> Unit, viewModel: AppLockViewModel = hiltViewModel()) {
    val lock by viewModel.lockState.collectAsState()
    val context = LocalContext.current
    val bioAvailable = remember { BiometricHelper.isAvailable(context) }
    var mode by remember { mutableStateOf(LockSettingsMode.MENU) }
    var pinError by remember { mutableStateOf<String?>(null) }
    val wrongPin = stringResource(R.string.m1_lock_wrong_pin_short)

    if (!lock.pinSet) {
        SetPinDialog(
            title = stringResource(R.string.m1_lock_settings_title),
            description = stringResource(R.string.m1_lock_setup_desc),
            requireCurrentPin = false, currentPinError = null,
            dismissLabel = stringResource(R.string.m1_lock_cancel),
            onConfirm = { _, pin, bio -> viewModel.setPin(pin, bio) { onDismiss() } },
            onDismiss = onDismiss
        )
        return
    }

    when (mode) {
        LockSettingsMode.CHANGE -> SetPinDialog(
            title = stringResource(R.string.m1_lock_change_pin), description = null,
            requireCurrentPin = true, currentPinError = pinError,
            dismissLabel = stringResource(R.string.m1_lock_cancel),
            onConfirm = { cur, pin, bio ->
                viewModel.changePin(cur, pin, bio) { check ->
                    when (check) {
                        PinCheck.OK -> onDismiss()
                        PinCheck.WRONG -> pinError = wrongPin
                        PinCheck.TOO_MANY_ATTEMPTS -> viewModel.logout()
                    }
                }
            },
            onDismiss = { mode = LockSettingsMode.MENU; pinError = null }
        )

        LockSettingsMode.DISABLE -> {
            var cur by remember { mutableStateOf("") }
            AppDialog(
                title = stringResource(R.string.m1_lock_disable),
                icon = Icons.Default.LockOpen,
                destructive = true,
                onDismiss = { mode = LockSettingsMode.MENU; pinError = null },
                dismissLabel = stringResource(R.string.m1_lock_cancel),
                confirmLabel = stringResource(R.string.m1_lock_disable),
                confirmEnabled = PinHasher.isValidPin(cur),
                onConfirm = {
                    viewModel.disable(cur) { check ->
                        when (check) {
                            PinCheck.OK -> onDismiss()
                            PinCheck.WRONG -> pinError = wrongPin
                            PinCheck.TOO_MANY_ATTEMPTS -> viewModel.logout()
                        }
                    }
                }
            ) {
                AppPinField(
                    value = cur,
                    onValueChange = { cur = it; pinError = null },
                    label = stringResource(R.string.m1_lock_current_pin),
                    error = pinError,
                    imeAction = ImeAction.Done,
                    autoFocus = true
                )
            }
        }

        LockSettingsMode.MENU -> AppDialog(
            title = stringResource(R.string.m1_lock_settings_title),
            icon = Icons.Default.Lock,
            onDismiss = onDismiss,
            confirmLabel = stringResource(R.string.m1_lock_close),
            onConfirm = onDismiss
        ) {
            DialogMessage(stringResource(R.string.m1_lock_settings_desc))
            if (bioAvailable) {
                BiometricRow(lock.biometricEnabled) { viewModel.setBiometric(it) }
            }
            OutlinedButton(
                onClick = { mode = LockSettingsMode.CHANGE },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Default.Password, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.m1_lock_change_pin))
            }
            OutlinedButton(
                onClick = { mode = LockSettingsMode.DISABLE },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.m1_lock_disable))
            }
        }
    }
}
