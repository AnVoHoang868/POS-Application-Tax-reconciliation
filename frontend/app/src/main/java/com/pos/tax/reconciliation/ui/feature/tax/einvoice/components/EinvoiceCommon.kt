package com.pos.tax.reconciliation.ui.feature.tax.einvoice.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.tax.Einvoice
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceRegistration
import com.pos.tax.reconciliation.ui.common.ChipSize
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.SkeletonScope
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxAlertCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxSkeletonBlock
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.RegistrationNotice
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.einvoiceKindRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.einvoiceStageOf
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.einvoiceStatusRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.labelRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.tone
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.einvoiceTone
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.needsAction
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.registrationNoticeOf
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.showOverdueChip
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Chip trạng thái: luôn có chữ và biểu tượng; mã lạ hiện nguyên mã máy chủ trả, không bỏ qua. */
@Composable
fun EinvoiceStatusChip(status: EinvoiceDocStatus, rawCode: String, modifier: Modifier = Modifier, size: ChipSize = ChipSize.Regular) {
    val icon = when (status) {
        EinvoiceDocStatus.PENDING -> Icons.Default.Schedule
        EinvoiceDocStatus.ISSUED -> Icons.Default.CheckCircle
        EinvoiceDocStatus.FAILED -> Icons.Default.ErrorOutline
        EinvoiceDocStatus.CANCELLED, EinvoiceDocStatus.UNKNOWN -> Icons.Default.Block
    }
    val text = einvoiceStatusRes(status)?.let { stringResource(it) } ?: rawCode
    AppStatusChip(text, einvoiceTone(status), modifier, icon, accessible = true, size = size)
}

/** Chip loại: gốc trung tính, điều chỉnh và thay thế tông Info (có biểu tượng); mã lạ hiện nguyên mã. */
@Composable
fun EinvoiceKindChip(kind: EinvoiceKind, rawCode: String, modifier: Modifier = Modifier) {
    val text = einvoiceKindRes(kind)?.let { stringResource(it) } ?: rawCode
    when (kind) {
        EinvoiceKind.ADJUSTMENT -> AppStatusChip(text, ChipTone.Info, modifier, Icons.Default.SwapVert, accessible = true)
        EinvoiceKind.REPLACEMENT -> AppStatusChip(text, ChipTone.Info, modifier, Icons.Default.Autorenew, accessible = true)
        EinvoiceKind.INFO_ADJUSTMENT -> AppStatusChip(text, ChipTone.Info, modifier, Icons.Default.SwapVert, accessible = true)
        else -> AppStatusChip(text, ChipTone.Neutral, modifier, accessible = true)
    }
}

/** Chip phụ: giai đoạn qua SePay (đang chờ, chưa xác nhận, SePay báo lỗi), bản giả lập, quá hạn phát hành, cần hóa đơn điều chỉnh. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EinvoiceExtraChips(e: Einvoice, modifier: Modifier = Modifier) {
    val stage = einvoiceStageOf(e)
    val overdue = showOverdueChip(e)
    if (!overdue && !e.needsAdjustment && stage == null && !e.isSimulated) return
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)
    ) {
        if (stage != null) AppStatusChip(stringResource(stage.labelRes()), stage.tone(), icon = Icons.Default.Schedule, accessible = true, modifier = Modifier.testTag("einv_stage"))
        if (e.isSimulated) AppStatusChip(stringResource(R.string.m11_einv_chip_simulated), ChipTone.Neutral, icon = Icons.Default.Block, accessible = true)
        if (overdue) AppStatusChip(stringResource(R.string.m11_einv_chip_overdue), ChipTone.Error, icon = Icons.Default.ErrorOutline, accessible = true)
        if (e.needsAdjustment) AppStatusChip(stringResource(R.string.m11_einv_chip_needs_adjust), ChipTone.Warning, icon = Icons.Default.ReceiptLong, accessible = true)
    }
}

/** Thời điểm theo giờ Việt Nam "dd/MM/yyyy HH:mm"; chuỗi không đọc được thì rỗng. */
fun einvoiceTime(iso: String?): String = VnTime.formatDateTime(iso)

