package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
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
import com.pos.tax.reconciliation.core.util.VnDate

/** Năm nhỏ nhất bộ chọn ngày cho chọn (mặc định); màn cần ngày cũ hơn truyền `minYear` riêng. */
const val MIN_PICKER_YEAR = 2020

/**
 * Ô chọn chỉ đọc (danh mục, tài khoản, thời điểm): chạm mở bảng chọn, không gõ tay. Cao tối thiểu 56dp.
 * [highlightError] viền đỏ không kèm chữ (ví dụ ô tài khoản khi báo thiếu số dư dưới ô số tiền).
 */
@Composable
fun ChoiceField(
    label: String,
    value: String?,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    highlightError: Boolean = false,
    enabled: Boolean = true,
    helper: String? = null
) {
    val interaction = remember { MutableInteractionSource() }
    LaunchedEffect(interaction, enabled) {
        interaction.interactions.collect { if (enabled && it is PressInteraction.Release) onClick() }
    }
    Column(modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
        )
        OutlinedTextField(
            value = value.orEmpty(),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            isError = error != null || highlightError,
            placeholder = { Text(placeholder) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
            supportingText = (error ?: helper)?.let { text -> { Text(text) } },
            shape = RoundedCornerShape(16.dp),
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
        )
    }
}

/** Hộp chọn một ngày có giới hạn [minDate]..[maxDate] (giờ Việt Nam) và năm hợp lệ; không cho gõ tay. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VnDatePickerDialog(
    initial: VnDate?,
    minDate: VnDate?,
    maxDate: VnDate,
    onPicked: (VnDate) -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String = stringResource(R.string.m4_date_pick_confirm),
    minYear: Int = MIN_PICKER_YEAR
) {
    val minMillis = minDate?.toPickerMillis()
    val maxMillis = maxDate.toPickerMillis()
    val firstYear = minDate?.year?.coerceAtLeast(minYear) ?: minYear
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.takeIf { (minDate == null || it >= minDate) && it <= maxDate }?.toPickerMillis(),
        yearRange = firstYear..maxDate.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                utcTimeMillis <= maxMillis && (minMillis == null || utcTimeMillis >= minMillis)

            override fun isSelectableYear(year: Int): Boolean = year in firstYear..maxDate.year
        }
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onPicked(VnDate.fromPickerMillis(it)) } },
                enabled = state.selectedDateMillis != null,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.m1_btn_cancel))
            }
        }
    ) {
        DatePicker(state = state)
    }
}

/** Ô chọn ngày ("Từ ngày", "Đến ngày"): bấm mở [VnDatePickerDialog]. Không gõ tay. */
@Composable
fun VnDateField(
    label: String,
    value: VnDate?,
    minDate: VnDate?,
    maxDate: VnDate,
    onPicked: (VnDate) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    minYear: Int = MIN_PICKER_YEAR,
    enabled: Boolean = true
) {
    var show by remember { mutableStateOf(false) }
    ChoiceField(
        label = label,
        value = value?.toDisplay(),
        placeholder = stringResource(R.string.m4_voucher_pick_date),
        onClick = { show = true },
        modifier = modifier,
        error = error,
        enabled = enabled
    )
    if (show) {
        VnDatePickerDialog(
            initial = value,
            minDate = minDate,
            maxDate = maxDate,
            minYear = minYear,
            onPicked = { onPicked(it); show = false },
            onDismiss = { show = false }
        )
    }
}
