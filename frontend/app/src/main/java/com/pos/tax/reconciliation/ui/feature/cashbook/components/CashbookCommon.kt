package com.pos.tax.reconciliation.ui.feature.cashbook.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.OfflineBanner
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

/** Dấu trừ thật (U+2212) cho số tiền chi, khác dấu gạch nối. */
private const val MINUS = "−"

/** "−1.500.000 đ" cho chi, "+300.000 đ" cho thu khác (thiết kế M9 mục 2.6a). */
fun formatSignedAmount(type: ExpenseType, amount: Long): String =
    (if (type == ExpenseType.EXPENSE) MINUS else "+") + MoneyInput.format(amount)

/** Số có dấu theo chiều của dòng sổ cái: âm = "−", dương = "+". */
fun formatSignedLedger(signed: Long): String =
    (if (signed < 0) MINUS else "+") + MoneyInput.format(Math.abs(signed))

/** Số tiền có thể âm (tồn quỹ cho phép âm): dấu "−" ở đầu, không thêm "+". */
fun formatBalance(amount: Long): String =
    if (amount < 0) MINUS + MoneyInput.format(Math.abs(amount)) else MoneyInput.format(amount)

/**
 * Hai biểu ngữ cố định dưới hero (thiết kế M9 mục 2.4): chỉ đọc (thuê bao hết hạn) rồi cần mạng.
 * Không đóng được, không phải phần tử chạm.
 */
@Composable
fun CashbookBanners(isReadOnly: Boolean, isOnline: Boolean, modifier: Modifier = Modifier) {
    Column(modifier) {
        if (isReadOnly) ReadOnlyBanner(stringResource(R.string.m9_banner_read_only))
        if (!isOnline) OfflineBanner(stringResource(R.string.m9_banner_offline))
    }
}

@Composable
fun ReadOnlyBanner(text: String, modifier: Modifier = Modifier) {
    Surface(color = SemanticWarning.copy(alpha = 0.18f), modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = SemanticWarning, modifier = Modifier.size(18.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

/** Khung xương một hàng danh sách; [tag] cho QA thấy trạng thái đang tải trong cây giao diện. */
@Composable
fun SkeletonRows(count: Int, modifier: Modifier = Modifier, tag: String = "m9_skeleton") {
    val transition = rememberInfiniteTransition(label = "m9_skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.3f, targetValue = 0.7f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "m9_skeleton_alpha"
    )
    val tone = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha)
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.testTag(tag).semantics { contentDescription = tag }
    ) {
        repeat(count) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).background(tone))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.fillMaxWidth(0.55f).height(16.dp).clip(RoundedCornerShape(6.dp)).background(tone))
                        Box(Modifier.fillMaxWidth(0.8f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(tone))
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.width(64.dp).height(16.dp).clip(RoundedCornerShape(6.dp)).background(tone))
                }
            }
        }
    }
}

/** Bảng đáy dùng chung của M9 (chọn danh mục, tài khoản, kỳ...). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashbookSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) { content() }
        }
    }
}

/** Một lựa chọn trong bảng đáy: cao tối thiểu 56dp, có dấu chọn. */
@Composable
fun SheetOptionRow(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (supporting != null) {
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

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
    confirmLabel: String = stringResource(R.string.m4_date_pick_confirm)
) {
    val minMillis = minDate?.toPickerMillis()
    val maxMillis = maxDate.toPickerMillis()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.takeIf { (minDate == null || it >= minDate) && it <= maxDate }?.toPickerMillis(),
        yearRange = (minDate?.year?.coerceAtLeast(MIN_YEAR) ?: MIN_YEAR)..maxDate.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                utcTimeMillis <= maxMillis && (minMillis == null || utcTimeMillis >= minMillis)

            override fun isSelectableYear(year: Int): Boolean =
                year in (minDate?.year?.coerceAtLeast(MIN_YEAR) ?: MIN_YEAR)..maxDate.year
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

private const val MIN_YEAR = 2020

/**
 * Ô chọn ngày ("Từ ngày", "Đến ngày"): bấm mở [VnDatePickerDialog]. Không gõ tay.
 */
@Composable
fun VnDateField(
    label: String,
    value: VnDate?,
    minDate: VnDate?,
    maxDate: VnDate,
    onPicked: (VnDate) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null
) {
    var show by remember { androidx.compose.runtime.mutableStateOf(false) }
    ChoiceField(
        label = label,
        value = value?.toDisplay(),
        placeholder = stringResource(R.string.m4_voucher_pick_date),
        onClick = { show = true },
        modifier = modifier,
        error = error
    )
    if (show) {
        VnDatePickerDialog(
            initial = value,
            minDate = minDate,
            maxDate = maxDate,
            onPicked = { onPicked(it); show = false },
            onDismiss = { show = false }
        )
    }
}

/** Nút chữ hoặc viền cao tối thiểu 48dp để đủ vùng chạm trong khối lỗi. */
@Composable
fun RetryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.heightIn(min = 48.dp)
    ) { Text(text) }
}

/** Màu chữ cho số tiền theo loại: thu = xanh, chi = trung tính (đỏ chỉ dành cho lỗi, xóa, hủy; C-7). */
@Composable
fun amountColor(type: ExpenseType, voided: Boolean): Color = when {
    voided -> MaterialTheme.colorScheme.onSurfaceVariant
    type == ExpenseType.OTHER_INCOME -> com.pos.tax.reconciliation.ui.theme.successContent()
    else -> MaterialTheme.colorScheme.onSurface
}