/**
 * Thẻ nghĩa vụ đăng ký (E1) theo dữ liệu máy chủ; không tự so ngày hạn. [onRegister] khác null thì thẻ cần xử lý có nút
 * "Đăng ký hóa đơn điện tử" (chỉ người có tax.manage); [registerEnabled] mờ nút kèm lý do ở [registerWhy].
 */
@Composable
fun RegistrationCard(
    registration: EinvoiceRegistration,
    modifier: Modifier = Modifier,
    onRegister: (() -> Unit)? = null,
    registerEnabled: Boolean = true,
    registerWhy: String? = null
) {
    val notice = registrationNoticeOf(registration)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
        val action: (@Composable () -> Unit)? = if (onRegister != null && notice.needsAction()) {
            {
                Column {
                    TextButton(
                        onClick = onRegister,
                        enabled = registerEnabled,
                        modifier = Modifier.heightIn(min = PosSize.touch).testTag("einv_register")
                    ) { Text(stringResource(R.string.m11_einv_reg_btn)) }
                    if (registerWhy != null) Text(registerWhy, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else null
        val deadlineText = { d: com.pos.tax.reconciliation.core.util.VnDate? -> d?.toDisplay().orEmpty() }
        when (notice) {
            is RegistrationNotice.Overdue -> TaxAlertCard(
                tone = ChipTone.Error, icon = Icons.Default.ErrorOutline,
                title = stringResource(R.string.m11_einv_reg_overdue_title),
                message = stringResource(R.string.m11_einv_reg_overdue_msg, deadlineText(notice.deadline)),
                action = action, modifier = Modifier.testTag("einv_reg_overdue")
            )
            is RegistrationNotice.Required -> TaxAlertCard(
                tone = ChipTone.Warning, icon = Icons.Default.WarningAmber,
                message = stringResource(R.string.m11_einv_reg_required_msg, deadlineText(notice.deadline)),
                action = action, modifier = Modifier.testTag("einv_reg_required")
            )
            is RegistrationNotice.Rejected -> TaxAlertCard(
                tone = ChipTone.Error, icon = Icons.Default.Block,
                title = stringResource(R.string.m11_einv_reg_rejected_title),
                message = notice.message ?: stringResource(R.string.m11_einv_reg_rejected_title),
                action = action, modifier = Modifier.testTag("einv_reg_rejected")
            )
            RegistrationNotice.Accepted -> AppStatusChip(
                stringResource(R.string.m11_einv_reg_accepted), ChipTone.Success, icon = Icons.Default.CheckCircle, accessible = true,
                modifier = Modifier.testTag("einv_reg_accepted")
            )
            RegistrationNotice.None -> Unit
        }
        if (!registration.taxCodePresent) {
            Text(
                stringResource(R.string.m11_einv_reg_no_taxcode),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("einv_no_taxcode")
            )
        }
    }
}

/** Khung xương danh sách: bốn thẻ có vạch trái. Nhãn đọc là "Đang tải". */
@Composable
fun EinvoiceSkeleton(modifier: Modifier = Modifier) {
    val loading = stringResource(R.string.m11_loading)
    SkeletonScope {
        Column(modifier.semantics { contentDescription = loading }, verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            repeat(SKELETON_CARDS) { TaxSkeletonBlock(SKELETON_CARD_HEIGHT, Modifier, PosRadius.card) }
        }
    }
}

private const val SKELETON_CARDS = 4
private val SKELETON_CARD_HEIGHT = 128.dp

/** Chấm trong một dòng phụ: bỏ phần rỗng. */
fun joinParts(vararg parts: String?): String = parts.filter { !it.isNullOrBlank() }.joinToString(" · ")
