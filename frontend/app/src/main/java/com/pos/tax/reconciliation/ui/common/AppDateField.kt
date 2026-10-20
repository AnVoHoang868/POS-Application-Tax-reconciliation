package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate

/**
 * Ô chọn ngày chuẩn (UIRule: dùng Date Picker, không cho gõ tay). Giá trị là "mốc ngày" của DatePicker
 * (00:00 UTC của ngày chọn). Lỗi hiện đỏ ngay dưới ô.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDateField(
    pickMillis: Long?,
    onPicked: (Long) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    enabled: Boolean = true
) {
    var showPicker by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    LaunchedEffect(interaction, enabled) {
        interaction.interactions.collect { if (enabled && it is PressInteraction.Release) showPicker = true }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
        )
        OutlinedTextField(
            value = IsoDate.formatPickerDate(pickMillis),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            isError = error != null,
            placeholder = { Text(stringResource(R.string.m4_voucher_pick_date)) },
            trailingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = stringResource(R.string.m4_voucher_pick_date)) },
            supportingText = error?.let { message -> { Text(message) } },
            shape = RoundedCornerShape(14.dp),
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (showPicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = pickMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let(onPicked)
                        showPicker = false
                    },
                    enabled = state.selectedDateMillis != null
                ) { Text(stringResource(R.string.m4_date_pick_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text(stringResource(R.string.m1_btn_cancel)) }
            }
        ) {
            DatePicker(state = state)
        }
    }
}
