package com.pos.tax.reconciliation.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Tiến trình quét (0..1) dùng chung cho cả khối khung xương: một InfiniteTransition duy nhất. */
private val LocalShimmerProgress = compositionLocalOf<State<Float>?> { null }

/** Gốc của một khối khung xương: tạo MỘT transition và chia cho mọi [shimmer] bên trong. */
@Composable
fun SkeletonScope(content: @Composable () -> Unit) {
    val reduce = LocalReduceMotion.current
    val progress: State<Float> = if (reduce) {
        androidx.compose.runtime.remember { mutableFloatStateOf(0f) }
    } else {
        rememberInfiniteTransition(label = "m9_shimmer").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(PosMotion.SHIMMER, easing = LinearEasing), RepeatMode.Restart),
            label = "m9_shimmer_progress"
        )
    }
    CompositionLocalProvider(LocalShimmerProgress provides progress, content = content)
}

/** Nền khung xương: gradient quét ngang (chỉ đọc tiến trình ở giai đoạn vẽ); giảm chuyển động thì màu phẳng. */
fun Modifier.shimmer(): Modifier = composed {
    val progress = LocalShimmerProgress.current
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val light = lerp(base, MaterialTheme.colorScheme.surface, 0.55f)
    drawBehind {
        if (progress == null) {
            drawRect(base)
        } else {
            val w = size.width.coerceAtLeast(1f)
            val x = (progress.value * 2f - 0.5f) * w * 1.5f
            drawRect(
                Brush.linearGradient(
                    colors = listOf(base, light, base),
                    start = Offset(x - w * 0.5f, 0f),
                    end = Offset(x + w * 0.5f, 0f)
                )
            )
        }
    }
}

/** Một khối khung xương bo góc. */
@Composable
fun ShimmerBlock(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
) {
    androidx.compose.foundation.layout.Box(modifier.clip(shape).shimmer())
}
