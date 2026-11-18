package com.pos.tax.reconciliation.ui.feature.tax.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppIconTile
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.SkeletonScope
import com.pos.tax.reconciliation.ui.common.shimmer
import com.pos.tax.reconciliation.ui.common.statusTone
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/*
 * Thành phần thị giác riêng của M11 (xem m11-visual-polish.md mục 3.2): thẻ số nổi, ô chỉ số, thẻ cảnh báo có tông,
 * hàng nhãn-số, thanh mốc, khung xương. Chỉ dùng token theme, không màu và cỡ chữ cứng.
 */

/** Từ phông chữ 130% trở lên, các ô cạnh nhau phải xếp dọc để không cắt số. */
@Composable
fun isLargeFont(): Boolean = LocalDensity.current.fontScale >= LARGE_FONT_SCALE

private const val LARGE_FONT_SCALE = 1.3f

/**
 * Thẻ số nổi: nhãn nhỏ, số lớn nhất của màn (autoSize), hàng chip và phần phụ. [tone] = Neutral dùng nền primaryContainer
 * (như thẻ "Tồn cuối kỳ" của M9); tông khác dùng nền [statusTone].
 */
@Composable
fun TaxHeroAmountCard(
    label: String,
    amount: String,
    modifier: Modifier = Modifier,
    tone: ChipTone = ChipTone.Neutral,
    chips: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val container = if (tone == ChipTone.Neutral) scheme.primaryContainer else statusTone(tone).container
    val onContainer = if (tone == ChipTone.Neutral) scheme.onPrimaryContainer else statusTone(tone).onContainer
    AppSurfaceCard(modifier = modifier, raised = true, tone = container) {
        Column(Modifier.padding(PosSpacing.l), verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = onContainer.copy(alpha = 0.8f))
            MoneyText(amount, MoneyTextStyles.hero(), onContainer, autoSize = true, minScale = 0.5f)
            Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), verticalAlignment = Alignment.CenterVertically) { chips() }
            content()
        }
    }
}

/** Dữ liệu một ô chỉ số của [TaxStatPair]. */
data class TaxStat(val icon: ImageVector, val label: String, val value: String, val tone: ChipTone = ChipTone.Neutral)

/** Hai ô chỉ số cạnh nhau (xếp dọc khi phông lớn). */
@Composable
fun TaxStatPair(first: TaxStat, second: TaxStat?, modifier: Modifier = Modifier) {
    if (second == null || isLargeFont()) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            TaxStatTile(first, Modifier.fillMaxWidth())
            if (second != null) TaxStatTile(second, Modifier.fillMaxWidth())
        }
    } else {
        Row(modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            TaxStatTile(first, Modifier.weight(1f).fillMaxHeight())
            TaxStatTile(second, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** Ô chỉ số: ô biểu tượng, nhãn xám và số `medium` (GTGT, TNCN, doanh thu quý). */
@Composable
fun TaxStatTile(stat: TaxStat, modifier: Modifier = Modifier) {
    val tone = statusTone(stat.tone)
    AppSurfaceCard(modifier = modifier) {
        Column(Modifier.padding(PosSpacing.m), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                AppIconTile(stat.icon, tone.container, tone.onContainer, size = PosSize.iconTileS)
                Text(stat.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            MoneyText(stat.value, MoneyTextStyles.medium(), MaterialTheme.colorScheme.onSurface, autoSize = true)
        }
    }
}

/**
 * Biểu ngữ có tông (trạng thái, cảnh báo, lỗi): nền tonal, vạch trái nhấn, biểu tượng, tiêu đề tùy chọn, nội dung và nút
 * hành động. Chữ luôn là màu [statusTone] đạt tương phản; nghĩa không dựa vào màu (có chữ và biểu tượng).
 */
@Composable
fun TaxAlertCard(
    tone: ChipTone,
    icon: ImageVector,
    message: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null
) {
    val colors = statusTone(tone)
    Surface(shape = RoundedCornerShape(PosRadius.field), color = colors.container, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(PosSize.accentBar).fillMaxHeight().background(colors.accent))
            Row(
                Modifier.padding(PosSpacing.m).weight(1f),
                horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)
            ) {
                androidx.compose.material3.Icon(icon, contentDescription = null, tint = colors.onContainer)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
                    if (title != null) Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.onContainer)
                    Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    extra?.invoke(this)
                    action?.invoke()
                }
            }
        }
    }
}

