package com.pos.tax.reconciliation.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp

/** Dấu tick vẽ động trong vòng tròn tertiary: co 0,6 -> 1 (spring) và vẽ nét 320 ms. Giảm chuyển động thì hiện ngay. */
@Composable
fun AnimatedCheck(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.tertiary, tick: Color = MaterialTheme.colorScheme.onTertiary) {
    val reduce = LocalReduceMotion.current
    val progress = remember { Animatable(if (reduce) 1f else 0f) }
    val scale = remember { Animatable(if (reduce) 1f else 0.6f) }
    LaunchedEffect(reduce) {
        if (!reduce) {
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
    }
    LaunchedEffect(reduce) {
        if (!reduce) progress.animateTo(1f, tween(PosMotion.CHECK, easing = FastOutSlowInEasing))
    }
    Canvas(modifier.size(24.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value }) {
        drawCircle(color)
        val path = Path().apply {
            moveTo(size.width * 0.28f, size.height * 0.52f)
            lineTo(size.width * 0.44f, size.height * 0.68f)
            lineTo(size.width * 0.74f, size.height * 0.36f)
        }
        val measure = PathMeasure().apply { setPath(path, false) }
        val partial = Path()
        measure.getSegment(0f, measure.length * progress.value, partial, true)
        drawPath(partial, tick, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Thông báo nổi của M9: nền inverseSurface, tick vẽ động, nút hành động ("Xem") 48dp, đọc to (liveRegion). */
@Composable
fun AppToast(data: SnackbarData, modifier: Modifier = Modifier, showCheck: Boolean = true) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = scheme.inverseSurface,
        contentColor = scheme.inverseOnSurface,
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
        ) {
            if (showCheck) {
                AnimatedCheck()
                androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
            }
            Text(data.visuals.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            data.visuals.actionLabel?.let { label ->
                val actionDesc = (data.visuals as? ToastVisuals)?.actionDescription
                TextButton(
                    onClick = { data.performAction() },
                    modifier = Modifier.heightIn(min = 48.dp).then(
                        if (actionDesc != null) Modifier.semantics { contentDescription = actionDesc } else Modifier
                    )
                ) {
                    Text(label, color = scheme.inversePrimary)
                }
            }
        }
    }
}

/** Chỗ đặt toast; truyền vào `snackbarHost` của [AppScreenScaffold] (chỉ M9 dùng). */
@Composable
fun AppToastHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState = state, modifier = modifier) { data -> AppToast(data, showCheck = data.visuals.actionLabel != null) }
}

/** Nội dung toast có thêm mô tả đầy đủ cho nút hành động (trình đọc màn hình nghe "Xem phiếu PC000212"). */
data class ToastVisuals(
    override val message: String,
    override val actionLabel: String?,
    val actionDescription: String?,
    override val duration: androidx.compose.material3.SnackbarDuration = androidx.compose.material3.SnackbarDuration.Long,
    override val withDismissAction: Boolean = false
) : androidx.compose.material3.SnackbarVisuals
