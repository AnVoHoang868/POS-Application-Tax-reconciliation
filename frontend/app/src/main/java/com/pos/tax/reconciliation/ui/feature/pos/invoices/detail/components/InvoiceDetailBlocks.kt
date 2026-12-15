package com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.pos.Invoice
import com.pos.tax.reconciliation.domain.model.pos.InvoiceLine
import com.pos.tax.reconciliation.domain.model.pos.InvoiceLineType
import com.pos.tax.reconciliation.domain.model.pos.InvoicePayment
import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import com.pos.tax.reconciliation.domain.model.pos.OverpaidStatus
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.pos.labelRes
import com.pos.tax.reconciliation.ui.feature.pos.overpaidResolutionRes
import com.pos.tax.reconciliation.ui.feature.pos.overpaidTone
import com.pos.tax.reconciliation.ui.feature.pos.tone
import com.pos.tax.reconciliation.ui.theme.warningContent
import kotlinx.coroutines.delay
import java.math.BigDecimal

private fun qty(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

@Composable
private fun rememberRemainingMillis(expiresAtIso: String?): Long? {
    val target = remember(expiresAtIso) { IsoDate.toMillis(expiresAtIso) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(target) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    return target?.let { (it - now).coerceAtLeast(0L) }
}

private fun formatCountdown(millis: Long): String {
    val totalSeconds = millis / 1000
    return "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

/** Đầu hóa đơn: mã, trạng thái, tổng tiền, đã nhận và còn thiếu. */
@Composable
internal fun InvoiceHeaderCard(invoice: Invoice, modifier: Modifier = Modifier) {
    val summary = invoice.summary
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(summary.code, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (summary.hasOverpaid) AppStatusChip(stringResource(R.string.pos_overpaid_chip), summary.overpaidStatus.overpaidTone())
                AppStatusChip(stringResource(invoice.status.labelRes()), invoice.status.tone())
            }
            if (summary.hasOverpaid) OverpaidNote(invoice)
            Text(
                text = listOfNotNull(
                    IsoDate.formatDateTime(summary.createdTime).takeIf { it.isNotBlank() },
                    summary.createdByName
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            summary.customerName?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            HorizontalDivider()
            AmountLine(stringResource(R.string.pos_summary_total), invoice.summary.totalAmount)
            if (invoice.voucherDiscountAmount > 0) AmountLine(stringResource(R.string.pos_discount_voucher), -invoice.voucherDiscountAmount)
            if (invoice.manualDiscountAmount > 0) AmountLine(stringResource(R.string.pos_discount_manual), -invoice.manualDiscountAmount)
            if (invoice.loyaltyDiscountAmount > 0) AmountLine(stringResource(R.string.pos_discount_points), -invoice.loyaltyDiscountAmount)
            AmountLine(stringResource(R.string.pos_summary_payable), summary.paymentAmount, emphasized = true)
            if (invoice.status == InvoiceStatus.PENDING_PAYMENT) {
                AmountLine(stringResource(R.string.pos_detail_received), summary.paidAmount)
                AmountLine(stringResource(R.string.pos_payment_remaining), invoice.remainingAmount, emphasized = true, error = true)
            }
            if (invoice.status == InvoiceStatus.CANCELLED) {
                invoice.cancelReason?.let {
                    Text(
                        stringResource(R.string.pos_detail_cancel_reason, it),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (invoice.loyaltyPointsEarned > 0) {
                Text(
                    stringResource(R.string.pos_detail_points_earned, invoice.loyaltyPointsEarned),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            invoice.note?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AmountLine(label: String, amount: Long, emphasized: Boolean = false, error: Boolean = false) {
    val color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            style = if (emphasized) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Normal,
            color = color
        )
        Text(
            CurrencyFormatter.formatVnd(amount),
            style = if (emphasized) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Normal,
            color = color
        )
    }
}

/** Khoản chuyển khoản đang chờ: mã QR, thông tin tài khoản, nội dung chuyển khoản, đếm ngược hết hạn. */
@Composable
internal fun PendingTransferCard(
    payment: InvoicePayment,
    canConfirmManual: Boolean,
    enabled: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val remaining = rememberRemainingMillis(payment.expiresAt)
    val clipboard = LocalClipboardManager.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.pos_detail_waiting_transfer, stringResource(payment.method.labelRes())),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (remaining != null) {
                    AppStatusChip(
                        text = if (remaining > 0) formatCountdown(remaining) else stringResource(R.string.pos_detail_expired),
                        tone = if (remaining > 0) com.pos.tax.reconciliation.ui.common.ChipTone.Warning
                        else com.pos.tax.reconciliation.ui.common.ChipTone.Error
                    )
                }
            }
            Text(
                CurrencyFormatter.formatVnd(payment.amount),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            if (!payment.qrPayload.isNullOrBlank()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(240.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
                ) {
                    AsyncImage(
                        model = payment.qrPayload,
                        contentDescription = stringResource(R.string.pos_detail_qr),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(228.dp)
                    )
                }
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                payment.accountHolder?.let { InfoLine(stringResource(R.string.pos_detail_holder), it) }
                payment.bankCode?.let { InfoLine(stringResource(R.string.pos_detail_bank), it) }
                payment.accountNumber?.let { InfoLine(stringResource(R.string.pos_detail_account_number), it) }
                (payment.transferContent ?: payment.transferCode)?.let { content ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { InfoLine(stringResource(R.string.pos_detail_transfer_content), content) }
                        IconButton(onClick = { clipboard.setText(AnnotatedString(content)) }) {
                            Icon(Icons.Default.ContentCopy, stringResource(R.string.pos_detail_copy))
                        }
                    }
                }
            }
            if (canConfirmManual) {
                AppPrimaryButton(
                    text = stringResource(R.string.pos_detail_confirm_manual),
                    onClick = onConfirm,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            OutlinedButton(onClick = onCancel, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.pos_detail_cancel_payment))
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** Danh sách các khoản thanh toán của hóa đơn (trừ khoản đang chờ đã hiện thành thẻ riêng). */
/**
 * Khách chuyển khoản thừa (M10): hóa đơn vẫn hoàn tất vì đã thu đủ, phần thừa không phải doanh thu và chờ chủ cửa hàng
 * hoàn lại hoặc ghi nhận ở màn Đối soát. Thu ngân thấy ngay để báo khách thay vì chỉ thấy "Hoàn tất".
 */
@Composable
private fun OverpaidNote(invoice: Invoice) {
    val summary = invoice.summary
    val amount = CurrencyFormatter.formatVnd(summary.overpaidAmount)
    val resolution = invoice.payments.firstNotNullOfOrNull { overpaidResolutionRes(it.overpaidResolution) }
    val handled = summary.overpaidStatus == OverpaidStatus.RESOLVED
    Text(
        text = if (handled && resolution != null) {
            stringResource(R.string.pos_overpaid_resolved, amount, stringResource(resolution))
        } else {
            stringResource(R.string.pos_overpaid_pending, amount)
        },
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (handled) null else FontWeight.SemiBold,
        color = if (handled) MaterialTheme.colorScheme.onSurfaceVariant else warningContent()
    )
}

@Composable
internal fun PaymentsBlock(invoice: Invoice, modifier: Modifier = Modifier) {
    val payments = invoice.payments.filterNot { it.isPendingTransfer }
    if (payments.isEmpty()) return
    SectionSurface(stringResource(R.string.pos_detail_payments), modifier) {
        payments.forEach { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(p.method.labelRes()), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(p.accountName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (p.tenderedAmount != null) {
                        Text(
                            stringResource(R.string.pos_detail_tendered_change, CurrencyFormatter.formatVnd(p.tenderedAmount), CurrencyFormatter.formatVnd(p.changeAmount ?: 0L)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (p.overpaidAmount > 0) {
                        Text(
                            stringResource(
                                R.string.pos_payment_received_overpaid,
                                CurrencyFormatter.formatVnd(p.amount + p.overpaidAmount), CurrencyFormatter.formatVnd(p.overpaidAmount)
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = warningContent()
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(CurrencyFormatter.formatVnd(p.amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    AppStatusChip(stringResource(p.status.labelRes()), p.status.tone())
                }
            }
        }
    }
}

/** Danh sách dòng hàng. Combo: dòng con thụt vào và không hiện tiền (doanh thu tính ở dòng con theo máy chủ). */
@Composable
internal fun LinesBlock(invoice: Invoice, modifier: Modifier = Modifier) {
    SectionSurface(stringResource(R.string.pos_detail_lines), modifier) {
        invoice.lines.forEach { line -> LineRow(line) }
    }
}

@Composable
private fun LineRow(line: InvoiceLine) {
    val child = line.lineType == InvoiceLineType.COMBO_CHILD
    Row(Modifier.fillMaxWidth().padding(start = if (child) 16.dp else 0.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(
                line.productName,
                style = if (child) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                fontWeight = if (child) FontWeight.Normal else FontWeight.SemiBold
            )
            Text(
                text = "${qty(line.quantity)}${line.unit?.let { " $it" }.orEmpty()} × ${CurrencyFormatter.formatVnd(line.sellingPrice)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            line.serial?.let {
                Text("IMEI/Serial: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            line.warrantyEndDate?.let {
                Text(
                    stringResource(R.string.pos_receipt_warranty_until, IsoDate.formatDate(it)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (!child) {
            Text(CurrencyFormatter.formatVnd(line.amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SectionSurface(title: String, modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            content()
        }
    }
}
