package com.pos.tax.reconciliation.ui.common

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** Rung xác nhận của M9: lưu thành công, hủy thành công/lỗi chặn, chạm nút chốt. Không rung khi chạm chip hay đổi tab. */
class CashbookHaptics(private val view: View) {
    fun confirm() = perform(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
    )

    fun reject() = perform(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
    )

    fun tick() = perform(HapticFeedbackConstants.TEXT_HANDLE_MOVE)

    private fun perform(constant: Int) {
        view.performHapticFeedback(constant)
    }
}

@Composable
fun rememberCashbookHaptics(): CashbookHaptics {
    val view = LocalView.current
    return remember(view) { CashbookHaptics(view) }
}
