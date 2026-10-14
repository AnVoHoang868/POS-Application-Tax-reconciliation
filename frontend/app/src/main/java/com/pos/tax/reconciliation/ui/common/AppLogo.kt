package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.theme.AppWhite
import com.pos.tax.reconciliation.ui.theme.BrandAccent
import com.pos.tax.reconciliation.ui.theme.BrandDeep
import com.pos.tax.reconciliation.ui.theme.BrandGlow
import com.pos.tax.reconciliation.ui.theme.BrandPrimary
import com.pos.tax.reconciliation.ui.theme.BrandPrimaryDark
import com.pos.tax.reconciliation.ui.theme.OnBrandMuted

/**
 * Logo PosTax: thẻ teal bo tròn, tờ hóa đơn nghiêng và huy hiệu "đã khớp" hổ phách.
 * Vẽ bằng Canvas theo khung 120 đơn vị nên co giãn theo [size].
 */
@Composable
fun BrandLogoTile(
    size: Dp,
    modifier: Modifier = Modifier,
    withShadow: Boolean = true
) {
    val description = stringResource(id = R.string.auth_brand_wordmark)
    val shadowColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.34f)
    val tileShape = RoundedCornerShape(size * (34f / 120f))
    Canvas(
        modifier = modifier
            .size(size)
            .then(
                if (withShadow) {
                    Modifier.shadow(18.dp, tileShape, ambientColor = shadowColor, spotColor = shadowColor)
                } else Modifier
            )
            .semantics { contentDescription = description }
    ) {
        val s = this.size.width / 120f

        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(BrandGlow, BrandPrimaryDark),
                start = Offset.Zero,
                end = Offset(this.size.width, this.size.height)
            ),
            size = Size(120f * s, 120f * s),
            cornerRadius = CornerRadius(34f * s)
        )

        // Tờ hóa đơn nghiêng -8 độ quanh tâm
        rotate(degrees = -8f, pivot = Offset(60f * s, 60f * s)) {
            val receipt = Path().apply {
                moveTo(34f * s, 22f * s)
                lineTo(86f * s, 22f * s)
                lineTo(86f * s, 84f * s)
                var x = 86f
                repeat(8) {
                    lineTo((x - 3.25f) * s, 90f * s)
                    lineTo((x - 6.5f) * s, 84f * s)
                    x -= 6.5f
                }
                close()
            }
            drawPath(receipt, AppWhite)
            drawRoundRect(BrandPrimary, Offset(44f * s, 32f * s), Size(24f * s, 7f * s), CornerRadius(3.5f * s))
            drawRoundRect(OnBrandMuted, Offset(44f * s, 47f * s), Size(32f * s, 4.5f * s), CornerRadius(2.25f * s))
            drawRoundRect(OnBrandMuted, Offset(44f * s, 55.5f * s), Size(26f * s, 4.5f * s), CornerRadius(2.25f * s))
            drawRoundRect(OnBrandMuted, Offset(44f * s, 64f * s), Size(30f * s, 4.5f * s), CornerRadius(2.25f * s))
        }

        // Huy hiệu "đã khớp"
        val badge = Offset(88f * s, 88f * s)
        drawCircle(BrandAccent, radius = 19f * s, center = badge)
        drawCircle(BrandPrimaryDark, radius = 19f * s, center = badge, style = Stroke(width = 5f * s))
        val check = Path().apply {
            moveTo(79.5f * s, 88.5f * s)
            lineTo(85.5f * s, 94.5f * s)
            lineTo(97.5f * s, 81.5f * s)
        }
        drawPath(
            check,
            BrandDeep,
            style = Stroke(width = 5.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
