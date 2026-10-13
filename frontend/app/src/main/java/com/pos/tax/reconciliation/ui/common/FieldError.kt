package com.pos.tax.reconciliation.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/**
 * Lỗi dưới ô nhập. ViewModel không giữ chuỗi dịch: lỗi kiểm tra ở máy khách là [Res],
 * lỗi do máy chủ trả (đã có nội dung hiển thị) là [Text].
 */
sealed interface FieldError {
    data class Res(@StringRes val id: Int) : FieldError
    data class Text(val value: String) : FieldError
}

@Composable
fun FieldError?.asText(): String? = when (this) {
    null -> null
    is FieldError.Res -> stringResource(id)
    is FieldError.Text -> value
}
