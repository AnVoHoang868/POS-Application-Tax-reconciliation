package com.pos.tax.reconciliation.ui.common

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Đặt biểu tượng thanh trạng thái sang màu sáng khi một màn có đầu trang teal đậm hiển thị, trả lại khi rời màn.
 * Hai màn có thể cùng tồn tại trong lúc chuyển cảnh nên đếm số màn đang hiển thị và chỉ trả lại khi không còn màn nào.
 */
@Composable
fun LightStatusBarIcons() {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (controller != null) {
            if (activeHeroCount == 0) savedLightStatusBars = controller.isAppearanceLightStatusBars
            activeHeroCount++
            controller.isAppearanceLightStatusBars = false
        }
        onDispose {
            if (controller != null) {
                activeHeroCount--
                if (activeHeroCount == 0) controller.isAppearanceLightStatusBars = savedLightStatusBars
            }
        }
    }
}

private var activeHeroCount = 0
private var savedLightStatusBars = true
