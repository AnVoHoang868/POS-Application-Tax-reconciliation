package com.pos.tax.reconciliation.ui.feature.reconciliation.common

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ResultCounts
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookSheet
import com.pos.tax.reconciliation.ui.feature.cashbook.components.RetryButton
import com.pos.tax.reconciliation.ui.feature.cashbook.components.VnDateField
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import java.util.concurrent.atomic.AtomicInteger

private val secureWindowUsers = AtomicInteger(0)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Bật FLAG_SECURE cho cửa sổ trong lúc màn này hiển thị: chặn chụp màn hình và ẩn nội dung ở màn hình đa nhiệm (đã chốt
 * cho màn xem trước sao kê và màn chi tiết giao dịch; có tên đối tác và nội dung chuyển khoản). Có đếm số màn đang dùng để
 * hai màn chồng nhau trong lúc chuyển cảnh không tắt cờ của nhau.
 */
@Composable
fun SecureWindowEffect() {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        val window = activity?.window
        if (window != null) {
            secureWindowUsers.incrementAndGet()
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (window != null && secureWindowUsers.decrementAndGet() <= 0) {
                secureWindowUsers.set(0)
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}

/**
 * Nhãn kết quả đối soát. CHƯA KHỚP là trung tính đậm kèm nhãn chữ (không đỏ: đây là việc cần xử lý, không phải lỗi hệ
 * thống, đã chốt); đã khớp xanh lá; thiếu và thừa vàng. Luôn có chữ, màu chỉ nhấn mạnh.
 */
@Composable
fun ReconResultChip(result: ReconResult, modifier: Modifier = Modifier) {
    val text = stringResource(ReconLabels.resultRes(result))
    when (ReconLabels.resultStyle(result)) {
        ResultStyle.SUCCESS -> AppStatusChip(text, ChipTone.Success, modifier, Icons.Default.CheckCircle)
        ResultStyle.WARNING -> AppStatusChip(text, ChipTone.Warning, modifier, Icons.Default.Warning)
        ResultStyle.NEUTRAL -> AppStatusChip(text, ChipTone.Neutral, modifier)
        ResultStyle.STRONG_NEUTRAL -> Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = modifier
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

/**
 * Năm hàng "nhãn kết quả + số" của kết quả khớp dự kiến (xem trước) hoặc kết quả thật (sau khi ghi): ĐÃ KHỚP, ĐÃ ĐỐI
 * CHIẾU THỦ CÔNG, THIẾU TIỀN, THỪA TIỀN, CHƯA KHỚP.
 */
@Composable
fun ResultCountsCard(
    title: String,
    counts: ResultCounts,
    modifier: Modifier = Modifier,
    note: String? = null,
    footer: String? = null
) {
    AppSurfaceCard(modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            ResultCountRow(ReconResult.MATCHED, counts.matched)
            ResultCountRow(ReconResult.MANUAL_CONFIRMED, counts.manualConfirmed)
            ResultCountRow(ReconResult.UNDERPAID, counts.underpaid)
            ResultCountRow(ReconResult.OVERPAID, counts.overpaid)
            ResultCountRow(ReconResult.UNMATCHED, counts.unmatched)
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (footer != null) {
                Text(footer, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun ResultCountRow(result: ReconResult, count: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp)
    ) {
        ReconResultChip(result)
        Text(
            text = com.pos.tax.reconciliation.ui.feature.reconciliation.statement.ImportLabels.formatCount(count),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

/** Khối thông tin trung tính (biểu tượng + chữ), dùng cho chú thích không phải lỗi. */
@Composable
fun ReconInfoNote(text: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            Icon(
                Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Nút phụ cao >= 48dp dạng viền. */
@Composable
fun ReconRetryButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    RetryButton(text = stringResource(R.string.recon_common_retry), onClick = onClick, modifier = modifier, enabled = enabled)
}

/** Nút chính cỡ vừa (48dp) cho hộp lỗi và trạng thái rỗng. */
@Composable
fun ReconPrimaryAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.heightIn(min = 48.dp)
    ) { Text(text) }
}

/** Hàng chip chọn kỳ: Tất cả, Tháng này, 30 ngày qua, Chọn khoảng ngày. Cuộn ngang, mỗi chip >= 48dp. */
@Composable
fun PeriodChipsRow(
    filter: PeriodFilter,
    onSelect: (ReconPeriod) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)
    ) {
        PeriodChip(R.string.recon_common_period_all, ReconPeriod.ALL, filter, onSelect, enabled)
        PeriodChip(R.string.recon_common_period_month, ReconPeriod.THIS_MONTH, filter, onSelect, enabled)
        PeriodChip(R.string.recon_common_period_30d, ReconPeriod.LAST_30_DAYS, filter, onSelect, enabled)
        PeriodChip(R.string.recon_common_period_custom, ReconPeriod.CUSTOM, filter, onSelect, enabled)
    }
}

@Composable
private fun PeriodChip(label: Int, period: ReconPeriod, filter: PeriodFilter, onSelect: (ReconPeriod) -> Unit, enabled: Boolean) {
    val text = if (period == ReconPeriod.CUSTOM && filter.period == ReconPeriod.CUSTOM && filter.customFrom != null && filter.customTo != null) {
        "${filter.customFrom.toDisplay()} - ${filter.customTo.toDisplay()}"
    } else stringResource(label)
    PillChip(
        label = text,
        selected = filter.period == period,
        onClick = { if (enabled) onSelect(period) },
        height = 40.dp
    )
}

/**
 * Bảng đáy "Chọn khoảng ngày": hai ô ngày chọn bằng Date Picker (không gõ tay), "Đến" không trước "Từ", không ngày tương lai.
 * "Áp dụng" mờ khi chưa đủ hoặc sai thứ tự.
 */
@Composable
fun PeriodRangeSheet(
    draft: PeriodDraft,
    today: VnDate,
    onFromPicked: (VnDate) -> Unit,
    onToPicked: (VnDate) -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    CashbookSheet(title = stringResource(R.string.recon_common_period_custom), onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            VnDateField(
                label = stringResource(R.string.recon_common_period_from),
                value = draft.from,
                minDate = null,
                maxDate = today,
                onPicked = onFromPicked
            )
            VnDateField(
                label = stringResource(R.string.recon_common_period_to),
                value = draft.to,
                minDate = draft.from,
                maxDate = today,
                onPicked = onToPicked,
                error = if (draft.orderError) stringResource(R.string.recon_common_period_err_order) else null
            )
            ReconPrimaryAction(
                text = stringResource(R.string.recon_common_period_apply),
                onClick = onApply,
                enabled = draft.canApply,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
