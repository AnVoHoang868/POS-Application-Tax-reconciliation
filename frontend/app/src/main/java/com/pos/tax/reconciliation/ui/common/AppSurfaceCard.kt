package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.theme.PosElevation
import com.pos.tax.reconciliation.ui.theme.PosRadius

/**
 * Thẻ M9 có chiều sâu nhẹ. Sáng: nền surface, viền outlineVariant, bóng nhẹ. Tối: tách khỏi nền nhờ sắc độ
 * (surfaceContainer / surfaceContainerHigh khi [raised]), không viền, không bóng.
 */
@Composable
fun AppSurfaceCard(
    modifier: Modifier = Modifier,
    raised: Boolean = false,
    tone: Color? = null,
    shape: Shape = RoundedCornerShape(PosRadius.card),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val color = tone ?: when {
        !dark -> scheme.surface
        raised -> scheme.surfaceContainerHigh
        else -> scheme.surfaceContainer
    }
    val border = if (dark) null else BorderStroke(1.dp, scheme.outlineVariant)
    val shadow = if (dark) 0.dp else if (raised) PosElevation.raised else PosElevation.card
    if (onClick == null) {
        Surface(shape = shape, color = color, border = border, shadowElevation = shadow, modifier = modifier.fillMaxWidth()) {
            Column(content = content)
        }
    } else {
        val source = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick, interactionSource = source, shape = shape, color = color, border = border,
            shadowElevation = shadow, modifier = modifier.fillMaxWidth().pressScale(source)
        ) {
            Column(content = content)
        }
    }
}
