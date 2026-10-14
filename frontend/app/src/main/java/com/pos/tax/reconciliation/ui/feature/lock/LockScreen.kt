package com.pos.tax.reconciliation.ui.feature.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppPinField
import androidx.compose.ui.text.input.ImeAction
import com.pos.tax.reconciliation.core.security.AppLockManager
import com.pos.tax.reconciliation.core.security.BiometricHelper
import com.pos.tax.reconciliation.core.security.PinCheck

/** Lớp phủ toàn màn hình, chặn mọi thao tác phía dưới cho tới khi nhập đúng PIN hoặc sinh trắc. */
@Composable
fun LockScreen(
    biometricEnabled: Boolean,
    failedAttempts: Int,
    onVerifyPin: (String, (PinCheck) -> Unit) -> Unit,
    onBiometricSuccess: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { BiometricHelper.findActivity(context) }
    val biometricAvailable = remember { BiometricHelper.isAvailable(context) }
    val canUseBiometric = biometricEnabled && activity != null && biometricAvailable
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }

    val bioTitle = stringResource(R.string.m1_lock_biometric_title)
    val bioNegative = stringResource(R.string.m1_lock_use_pin)
    val promptBiometric = {
        if (activity != null) {
            BiometricHelper.authenticate(activity, bioTitle, bioNegative, onBiometricSuccess, onFailure = {})
        }
    }
    LaunchedEffect(canUseBiometric) { if (canUseBiometric) promptBiometric() }

    // Nền phủ kín nhưng nội dung nằm trên vùng không bị bàn phím che; thấp quá thì cuộn được.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // nuốt chạm để không thao tác được màn hình bên dưới
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .systemBarsPadding()
            .imePadding()
    ) {
    val viewportHeight = maxHeight
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = viewportHeight)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.m1_lock_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(24.dp))
        AppPinField(
            value = pin,
            onValueChange = { digits ->
                pin = digits
                wrong = false
                if (digits.length == 4) {
                    onVerifyPin(digits) { result ->
                        when (result) {
                            PinCheck.OK -> Unit
                            PinCheck.WRONG -> { wrong = true; pin = "" }
                            PinCheck.TOO_MANY_ATTEMPTS -> onLogout()
                        }
                    }
                }
            },
            label = stringResource(R.string.m1_lock_pin_label),
            error = if (wrong) {
                stringResource(R.string.m1_lock_wrong_pin, (AppLockManager.MAX_ATTEMPTS - failedAttempts).coerceAtLeast(0))
            } else null,
            imeAction = ImeAction.Done,
            autoFocus = !canUseBiometric
        )
        if (canUseBiometric) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { promptBiometric() }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Fingerprint, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.m1_lock_use_biometric))
            }
        }
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = onLogout) {
            Text(stringResource(R.string.m1_lock_forgot), textAlign = TextAlign.Center)
        }
    }
    }
    }
}
