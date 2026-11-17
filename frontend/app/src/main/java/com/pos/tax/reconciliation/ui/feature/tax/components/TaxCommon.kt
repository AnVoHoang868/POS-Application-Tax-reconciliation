package com.pos.tax.reconciliation.ui.feature.tax.components

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.formatBalance
import com.pos.tax.reconciliation.domain.model.tax.DeclarationItem
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceStatus
import com.pos.tax.reconciliation.domain.model.tax.RevenueGroup
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.TaxWarning
import com.pos.tax.reconciliation.domain.model.tax.WarningSeverity
import com.pos.tax.reconciliation.domain.model.tax.sortedForDisplay
import com.pos.tax.reconciliation.ui.common.AppStatusBanners
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.ArtErrorState
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.ErrorKind
import com.pos.tax.reconciliation.ui.common.PillChip
import com.pos.tax.reconciliation.ui.common.accentColor
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.messageRes
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Hai biểu ngữ cố định dưới hero: hết hạn (trên) rồi mất mạng (dưới). Không đóng được, không phải phần tử chạm. */
@Composable
fun TaxBanners(isReadOnly: Boolean, isOnline: Boolean, modifier: Modifier = Modifier) {
    AppStatusBanners(
        isReadOnly = isReadOnly,
        isOnline = isOnline,
        readOnlyText = stringResource(R.string.m11_banner_read_only),
        offlineText = stringResource(R.string.m11_banner_offline),
        modifier = modifier
    )
}

/** Hàng chip chọn năm, cuộn ngang; mỗi chip có vùng chạm 48dp. */
@Composable
fun TaxYearChips(
    years: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = PosSpacing.l
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = horizontalPadding)
    ) {
        years.forEach { year ->
            val desc = stringResource(R.string.m11_year_chip_desc, year)
            PillChip(
                label = stringResource(R.string.m11_year_chip, year),
                selected = year == selected,
                onClick = { onSelect(year) },
                height = 40.dp,
                modifier = Modifier.semantics { contentDescription = desc }
            )
        }
    }
}

/** Tiền có thể âm (VAT hoặc TNCN quý âm) dạng "−1.500 đ"; `null` hiện [whenNull] (không hiện 0). */
fun formatTaxMoney(value: Long?, whenNull: String): String = value?.let { formatBalance(it) } ?: whenNull

// ---- Nhãn trạng thái ----

/** Chuỗi nhãn của trạng thái tờ khai (null = xem thử, chưa lưu). */
@StringRes
fun taxStatusTextRes(status: DeclarationStatus?): Int = when (status) {
    null -> R.string.m11_status_preview
    DeclarationStatus.DRAFT -> R.string.m11_status_draft
    DeclarationStatus.FINALIZED -> R.string.m11_status_finalized
    DeclarationStatus.SUBMITTED -> R.string.m11_status_submitted
}

@Composable
fun TaxStatusChip(status: DeclarationStatus?, modifier: Modifier = Modifier) {
    val (tone, icon) = when (status) {
        null -> ChipTone.Neutral to Icons.Default.Visibility
        DeclarationStatus.DRAFT -> ChipTone.Warning to Icons.Default.Edit
        DeclarationStatus.FINALIZED -> ChipTone.Info to Icons.Default.Lock
        DeclarationStatus.SUBMITTED -> ChipTone.Success to Icons.Default.CheckCircle
    }
    AppStatusChip(text = stringResource(taxStatusTextRes(status)), tone = tone, icon = icon, modifier = modifier)
}

@Composable
fun TaxOverdueChip(modifier: Modifier = Modifier) {
    AppStatusChip(stringResource(R.string.m11_status_overdue), ChipTone.Error, modifier, Icons.Default.ErrorOutline)
}

@Composable
fun TaxSupersededChip(modifier: Modifier = Modifier) {
    AppStatusChip(stringResource(R.string.m11_status_superseded), ChipTone.Neutral, modifier, Icons.Default.History)
}

/** Nhóm doanh thu; giá trị lạ hiện "—" thay vì đoán. */
@Composable
fun TaxGroupChip(group: RevenueGroup, modifier: Modifier = Modifier) {
    val (text, tone) = when (group) {
        RevenueGroup.UP_TO_EXEMPT -> stringResource(R.string.m11_group_up_to_exempt) to ChipTone.Success
        RevenueGroup.ABOVE_EXEMPT -> stringResource(R.string.m11_group_above_exempt) to ChipTone.Info
        RevenueGroup.OVER_PCT_MAX -> stringResource(R.string.m11_group_over_max) to ChipTone.Error
        RevenueGroup.UNKNOWN -> stringResource(R.string.m11_placeholder_none) to ChipTone.Neutral
    }
    AppStatusChip(text, tone, modifier)
}

