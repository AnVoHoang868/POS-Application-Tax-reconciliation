package com.pos.tax.reconciliation.ui.feature.tax.declaration.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.TaxDeclaration
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipSize
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.tax.components.RowEmphasis
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxAlertCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxHeroAmountCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxKeyValueRow
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxOverdueChip
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxStat
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxStatPair
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxStatusChip
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxWarningGroup
import com.pos.tax.reconciliation.ui.feature.tax.components.WARNING_SOURCE_CHANGED
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.declaration.TaxDeclarationUiState
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Một tuần tối đa tính "Còn N ngày" cho hạn nộp. */
private const val DAYS_LEFT_LIMIT = 7L

/** Dải trạng thái: chip trạng thái cỡ lớn, "Bổ sung lần N" và QUÁ HẠN; tự xuống dòng khi phông lớn. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeclarationStatusStrip(d: TaxDeclaration, today: VnDate) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
    ) {
        TaxStatusChip(d.status, size = ChipSize.Large)
        if (d.amendmentNo > 0) {
            AppStatusChip(stringResource(R.string.m11_amendment_no, d.amendmentNo), ChipTone.Neutral, accessible = true, size = ChipSize.Large)
        }
        if (d.item.isOverdue(today)) TaxOverdueChip()
    }
}

/**
 * Biểu ngữ trạng thái theo biến thể (một thẻ duy nhất) và, nếu có, cảnh báo "dữ liệu nguồn đã đổi". Phần CHẶN CHỐT do
 * [DeclarationWarnings] hiển thị đúng một lần; chỉ khi máy chủ báo `blocked` mà không có cảnh báo chặn nào mới hiện thẻ lỗi chung.
 */
@Composable
fun DeclarationBanners(state: TaxDeclarationUiState, d: TaxDeclaration) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
        when {
            state.isPreview -> TaxAlertCard(ChipTone.Neutral, Icons.Default.Visibility, stringResource(R.string.m11_decl_banner_preview_short))
            state.isDraft -> TaxAlertCard(ChipTone.Warning, Icons.Default.Edit, stringResource(R.string.m11_decl_banner_draft))
            state.isFinalized -> TaxAlertCard(ChipTone.Info, Icons.Default.Lock, stringResource(R.string.m11_decl_banner_finalized))
            state.isSubmitted -> TaxAlertCard(ChipTone.Success, Icons.Default.CheckCircle, submittedText(d))
        }
        if ((state.isFinalized || state.isSubmitted) && d.sourceChanged == true) {
            TaxAlertCard(ChipTone.Warning, Icons.Default.WarningAmber, stringResource(R.string.m11_decl_banner_source_changed))
        }
        if (d.blocked && d.blockingWarnings.isEmpty()) {
            TaxAlertCard(ChipTone.Error, Icons.Default.Block, stringResource(R.string.m11_decl_banner_blocked))
        }
        TaxAlertCard(ChipTone.Neutral, Icons.Default.Info, stringResource(R.string.m11_decl_estimate_disclaimer))
    }
}

@Composable
private fun submittedText(d: TaxDeclaration): String {
    val date = VnTime.dateOf(d.submittedAt)?.toDisplay().orEmpty()
    val ref = d.submissionRef
    return if (ref.isNullOrBlank()) stringResource(R.string.m11_decl_banner_submitted, date)
    else stringResource(R.string.m11_decl_banner_submitted_ref, date, ref)
}

/**
 * Thẻ tóm tắt: số lớn nhất là `total_payable` của máy chủ (VAT + TNCN) khi có; chưa có (xem thử, bản cũ) thì ứng dụng không tự cộng
 * và giữ doanh thu làm số lớn nhất. Hai ô chỉ số thuế bên dưới, dòng giảm thuế/nộp thừa và hạn nộp (+ QUÁ HẠN, "Còn N ngày"). Số lấy nguyên từ máy chủ.
 */
