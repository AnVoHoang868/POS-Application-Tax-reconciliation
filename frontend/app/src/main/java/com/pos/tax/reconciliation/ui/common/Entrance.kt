package com.pos.tax.reconciliation.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Hiệu ứng xuất hiện một lần khi vào màn: mờ dần + trượt nhẹ từ dưới lên.
 * Không lặp, không tốn pin; [delayMillis] dùng để các khối hiện lần lượt.
 */
fun Modifier.entrance(delayMillis: Int = 0, offset: Dp = 12.dp): Modifier = composed {
    val progress = remember { Animatable(0f) }
    val offsetPx = with(LocalDensity.current) { offset.toPx() }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(durationMillis = 260, delayMillis = delayMillis, easing = FastOutSlowInEasing))
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * offsetPx
    }
}
