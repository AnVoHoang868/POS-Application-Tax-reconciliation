package com.pos.tax.reconciliation.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Chuyển động cho logo/biểu tượng thương hiệu (splash, đăng nhập):
 *  1. xuất hiện một lần: bật lên kiểu lò xo, xoay nhẹ về thẳng;
 *  2. sau đó nổi lên xuống rất nhẹ;
 *  3. hai vòng sóng mờ lan ra phía sau, lệch pha nhau.
 * Mọi giá trị chỉ đọc trong draw/graphicsLayer nên không gây recompose liên tục.
 */
@Composable
fun BrandLogoMotion(
    modifier: Modifier = Modifier,
    haloColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "brand")
    val ripple = infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing)),
        label = "ripple"
    )
    val bob = infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob"
    )
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow))
    }

    Box(
        modifier = modifier
            .drawBehind {
                val base = size.minDimension / 2f
                val entered = enter.value.coerceIn(0f, 1f)
                listOf(0f, 0.5f).forEach { offset ->
                    val p = (ripple.value + offset) % 1f
                    drawCircle(
                        color = haloColor.copy(alpha = (1f - p) * 0.16f * entered),
                        radius = base * (1f + 0.9f * p)
                    )
                }
            }
            .graphicsLayer {
                val e = enter.value
                val scale = 0.55f + 0.45f * e
                scaleX = scale
                scaleY = scale
                alpha = e.coerceIn(0f, 1f)
                rotationZ = (1f - e) * -14f
                translationY = bob.value * 4.dp.toPx() * e.coerceIn(0f, 1f)
            },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/** Biểu tượng nhỏ (icon tiêu đề mục) bật lên một lần kiểu lò xo. */
fun Modifier.popIn(delayMillis: Int = 0): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(delayMillis.toLong())
        progress.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
    }
    graphicsLayer {
        val p = progress.value
        scaleX = p
        scaleY = p
        alpha = p.coerceIn(0f, 1f)
        rotationZ = (1f - p) * -20f
    }
}