/** Trạng thái hóa đơn điện tử; giá trị lạ hiện "—". */
@Composable
fun TaxEinvoiceChip(status: EinvoiceStatus, modifier: Modifier = Modifier) {
    val (text, tone) = when (status) {
        EinvoiceStatus.NOT_REQUIRED -> stringResource(R.string.m11_einvoice_not_required) to ChipTone.Neutral
        EinvoiceStatus.OPTIONAL_REGISTERED -> stringResource(R.string.m11_einvoice_optional_registered) to ChipTone.Success
        EinvoiceStatus.REQUIRED_PENDING_REGISTRATION -> stringResource(R.string.m11_einvoice_required_pending) to ChipTone.Warning
        EinvoiceStatus.REGISTERED -> stringResource(R.string.m11_einvoice_registered) to ChipTone.Success
        EinvoiceStatus.UNKNOWN -> stringResource(R.string.m11_placeholder_none) to ChipTone.Neutral
    }
    AppStatusChip(text, tone, modifier)
}

@Composable
fun taxPeriodTitle(item: DeclarationItem): String = taxPeriodTitle(item.periodType, item.taxYear, item.periodNo)

@Composable
fun taxPeriodTitle(type: TaxPeriodType, year: Int, periodNo: Int): String = when (type) {
    TaxPeriodType.QUARTER -> stringResource(R.string.m11_period_quarter, periodNo, year)
    TaxPeriodType.ANNUAL_NOTICE -> stringResource(R.string.m11_period_notice, year)
    TaxPeriodType.ANNUAL_SETTLEMENT -> stringResource(R.string.m11_period_settlement, year)
}

// ---- Cảnh báo ----

@Composable
private fun WarningSeverity.chip(): Triple<String, ChipTone, ImageVector> = when (this) {
    WarningSeverity.INFO -> Triple(stringResource(R.string.m11_sev_info), ChipTone.Info, Icons.Default.Info)
    WarningSeverity.WARNING -> Triple(stringResource(R.string.m11_sev_warning), ChipTone.Warning, Icons.Default.WarningAmber)
    WarningSeverity.CRITICAL -> Triple(stringResource(R.string.m11_sev_critical), ChipTone.Error, Icons.Default.ErrorOutline)
    WarningSeverity.BLOCKING -> Triple(stringResource(R.string.m11_sev_blocking), ChipTone.Error, Icons.Default.Block)
}

/** Nhãn tiếng Việt của một cảnh báo theo mã (bảng tra [TAX_WARNING_LABELS]); mã chưa biết hiện kèm mã, không bỏ qua. */
@Composable
fun taxWarningText(w: TaxWarning): String {
    val res = taxWarningLabelRes(w.code) ?: return stringResource(R.string.m11_warn_unknown, w.code)
    val args = taxWarningArgs(w).toTypedArray()
    var text = stringResource(res, *args)
    if (taxWarningHasForcedNextYear(w)) text += "\n" + stringResource(R.string.m11_warn_over_pct_max_forced)
    val quarter = w.quarter
    return if (quarter != null && taxWarningNeedsQuarterPrefix(w)) stringResource(R.string.m11_warn_quarter_prefix, quarter) + text else text
}

/** Danh sách cảnh báo, nặng trước; BLOCKING có nền errorContainer. Có thể bỏ qua một mã ([hideCode]). */
@Composable
fun TaxWarningList(warnings: List<TaxWarning>, modifier: Modifier = Modifier, hideCode: String? = null) {
    val shown = warnings.filter { it.code != hideCode }
    if (shown.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
        shown.sortedForDisplay().forEach { TaxWarningRow(it) }
    }
}

@Composable
fun TaxWarningRow(warning: TaxWarning, modifier: Modifier = Modifier) {
    val (label, tone, icon) = warning.severity.chip()
    val text = taxWarningText(warning)
    val blocking = warning.severity == WarningSeverity.BLOCKING
    Surface(
        shape = RoundedCornerShape(PosRadius.field),
        color = if (blocking) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (blocking) tone.accentColor() else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(PosSpacing.m).semantics(mergeDescendants = true) { contentDescription = "$label. $text" }
        ) {
            AppStatusChip(label, tone, icon = icon)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

// ---- Thanh tiến độ ----

/** Một thanh tiến độ 0..1; màu chỉ bổ trợ, nghĩa nằm ở chữ đi kèm. */
@Composable
fun TaxProgressBar(fraction: Float, tone: ChipTone, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(tone.accentColor()))
    }
}

// ---- Trạng thái chung ----

@Composable
fun TaxNoPermission(modifier: Modifier = Modifier) {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.Block, CashflowKind.Neutral, badges = false) },
        title = stringResource(R.string.m11_no_permission_title),
        message = stringResource(R.string.m11_no_permission_message),
        modifier = modifier.fillMaxSize()
    )
}

/** Khối lỗi chặn: có nút thử lại; thiếu gói thì báo "gói cao hơn" thay vì lỗi thô. */
@Composable
fun TaxLoadErrorState(error: TaxLoadError, title: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    if (error == TaxLoadError.Entitlement) {
        ArtEmptyState(
            art = { EmptyArt(Icons.Default.WorkspacePremium, CashflowKind.Neutral, badges = false) },
            title = stringResource(R.string.m11_entitlement_title),
            message = stringResource(R.string.m11_entitlement_message),
            modifier = modifier.fillMaxSize()
        )
    } else {
        ArtErrorState(
            kind = if (error == TaxLoadError.Network) ErrorKind.Network else ErrorKind.Server,
            title = title,
            message = stringResource(error.messageRes()),
            retryLabel = stringResource(R.string.m11_retry),
            onRetry = onRetry,
            modifier = modifier
        )
    }
}
