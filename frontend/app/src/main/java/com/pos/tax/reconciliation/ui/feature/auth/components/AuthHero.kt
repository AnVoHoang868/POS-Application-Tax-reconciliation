package com.pos.tax.reconciliation.ui.feature.auth.components

import android.app.Activity
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.LightStatusBarIcons
import com.pos.tax.reconciliation.ui.theme.AppOutline
import com.pos.tax.reconciliation.ui.theme.AppOutlineVariant
import com.pos.tax.reconciliation.ui.theme.AppTextPrimary
import com.pos.tax.reconciliation.ui.theme.AppWhite
import com.pos.tax.reconciliation.ui.theme.BrandAccent
import com.pos.tax.reconciliation.ui.theme.BrandDeep
import com.pos.tax.reconciliation.ui.theme.BrandGlow
import com.pos.tax.reconciliation.ui.theme.BrandPrimary
import com.pos.tax.reconciliation.ui.theme.OnBrandMuted
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import com.pos.tax.reconciliation.ui.theme.SuccessDark

/*
 * Thành phần giao diện dùng chung cho nhóm màn xác thực (đăng nhập, đăng ký, quên mật khẩu):
 * đầu trang thương hiệu teal đậm + tấm form bo góc đè lên đầu trang.
 * Chỉ là phần trình bày, không chứa logic nghiệp vụ.
 */

private const val HERO_LARGE_RATIO = 390f / 290f
// Thu nhỏ hình minh họa (neo ở góc trên phải) để đầu trang đăng nhập chiếm ít chỗ hơn.
private const val ART_SHRINK = 0.78f
private const val HERO_COMPACT_RATIO = 390f / 236f
// Khi bàn phím mở: thu đầu trang lại để vùng nhập liệu còn đủ chỗ.
private const val HERO_LARGE_RATIO_IME = 390f / 150f
private const val HERO_COMPACT_RATIO_IME = 390f / 180f
private const val ART_BASE_WIDTH = 390f

/** Cặp (x, độ rộng) của các vạch mã vạch trang trí ở nền đầu trang. */
private val TextureBars = listOf(
    0f to 6f, 12f to 3f, 21f to 9f, 36f to 3f, 45f to 5f, 58f to 12f, 76f to 3f, 86f to 6f,
    99f to 3f, 109f to 9f, 126f to 4f, 138f to 6f, 152f to 12f, 172f to 3f, 183f to 7f, 198f to 4f,
    210f to 10f, 228f to 3f, 238f to 6f, 252f to 12f, 272f to 4f, 284f to 7f, 299f to 3f, 310f to 9f,
    327f to 5f, 340f to 12f, 360f to 3f, 371f to 8f
)

/** Các vạch mã vạch trên tờ hóa đơn minh họa (x, độ rộng). */
private val ReceiptBars = listOf(
    16f to 2f, 21f to 4f, 28f to 1.5f, 33f to 3f, 39f to 1.5f, 44f to 5f, 52f to 2f, 57f to 3f,
    63f to 1.5f, 68f to 4f, 75f to 2f, 80f to 1.5f, 85f to 5f, 93f to 2f, 98f to 3f, 104f to 1.5f,
    109f to 4f, 116f to 2f, 121f to 3f, 127f to 1.5f, 132f to 4f
)

private val SheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
private val SheetOverlap = 24.dp

/**
 * Khung đầu trang CỐ ĐỊNH (không cuộn): nền teal, vạch mã vạch mờ, vòng tròn đồng tâm. Nội dung được đặt dưới
 * thanh trạng thái. Khi bàn phím mở, đầu trang thu gọn ([collapsed] = true) để tấm form còn chỗ.
 * Biểu tượng thanh trạng thái chuyển sang màu sáng trong lúc màn này hiển thị.
 */