/** Mức nhấn của [TaxKeyValueRow]. */
enum class RowEmphasis { Normal, Strong, Total }

/**
 * Hàng nhãn-số cho bảng chỉ tiêu: nhãn trái xuống dòng được, số căn phải thẳng cột (autoSize), mã `[09]` là chip nhỏ,
 * vạch mảnh phía dưới. [RowEmphasis.Total] có nền tonal Info (ví dụ chỉ tiêu [17]).
 */
@Composable
fun TaxKeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    code: String? = null,
    emphasis: RowEmphasis = RowEmphasis.Normal,
    note: String? = null,
    divider: Boolean = true
) {
    val total = emphasis == RowEmphasis.Total
    val totalTone = statusTone(ChipTone.Info)
    val shape = RoundedCornerShape(PosRadius.tile)
    Column(
        modifier.fillMaxWidth().then(if (total) Modifier.clip(shape).background(totalTone.container) else Modifier)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
            modifier = Modifier.fillMaxWidth().padding(vertical = PosSpacing.s, horizontal = if (total) PosSpacing.m else 0.dp)
        ) {
            if (code != null) {
                Surface(shape = RoundedCornerShape(PosRadius.tile / 2), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(
                        code,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(min = PosSize.touch - PosSpacing.m).padding(horizontal = PosSpacing.s, vertical = PosSpacing.xs)
                    )
                }
            }
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (emphasis == RowEmphasis.Normal) FontWeight.Normal else FontWeight.Bold,
                color = if (total) totalTone.onContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1.1f)
            )
            MoneyText(
                value,
                if (total) MoneyTextStyles.medium() else MoneyTextStyles.row(),
                if (total) totalTone.onContainer else MaterialTheme.colorScheme.onSurface,
                autoSize = true,
                textAlign = TextAlign.End,
                fillWidth = true,
                modifier = Modifier.weight(1f)
            )
        }
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = PosSpacing.s, start = if (total) PosSpacing.m else 0.dp)
            )
        }
        if (divider && !total) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/**
 * Thanh mốc: [fraction] là tỉ lệ thô của máy chủ (có thể vượt 1). Có vạch mốc 100%; phần vượt mốc tô tông [overTone] và
 * hiện chip "Vượt mốc". Chữ (tên mốc, phần trăm, số tiền mốc) luôn đi kèm nên không dựa vào màu.
 */
@Composable
fun TaxThresholdBar(
    fraction: Float,
    tone: ChipTone,
    overTone: ChipTone,
    label: String,
    percentText: String,
    supporting: String,
    modifier: Modifier = Modifier
) {
    val base = statusTone(tone).accent
    val over = statusTone(overTone).accent
    val track = MaterialTheme.colorScheme.surfaceVariant
    val marker = MaterialTheme.colorScheme.onSurface
    val total = maxOf(fraction, 1f)
    val filledBase = minOf(fraction, 1f) / total
    val filledOver = if (fraction > 1f) (fraction - 1f) / total else 0f
    val markerAt = 1f / total
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (fraction > 1f) AppStatusChip(stringResource(R.string.m11_ov_exceeded), overTone, accessible = true)
            Text(percentText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(PosSize.progress)) {
            val barWidth = maxWidth
            Row(Modifier.fillMaxWidth().height(PosSize.progress).clip(RoundedCornerShape(PosSize.progress / 2)).background(track)) {
                if (filledBase > 0f) Box(Modifier.weight(filledBase).fillMaxHeight().background(base))
                if (filledOver > 0f) Box(Modifier.weight(filledOver).fillMaxHeight().background(over))
                val rest = 1f - filledBase - filledOver
                if (rest > 0.0001f) Box(Modifier.weight(rest).fillMaxHeight())
            }
            // Vạch mốc 100%: đứng ở cuối thanh khi chưa vượt, ở giữa thanh khi đã vượt.
            Box(Modifier.offset(x = (barWidth * markerAt) - 1.dp).width(2.dp).fillMaxHeight().background(marker.copy(alpha = 0.6f)))
        }
        Text(supporting, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Hộp khung xương một khối, bo theo [PosRadius.tile], quét sáng chung với [SkeletonScope]. */
@Composable
fun TaxSkeletonBlock(height: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, radius: androidx.compose.ui.unit.Dp = PosRadius.tile) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(radius)).shimmer())
}

