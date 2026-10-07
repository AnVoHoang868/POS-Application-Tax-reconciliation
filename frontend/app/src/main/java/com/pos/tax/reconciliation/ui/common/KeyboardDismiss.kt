package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

/**
 * Chạm vào vùng trống (không phải ô nhập, nút, ...) thì bỏ focus và ẩn bàn phím (UIRule 3.1).
 *
 * Con của vùng này (nút, ô nhập, mục danh sách có clickable) xử lý chạm trước nên chúng không bị ảnh hưởng;
 * cuộn vẫn hoạt động vì chỉ phản ứng với thao tác chạm ngắn.
 * Đã gắn sẵn trong [AppScreenScaffold]; chỉ dùng trực tiếp cho nội dung của Dialog (cửa sổ riêng).
 */
fun Modifier.clearFocusOnTapOutside(): Modifier = composed {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    pointerInput(Unit) {
        detectTapGestures(onTap = {
            focusManager.clearFocus()
            keyboardController?.hide()
        })
    }
}
