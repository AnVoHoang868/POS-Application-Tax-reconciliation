package com.pos.tax.reconciliation.ui.feature.vouchers.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.voucher.DiscountType
import com.pos.tax.reconciliation.domain.model.voucher.Voucher
import com.pos.tax.reconciliation.domain.model.voucher.VoucherStatus
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.vouchers.compactVnd
import com.pos.tax.reconciliation.ui.feature.vouchers.labelRes

/** Nội dung hiển thị trên thẻ voucher; dùng chung cho danh sách và phần xem trước ở form. */
data class VoucherTicketData(
    /** Chữ lớn ở phần cuống vé: "10%" hoặc "50K". */
    val stubText: String,
    val code: String,
    val name: String?,
    val details: List<String>,
    val usageText: String?,
    /** 0..1; null = không giới hạn nên không vẽ thanh tiến độ. */
    val usageProgress: Float?,
    val period: String?,
    val statusLabel: String,
    val statusTone: ChipTone,
    /** Voucher tắt hoặc hết hạn: cuống vé và mã hiện mờ. */
    val dimmed: Boolean
)

private const val STUB_FRACTION = 0.28f

/** Hình vé: bo góc, có hai khuyết tròn ở mép trên và dưới tại đường xé. */
private class TicketShape(
    private val notchFraction: Float,
    private val corner: Dp,
    private val notch: Dp
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val cornerPx = with(density) { corner.toPx() }
        val radius = with(density) { notch.toPx() }
        val x = size.width * notchFraction
        val base = Path().apply {
            addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(cornerPx)))
        }
        val holes = Path().apply {
            addOval(Rect(Offset(x, 0f), radius))
            addOval(Rect(Offset(x, size.height), radius))
        }
        return Outline.Generic(Path.combine(PathOperation.Difference, base, holes))
    }
}

@Composable
fun VoucherTicket(
    data: VoucherTicketData,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val dividerColor = MaterialTheme.colorScheme.outlineVariant
    Surface(
        shape = TicketShape(STUB_FRACTION, corner = 20.dp, notch = 9.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            // Cuống vé: mức giảm.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(STUB_FRACTION)
                    .fillMaxHeight()
                    .background(
                        if (data.dimmed) {
                            Brush.verticalGradient(
                                listOf(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.surfaceContainerHigh)
                            )
                        } else {
                            Brush.verticalGradient(
                                listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = 0.8f))
                            )
                        }
                    )
                    .padding(horizontal = 6.dp, vertical = 12.dp)
            ) {
                val stubColor = if (data.dimmed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimary
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.m4_voucher_stub_off),
                        style = MaterialTheme.typography.labelSmall,
                        color = stubColor.copy(alpha = 0.85f),
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = data.stubText,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = stubColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        textAlign = TextAlign.Center
                    )
                }
            }
            // Thân vé.
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .weight(1f - STUB_FRACTION)
                    .drawBehind {
                        val inset = 14.dp.toPx()
                        drawLine(
                            color = dividerColor,
                            start = Offset(0f, inset),
                            end = Offset(0f, size.height - inset),
                            strokeWidth = 1.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 8.dp.toPx()))
                        )
                    }
                    .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)
            ) {
                Text(
                    text = data.code,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (data.dimmed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                )
                data.name?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                data.details.forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (data.usageText != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        data.usageProgress?.let { progress ->
                            LinearProgressIndicator(
                                progress = { progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                                color = if (data.dimmed) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                strokeCap = StrokeCap.Round
                            )
                        }
                        Text(
                            data.usageText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                data.period?.let {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            Icons.Default.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppStatusChip(data.statusLabel, data.statusTone)
                    trailing?.invoke()
                }
            }
        }
    }
}

/** Chuyển một voucher thành nội dung thẻ vé. */
@Composable
fun Voucher.toTicketData(): VoucherTicketData {
    val details = buildList {
        if (discountType == DiscountType.PERCENT) {
            maxDiscountAmount?.let { add(stringResource(R.string.m4_voucher_max_discount, CurrencyFormatter.formatVnd(it))) }
        }
        if (minOrderAmount > 0) add(stringResource(R.string.m4_voucher_min_order, CurrencyFormatter.formatVnd(minOrderAmount)))
        perCustomerLimit?.let { add(stringResource(R.string.m4_voucher_per_customer, it)) }
    }
    val limit = usageLimit
    return VoucherTicketData(
        stubText = if (discountType == DiscountType.PERCENT) "$discountValue%" else compactVnd(discountValue),
        code = code,
        name = name,
        details = details,
        usageText = if (limit != null) stringResource(R.string.m4_voucher_usage, usedCount, limit)
        else stringResource(R.string.m4_voucher_usage_unlimited, usedCount),
        usageProgress = limit?.let { if (it > 0) usedCount.toFloat() / it else 1f },
        period = stringResource(R.string.m4_voucher_period, IsoDate.formatDate(startDate), IsoDate.formatDate(endDate)),
        statusLabel = stringResource(status.labelRes()),
        statusTone = when (status) {
            VoucherStatus.ACTIVE -> ChipTone.Success
            VoucherStatus.INACTIVE -> ChipTone.Neutral
            VoucherStatus.EXPIRED -> ChipTone.Error
        },
        dimmed = status != VoucherStatus.ACTIVE
    )
}