@Composable
fun AuthHero(
    large: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(collapsed: Boolean) -> Unit
) {
    LightStatusBarIcons()
    val density = LocalDensity.current
    val collapsed = WindowInsets.ime.getBottom(density) > 0
    val ratio = when {
        large && collapsed -> HERO_LARGE_RATIO_IME
        large -> HERO_LARGE_RATIO
        collapsed -> HERO_COMPACT_RATIO_IME
        else -> HERO_COMPACT_RATIO
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .drawBehind { drawHeroBackground(large) }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .aspectRatio(ratio)
        ) {
            content(collapsed)
        }
    }
}

/** Đầu trang lớn của màn đăng nhập: logo, tờ hóa đơn đang được quét, tiêu đề. */
@Composable
fun AuthHeroLarge(
    title: String,
    modifier: Modifier = Modifier
) {
    AuthHero(large = true, modifier = modifier) { collapsed ->
        if (!collapsed) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val widthScale = maxWidth.value / ART_BASE_WIDTH
                Canvas(modifier = Modifier.fillMaxSize()) {
                    withTransform({ scale(ART_SHRINK, ART_SHRINK, pivot = Offset(size.width, 0f)) }) {
                        drawReceiptArt(size.width / ART_BASE_WIDTH)
                    }
                }
                MatchedChip(
                    modifier = Modifier.offset(x = 24.dp * widthScale, y = 150.dp * widthScale)
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 24.dp, top = 24.dp, end = 24.dp)
        ) {
            AuthLogoMark(size = 44.dp)
            Text(
                text = stringResource(id = R.string.auth_brand_wordmark),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = AppWhite
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
            color = AppWhite,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 24.dp, end = 24.dp, bottom = if (collapsed) 20.dp else 32.dp)
        )
    }
}

/**
 * Đầu trang gọn (đăng ký, quên mật khẩu): nút quay lại, logo, tiêu đề và vùng nội dung phụ bên dưới tiêu đề
 * (ví dụ thanh bước). [showKey] vẽ thêm hình chìa khóa cho màn quên mật khẩu.
 */
@Composable
fun AuthHeroCompact(
    title: String,
    onBack: () -> Unit,
    backDescription: String,
    modifier: Modifier = Modifier,
    showKey: Boolean = false,
    bottomContent: @Composable ColumnScope.() -> Unit = {}
) {
    AuthHero(large = false, modifier = modifier) { collapsed ->
        if (showKey && !collapsed) {
            Canvas(modifier = Modifier.fillMaxSize()) { drawKeyArt(size.width / ART_BASE_WIDTH) }
        }
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 8.dp, top = 8.dp)
                .size(48.dp)
                .background(AppWhite.copy(alpha = 0.16f), CircleShape)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = backDescription,
                tint = AppWhite
            )
        }
        AuthLogoMark(
            size = 40.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 24.dp)
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 24.dp, end = 24.dp, bottom = if (collapsed) 16.dp else 40.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = AppWhite
            )
            bottomContent()
        }
    }
}

/**
 * Tấm form bo góc trên, đè lên đầu trang [SheetOverlap]. Đây là vùng DUY NHẤT cuộn được của màn xác thực:
 * đầu trang đứng yên. Phải đặt với `Modifier.weight(1f)` trong Column của màn để có chiều cao xác định.
 */
@Composable
fun AuthSheet(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val overlapPx = with(LocalDensity.current) { SheetOverlap.roundToPx() }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                // Kéo dài thêm phần đè lên đầu trang rồi dịch lên, để đáy tấm form vẫn chạm đáy vùng được cấp.
                val extra = if (constraints.hasBoundedHeight) overlapPx else 0
                val fixed = if (constraints.hasBoundedHeight) {
                    constraints.copy(
                        minHeight = constraints.maxHeight + extra,
                        maxHeight = constraints.maxHeight + extra
                    )
                } else constraints
                val placeable = measurable.measure(fixed)
                layout(placeable.width, placeable.height - extra) { placeable.place(0, -extra) }
            }
            .clip(SheetShape)
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp),
        content = content
    )
}

