package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.theme.AppWhite
import com.pos.tax.reconciliation.ui.theme.BrandDeep
import com.pos.tax.reconciliation.ui.theme.BrandGlow
import com.pos.tax.reconciliation.ui.theme.BrandPrimary
import com.pos.tax.reconciliation.ui.theme.OnBrandMuted

private val HeroShape = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)

/**
 * Đầu trang thương hiệu dùng chung cho các màn bên trong: nền teal đậm có vòng tròn mờ, bo góc dưới.
 * Nội dung tự nằm dưới thanh trạng thái, nên màn dùng nó phải đặt `drawBehindStatusBar = true` ở [AppScreenScaffold].
 * Chỉ là phần trình bày.
 */
@Composable
fun AppHero(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    LightStatusBarIcons()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(HeroShape)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(0f to BrandGlow, 0.38f to BrandPrimary, 1f to BrandDeep),
                        center = Offset(size.width, 0f),
                        radius = size.maxDimension * 1.15f
                    )
                )
                val ring = Stroke(width = 1.5.dp.toPx())
                val center = Offset(size.width - 50.dp.toPx(), 30.dp.toPx())
                drawCircle(Color.White.copy(alpha = 0.08f), radius = 110.dp.toPx(), center = center, style = ring)
                drawCircle(Color.White.copy(alpha = 0.10f), radius = 64.dp.toPx(), center = center, style = ring)
            }
            .statusBarsPadding(),
        content = content
    )
}

/**
 * Thanh tiêu đề đặt trong [AppHero]: nút quay lại bên trái, tiêu đề (và dòng phụ) căn giữa.
 * Bên phải luôn chừa một ô 48dp để tiêu đề nằm chính giữa.
 */
@Composable
fun AppHeroTopBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    bottomPadding: androidx.compose.ui.unit.Dp = 16.dp,
    /** Nút bên phải (ví dụ menu ba chấm); chiếm [trailingSlots] ô 48dp nên tiêu đề vẫn nằm giữa. */
    trailing: (@Composable () -> Unit)? = null,
    /** Số ô 48dp dành cho [trailing] (mặc định 1). Bên trái tự chừa số ô tương ứng để tiêu đề không lệch. */
    trailingSlots: Int = 1
) {
    val slots = trailingSlots.coerceAtLeast(1)
    Column(modifier = modifier.fillMaxWidth().padding(bottom = bottomPadding)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    val backLabel = stringResource(R.string.m1_back)
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(48.dp).semantics { contentDescription = backLabel }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = AppWhite)
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }
                if (slots > 1) Spacer(Modifier.width(48.dp * (slots - 1)))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = AppWhite,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (trailing != null) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.width(48.dp * slots).height(48.dp),
                    contentAlignment = Alignment.CenterEnd
                ) { trailing() }
            } else {
                Spacer(Modifier.width(48.dp * slots))
            }
        }
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = OnBrandMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
            )
        }
    }
}

/** Nhãn nhỏ nền trắng mờ đặt trong [AppHero] (vai trò người dùng...). */
@Composable
fun AppHeroChip(text: String, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .drawBehind { drawRect(Color.White.copy(alpha = 0.20f)) }
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = AppWhite
        )
    }
}
