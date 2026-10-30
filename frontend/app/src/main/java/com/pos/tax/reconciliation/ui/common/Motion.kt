package com.pos.tax.reconciliation.ui.common

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** Thời lượng chuyển động (ms) của M9: ngắn, không chặn thao tác ở quầy. */
object PosMotion {
    const val PRESS = 100
    const val SHORT = 150
    const val MEDIUM = 220
    const val COUNT = 450
    const val CHECK = 320
    const val SHIMMER = 1200
}

/** true khi người dùng tắt hoạt ảnh của hệ thống: mọi chuyển động của M9 chuyển thành tức thời. */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** Đọc cài đặt "tỉ lệ thời lượng hoạt ảnh = 0"; làm mới khi quay lại màn hình. */
@Composable
fun rememberReduceMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    var reduce by remember { mutableStateOf(readReduce(resolver)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { reduce = readReduce(resolver) }
    return reduce
}

private fun readReduce(resolver: android.content.ContentResolver): Boolean =
    Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/**
 * Số đếm lên tới [target] trong 450 ms (lần đầu từ 0). Trả giá trị đích ngay khi [enabled] sai hoặc giảm chuyển động.
 * Trình đọc màn hình phải dùng giá trị ĐÍCH (đặt trong ngữ nghĩa), không dùng giá trị trung gian.
 */
@Composable
fun rememberCountUp(target: Long, enabled: Boolean = true): Long {
    val reduce = LocalReduceMotion.current
    val anim = remember { Animatable(if (enabled && !reduce) 0f else target.toFloat()) }
    LaunchedEffect(target, enabled, reduce) {
        if (!enabled || reduce) anim.snapTo(target.toFloat())
        else anim.animateTo(target.toFloat(), tween(PosMotion.COUNT, easing = LinearOutSlowInEasing))
    }
    return anim.value.toLong()
}

/** Co nhẹ khi nhấn (0,98): 100 ms vào, 150 ms trả. Không làm gì khi giảm chuyển động. */
@Composable
fun Modifier.pressScale(source: InteractionSource, pressed: Float = 0.98f): Modifier {
    val reduce = LocalReduceMotion.current
    val isPressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reduce) pressed else 1f,
        animationSpec = tween(if (isPressed) PosMotion.PRESS else PosMotion.SHORT),
        label = "pressScale"
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}
