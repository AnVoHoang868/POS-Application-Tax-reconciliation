package com.pos.tax.reconciliation.ui.feature.tax.einvoice.list.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.tax.Einvoice
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.statusTone
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.NextAttempt
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.components.EinvoiceExtraChips
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.components.EinvoiceStatusChip
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.components.einvoiceTime
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.components.joinParts
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.einvoiceKindRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.einvoiceTone
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.nextAttemptOf
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Một hóa đơn điện tử trong danh sách (E1): vạch trái theo trạng thái, mã hóa đơn bán và chip trạng thái, loại và
 * ký hiệu/số (khi đã phát hành), thời điểm tạo và số tiền, dòng theo trạng thái, chip phụ. Chạm cả thẻ mở chi tiết.
 */
@Composable
fun EinvoiceCard(item: Einvoice, nowMillis: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tone = statusTone(einvoiceTone(item.status))
    val unknownCode = stringResource(R.string.m11_einv_unknown_code)
    val code = item.invoiceCode ?: unknownCode
    AppSurfaceCard(modifier = modifier.fillMaxWidth().testTag("einv_row"), onClick = onClick) {
        Row(Modifier.heightIn(min = PosSize.rowMin).fillMaxWidth()) {
            Box(Modifier.width(PosSize.accentBar).fillMaxHeight().background(tone.accent))
            Column(Modifier.weight(1f).padding(PosSpacing.m), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                    Text(
                        code, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    EinvoiceStatusChip(item.status, item.statusCode)
                }
                Text(
                    joinParts(kindText(item), issuedMeta(item)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                    Text(
                        stringResource(R.string.m11_einv_row_created, einvoiceTime(item.createdAt)),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    MoneyText(
                        formatTaxMoney(item.amountTotal, ""), MoneyTextStyles.medium(), MaterialTheme.colorScheme.onSurface,
                        autoSize = true, modifier = Modifier.weight(1f)
                    )
                }
                StatusLine(item, nowMillis)
                EinvoiceExtraChips(item)
            }
        }
    }
}

@Composable
private fun kindText(item: Einvoice): String = einvoiceKindRes(item.kind)?.let { stringResource(it) } ?: item.kindCode

/** "Ký hiệu {series} · Số {number}" chỉ với hóa đơn đã phát hành; thiếu số hoặc ký hiệu thì bỏ phần đó. */
@Composable
private fun issuedMeta(item: Einvoice): String? {
    if (item.status != EinvoiceDocStatus.ISSUED) return null
    val series = item.series
    val number = item.number
    return if (series != null && number != null) stringResource(R.string.m11_einv_series_number, series, number.toString())
    else series ?: number?.toString()
}

/** Dòng 4 theo trạng thái: chờ (số lần thử, lần tiếp theo), lỗi (thông báo), đã phát hành (thời điểm); đã hủy không có. */
@Composable
private fun StatusLine(item: Einvoice, nowMillis: Long) {
    val text = when (item.status) {
        EinvoiceDocStatus.PENDING -> if (item.isOutcomeUnknown) null else when (val next = nextAttemptOf(item, nowMillis)) {
            is NextAttempt.At -> stringResource(R.string.m11_einv_row_attempt, item.attempt, einvoiceTime(next.iso))
            NextAttempt.Sending -> stringResource(R.string.m11_einv_row_sending)
            NextAttempt.Soon, NextAttempt.None -> stringResource(R.string.m11_einv_row_attempt_now, item.attempt)
        }
        EinvoiceDocStatus.FAILED -> item.errorMessage
        EinvoiceDocStatus.ISSUED -> item.issuedAt?.let { stringResource(R.string.m11_einv_row_issued_at, einvoiceTime(it)) }
        EinvoiceDocStatus.CANCELLED, EinvoiceDocStatus.UNKNOWN -> null
    }?.takeIf { it.isNotBlank() } ?: return
    Text(
        text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.semantics { contentDescription = text }
    )
}