/** Logo PosTax: tờ hóa đơn teal trên nền trắng. */
@Composable
fun AuthLogoMark(
    size: Dp,
    modifier: Modifier = Modifier
) {
    val description = stringResource(id = R.string.auth_brand_wordmark)
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = description }
    ) {
        val s = this.size.width / 44f
        drawRoundRect(AppWhite, size = Size(44f * s, 44f * s), cornerRadius = CornerRadius(13f * s))
        val receipt = Path().apply {
            moveTo(14f * s, 11f * s)
            lineTo(30f * s, 11f * s)
            lineTo(30f * s, 33f * s)
            lineTo(27.3f * s, 31f * s)
            lineTo(24.65f * s, 33f * s)
            lineTo(22f * s, 31f * s)
            lineTo(19.35f * s, 33f * s)
            lineTo(16.7f * s, 31f * s)
            lineTo(14f * s, 33f * s)
            close()
        }
        drawPath(receipt, BrandPrimary)
        val line = Stroke(width = 2f * s, cap = StrokeCap.Round)
        drawLine(AppWhite, Offset(18f * s, 17f * s), Offset(26f * s, 17f * s), strokeWidth = line.width, cap = StrokeCap.Round)
        drawLine(AppWhite, Offset(18f * s, 21f * s), Offset(26f * s, 21f * s), strokeWidth = line.width, cap = StrokeCap.Round)
        drawLine(BrandAccent, Offset(18f * s, 25.5f * s), Offset(22f * s, 25.5f * s), strokeWidth = line.width, cap = StrokeCap.Round)
    }
}

/** Nhãn nổi "Đã khớp VietQR" trên minh họa đầu trang. */
@Composable
private fun MatchedChip(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(17.dp),
        color = AppWhite,
        shadowElevation = 8.dp,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 8.dp, end = 14.dp, top = 7.dp, bottom = 7.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(20.dp)
                    .background(SemanticSuccess, CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = AppWhite,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = stringResource(id = R.string.auth_chip_matched),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = SuccessDark
            )
        }
    }
}

/* ------------------------------- Vẽ ------------------------------- */

private fun DrawScope.drawHeroBackground(large: Boolean) {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.radialGradient(
            0f to BrandGlow,
            0.40f to BrandPrimary,
            0.90f to BrandDeep,
            center = Offset(w * 0.85f, if (large) h * 0.05f else 0f),
            radius = w * 1.1f
        )
    )
    val s = w / ART_BASE_WIDTH
    val top = h * if (large) 0.63f else 0.50f
    TextureBars.forEach { (x, bw) ->
        if (large || x >= 190f) {
            drawRect(
                color = AppWhite.copy(alpha = 0.07f),
                topLeft = Offset(x * s, top),
                size = Size(bw * s, h - top)
            )
        }
    }
    val ringCenter = if (large) Offset(w * 0.77f, h * 0.36f) else Offset(w * 0.85f, h * 0.17f)
    val ringBase = if (large) 118f else 96f
    drawCircle(AppWhite.copy(alpha = 0.10f), radius = ringBase * s, center = ringCenter, style = Stroke(1.5f * s))
    drawCircle(AppWhite.copy(alpha = 0.12f), radius = ringBase * 0.64f * s, center = ringCenter, style = Stroke(1.5f * s))
}

private fun DrawScope.roundRect(s: Float, x: Float, y: Float, w: Float, h: Float, r: Float, color: Color) {
    drawRoundRect(color, Offset(x * s, y * s), Size(w * s, h * s), CornerRadius(r * s))
}