@Composable
fun DeclarationSummaryCard(d: TaxDeclaration, today: VnDate, modifier: Modifier = Modifier) {
    val dash = stringResource(R.string.m11_placeholder_none)
    val item = d.item
    val unknown = !item.payableKnown && d.periodType != TaxPeriodType.ANNUAL_NOTICE
    val total = item.totalPayable?.takeIf { d.periodType != TaxPeriodType.ANNUAL_NOTICE }
    val label = stringResource(
        when {
            unknown || total != null -> R.string.m11_decl_total_payable
            d.periodType == TaxPeriodType.ANNUAL_NOTICE -> R.string.m11_decl_notice_revenue
            else -> R.string.m11_decl_revenue
        }
    )
    TaxHeroAmountCard(
        label = label,
        amount = if (unknown) stringResource(R.string.m11_decl_payable_unknown) else formatTaxMoney(total ?: item.revenueTotal, dash),
        modifier = modifier
    ) {
        if (unknown || total != null) TaxKeyValueRow(stringResource(R.string.m11_decl_revenue), formatTaxMoney(item.revenueTotal, dash), divider = false)
        when (d.periodType) {
            TaxPeriodType.QUARTER -> TaxStatPair(
                TaxStat(Icons.Default.AccountBalance, stringResource(R.string.m11_ov_vat), if (unknown) dash else formatTaxMoney(item.vatPayable, dash), ChipTone.Info),
                TaxStat(Icons.Default.Payments, stringResource(R.string.m11_ov_pit), if (unknown) dash else formatTaxMoney(item.pitPayable, dash), ChipTone.Warning)
            )
            TaxPeriodType.ANNUAL_SETTLEMENT -> TaxStatPair(
                TaxStat(Icons.Default.Payments, stringResource(R.string.m11_decl_pit), if (unknown) dash else formatTaxMoney(item.pitPayable, dash), ChipTone.Warning),
                if (item.pitReductionAmount > 0) {
                    TaxStat(Icons.Default.Savings, stringResource(R.string.m11_decl_pit_reduction), formatTaxMoney(item.pitReductionAmount, dash), ChipTone.Success)
                } else null
            )
            TaxPeriodType.ANNUAL_NOTICE -> Unit
        }
        if (d.periodType == TaxPeriodType.QUARTER && item.pitReductionAmount > 0) {
            TaxKeyValueRow(stringResource(R.string.m11_decl_pit_reduction), formatTaxMoney(item.pitReductionAmount, dash), divider = false)
        }
        val overpaid = item.pitOverpaid
        if (d.periodType == TaxPeriodType.ANNUAL_SETTLEMENT && overpaid != null && overpaid > 0) {
            TaxKeyValueRow(stringResource(R.string.m11_decl_overpaid), formatTaxMoney(overpaid, dash), emphasis = RowEmphasis.Strong, divider = false)
        }
        // A quarter with no new tax: tax is the cumulative figure minus the previous quarter, so say where it already went.
        val cur = d.currentQuarter
        if (d.periodType == TaxPeriodType.QUARTER && !unknown && item.vatPayable == 0L && item.pitPayable == 0L && cur != null) {
            val vatCum = cur.vatCum ?: 0L
            val pitCum = cur.pitAfterReductionCum ?: cur.pitCum ?: 0L
            if (vatCum + pitCum > 0) {
                Text(
                    stringResource(R.string.m11_decl_no_new_tax, formatTaxMoney(vatCum + pitCum, dash), formatTaxMoney(vatCum, dash), formatTaxMoney(pitCum, dash)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        DueLine(d, today)
    }
}

/** Hạn nộp, chip QUÁ HẠN hoặc "Còn N ngày" (chỉ khi chưa nộp và còn không quá 7 ngày, tính từ ngày hôm nay có sẵn). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DueLine(d: TaxDeclaration, today: VnDate) {
    val due = d.item.dueDate ?: return
    val daysLeft = due.epochDay - today.epochDay
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
    ) {
        Text(stringResource(R.string.m11_decl_due, due.toDisplay()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        val overdue = d.item.isOverdue(today)
        if (!overdue && d.status != DeclarationStatus.SUBMITTED && daysLeft in 0..DAYS_LEFT_LIMIT) {
            AppStatusChip(stringResource(R.string.m11_decl_days_left, daysLeft.toInt()), ChipTone.Warning, accessible = true)
        }
    }
}

/** Cảnh báo của tờ khai, trừ SOURCE_CHANGED (đã có biểu ngữ riêng); gom theo mức. */
@Composable
fun DeclarationWarnings(d: TaxDeclaration) {
    TaxWarningGroup(d.warnings, hideCode = WARNING_SOURCE_CHANGED)
}
