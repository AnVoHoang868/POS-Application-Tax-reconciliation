package com.pos.tax.reconciliation.ui.feature.pos.cart.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.FieldError
import com.pos.tax.reconciliation.ui.common.asText

/**
 * Hộp thoại serial/IMEI (AGENT_FRONTEND 9.1): hiện trước khi thêm hàng có bảo hành vào giỏ; mỗi đơn vị
 * một serial. Nút xác nhận mờ khi chuỗi rỗng; có nút quét camera.
 */
@Composable
internal fun SerialInputDialog(
    productName: String,
    serial: String,
    error: FieldError?,
    onSerialChange: (String) -> Unit,
    onScan: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AppDialog(
        title = stringResource(R.string.pos_warranty_serial_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.common_confirm),
        dismissLabel = stringResource(R.string.common_cancel),
        confirmEnabled = serial.isNotBlank(),
        onConfirm = onConfirm
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.pos_warranty_serial_prompt, productName),
                style = MaterialTheme.typography.bodyMedium
            )
            AppTextField(
                value = serial,
                onValueChange = onSerialChange,
                label = stringResource(R.string.pos_serial_imei_label),
                error = error.asText(),
                maxLength = 100
            )
            IconButton(onClick = onScan) {
                Icon(Icons.Default.QrCodeScanner, stringResource(R.string.pos_scan_serial_hint))
            }
        }
    }
}