/** Thẻ QR và tờ hóa đơn đang được khung quét + vạch quét hổ phách. Tọa độ gốc theo khung 390 rộng. */
private fun DrawScope.drawReceiptArt(s: Float) {
    // Thẻ QR
    withTransform({
        translate(44f * s, 112f * s)
        rotate(-8f, Offset.Zero)
    }) {
        roundRect(s, 0f, 0f, 84f, 84f, 16f, AppWhite)
        listOf(12f to 12f, 50f to 12f, 12f to 50f).forEach { (x, y) ->
            roundRect(s, x, y, 22f, 22f, 4f, BrandDeep)
            roundRect(s, x + 5f, y + 5f, 12f, 12f, 2f, AppWhite)
            roundRect(s, x + 9f, y + 9f, 4f, 4f, 1f, BrandPrimary)
        }
        listOf(40f to 40f, 54f to 40f, 64f to 52f, 40f to 56f, 52f to 64f).forEach { (x, y) ->
            roundRect(s, x, y, 8f, 8f, 2f, BrandDeep)
        }
    }
    // Tờ hóa đơn
    withTransform({
        translate(212f * s, 36f * s)
        rotate(6f, Offset.Zero)
    }) {
        val receipt = Path().apply {
            moveTo(0f, 0f)
            lineTo(150f * s, 0f)
            lineTo(150f * s, 196f * s)
            var x = 150f
            repeat(15) {
                lineTo((x - 5f) * s, 204f * s)
                lineTo((x - 10f) * s, 196f * s)
                x -= 10f
            }
            close()
        }
        drawPath(receipt, AppWhite)
        roundRect(s, 16f, 18f, 44f, 9f, 4.5f, BrandPrimary)
        roundRect(s, 16f, 38f, 96f, 6f, 3f, AppOutlineVariant)
        roundRect(s, 16f, 52f, 76f, 6f, 3f, AppOutlineVariant)
        roundRect(s, 16f, 66f, 86f, 6f, 3f, AppOutlineVariant)
        drawLine(
            color = AppOutline,
            start = Offset(16f * s, 86f * s),
            end = Offset(136f * s, 86f * s),
            strokeWidth = 1.5f * s,
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4f * s, 4f * s))
        )
        roundRect(s, 16f, 98f, 38f, 8f, 4f, AppOutline)
        roundRect(s, 84f, 96f, 52f, 12f, 6f, BrandPrimary)
        ReceiptBars.forEach { (x, bw) ->
            drawRect(AppTextPrimary, Offset(x * s, 124f * s), Size(bw * s, 44f * s))
        }
        // Khung quét
        val bracket = Stroke(width = 3.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun corner(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            val path = Path().apply {
                moveTo(x1 * s, y1 * s)
                lineTo(x2 * s, y2 * s)
                lineTo(x3 * s, y3 * s)
            }
            drawPath(path, BrandAccent, style = bracket)
        }
        corner(6f, 134f, 6f, 116f, 24f, 116f)
        corner(128f, 116f, 146f, 116f, 146f, 134f)
        corner(6f, 160f, 6f, 178f, 24f, 178f)
        corner(128f, 178f, 146f, 178f, 146f, 160f)
        // Vạch quét
        drawRect(BrandAccent.copy(alpha = 0.16f), Offset(-18f * s, 138f * s), Size(188f * s, 18f * s))
        roundRect(s, -18f, 145f, 188f, 3.5f, 1.75f, BrandAccent)
    }
}

/** Chìa khóa vàng cho đầu trang màn quên mật khẩu. */
private fun DrawScope.drawKeyArt(s: Float) {
    withTransform({
        translate(262f * s, 92f * s)
        rotate(-18f, Offset.Zero)
    }) {
        drawCircle(BrandAccent, radius = 16f * s, center = Offset(22f * s, 22f * s))
        drawCircle(BrandPrimary, radius = 5f * s, center = Offset(22f * s, 22f * s))
        val stroke = 5f * s
        drawLine(AppWhite, Offset(36f * s, 34f * s), Offset(84f * s, 82f * s), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(AppWhite, Offset(66f * s, 64f * s), Offset(78f * s, 52f * s), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(AppWhite, Offset(78f * s, 76f * s), Offset(88f * s, 66f * s), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}