/** Khung xương của S1: thẻ số lớn, hai ô chỉ số, bảng bốn quý. */
@Composable
fun TaxOverviewSkeleton(modifier: Modifier = Modifier) {
    val loading = stringResource(R.string.m11_loading)
    SkeletonScope {
        Column(
            modifier.padding(PosSpacing.l).semantics { contentDescription = loading },
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m)
        ) {
            TaxSkeletonBlock(SKELETON_HERO, radius = PosRadius.card)
            Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                TaxSkeletonBlock(SKELETON_TILE, Modifier.weight(1f), PosRadius.card)
                TaxSkeletonBlock(SKELETON_TILE, Modifier.weight(1f), PosRadius.card)
            }
            repeat(SKELETON_QUARTERS) { TaxSkeletonBlock(SKELETON_ROW) }
        }
    }
}

private val SKELETON_HERO = 168.dp
private val SKELETON_TILE = 96.dp
private val SKELETON_ROW = 32.dp
private const val SKELETON_QUARTERS = 4


/** Khung xương của S2: thẻ trạng thái, ba thẻ có khối ô nhập. */
@Composable
fun TaxProfileSkeleton(modifier: Modifier = Modifier) {
    val loading = stringResource(R.string.m11_loading)
    SkeletonScope {
        Column(
            modifier.padding(PosSpacing.l).semantics { contentDescription = loading },
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m)
        ) {
            TaxSkeletonBlock(SKELETON_STATUS, radius = PosRadius.card)
            repeat(SKELETON_PROFILE_CARDS) { TaxSkeletonBlock(SKELETON_CARD, radius = PosRadius.card) }
        }
    }
}

/** Khung xương của S4: dải chip, thẻ số lớn, hai ô chỉ số, ba khối chỉ tiêu. */
@Composable
fun TaxDetailSkeleton(modifier: Modifier = Modifier) {
    val loading = stringResource(R.string.m11_loading)
    SkeletonScope {
        Column(
            modifier.padding(PosSpacing.l).semantics { contentDescription = loading },
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m)
        ) {
            TaxSkeletonBlock(SKELETON_CHIP, Modifier.width(SKELETON_CHIP_WIDTH), PosRadius.card)
            TaxSkeletonBlock(SKELETON_DETAIL_HERO, radius = PosRadius.card)
            repeat(SKELETON_DETAIL_BLOCKS) { TaxSkeletonBlock(SKELETON_DETAIL_BLOCK, radius = PosRadius.card) }
        }
    }
}

private val SKELETON_STATUS = 80.dp
private val SKELETON_CARD = 140.dp
private const val SKELETON_PROFILE_CARDS = 3
private val SKELETON_CHIP = 28.dp
private val SKELETON_CHIP_WIDTH = 120.dp
private val SKELETON_DETAIL_HERO = 180.dp
private val SKELETON_DETAIL_BLOCK = 120.dp
private const val SKELETON_DETAIL_BLOCKS = 3
