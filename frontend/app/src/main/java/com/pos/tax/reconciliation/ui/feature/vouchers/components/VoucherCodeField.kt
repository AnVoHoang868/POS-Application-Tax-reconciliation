package com.pos.tax.reconciliation.ui.feature.vouchers.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.voucher.VoucherCheck
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.vouchers.VOUCHER_CODE_MAX_LENGTH
import com.pos.tax.reconciliation.ui.feature.vouchers.voucherReasonRes

/**
 * Trạng thái ô nhập mã giảm giá ở màn bán hàng. ViewModel của màn đó gọi ValidateVoucherUseCase
 * rồi cập nhật bằng [withResult]; FE không tự tính số tiền giảm.
 */
data class VoucherApplyState(
    val code: String = "",
    val isChecking: Boolean = false,
    /** Kết quả hợp lệ đang được áp dụng cho đơn. */
    val applied: VoucherCheck? = null,
    @StringRes val errorRes: Int? = null
) {
    val canApply: Boolean get() = code.isNotBlank() && !isChecking

    fun withCode(value: String): VoucherApplyState = copy(
        code = value.uppercase().filter { it.isLetterOrDigit() || it == '_' || it == '-' },
        errorRes = null
    )

    fun checking(): VoucherApplyState = copy(isChecking = true, errorRes = null)

    fun withResult(check: VoucherCheck): VoucherApplyState =
        if (check.valid) copy(isChecking = false, applied = check, errorRes = null)
        else copy(isChecking = false, applied = null, errorRes = voucherReasonRes(check.reason))

    /** Lỗi gọi mạng: giữ mã đã nhập để thử lại. */
    fun withFailure(): VoucherApplyState = copy(isChecking = false, errorRes = R.string.m4_voucher_reason_unknown)

    fun removed(): VoucherApplyState = VoucherApplyState()
}

/** Ô nhập mã giảm giá: nhập mã, bấm Áp dụng; khi áp dụng được thì hiện mức giảm và nút Bỏ mã. */
@Composable
fun VoucherCodeField(
    state: VoucherApplyState,
    onCodeChange: (String) -> Unit,
    onApply: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val applied = state.applied
    if (applied != null) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = (applied.code ?: state.code) + " · " +
                        stringResource(R.string.m4_voucher_apply_success, CurrencyFormatter.formatVnd(applied.discountAmount)),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
                )
                TextButton(onClick = onRemove, enabled = enabled) { Text(stringResource(R.string.m4_voucher_remove)) }
            }
        }
        return
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
        modifier = modifier.fillMaxWidth()
    ) {
        AppTextField(
            value = state.code,
            onValueChange = onCodeChange,
            label = stringResource(R.string.m4_voucher_apply_label),
            error = state.errorRes?.let { stringResource(it) },
            maxLength = VOUCHER_CODE_MAX_LENGTH,
            capitalization = KeyboardCapitalization.Characters,
            imeAction = ImeAction.Done,
            onImeAction = { if (state.canApply) onApply() },
            enabled = enabled && !state.isChecking,
            modifier = Modifier.weight(1f)
        )
        Button(
            onClick = onApply,
            enabled = enabled && state.canApply,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.padding(top = 26.dp).height(56.dp)
        ) {
            if (state.isChecking) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            } else {
                Text(stringResource(R.string.m4_voucher_apply_btn))
            }
        }
    }
}
