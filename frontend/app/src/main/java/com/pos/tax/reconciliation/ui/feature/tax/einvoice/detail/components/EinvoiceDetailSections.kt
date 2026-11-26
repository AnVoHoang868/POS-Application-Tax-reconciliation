package com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.tax.Einvoice
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceOutbox
import com.pos.tax.reconciliation.domain.model.tax.OutboxState
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxAlertCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxHeroAmountCard
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.NextAttempt
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.RetryError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.components.einvoiceTime
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.TaxEinvoiceUiEvent
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.TaxEinvoiceUiState
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.nextAttemptOf
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.outboxHistoryStateRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.outboxOperationRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.outboxStateRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.displayAttemptOf
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.retryNoticesOf
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.shortenMiddle
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Thẻ giá trị hóa đơn: số lớn nhất của màn (âm với hóa đơn điều chỉnh) và ghi chú giảm thuế GTGT. */
@Composable
fun EinvoiceAmountCard(e: Einvoice, modifier: Modifier = Modifier) {
    TaxHeroAmountCard(
        label = stringResource(R.string.m11_einv_detail_amount),
        amount = formatTaxMoney(e.amountTotal, ""),
        modifier = modifier
    ) {
        Text(
            stringResource(if (e.vatReductionNoted) R.string.m11_einv_detail_vat_noted_yes else R.string.m11_einv_detail_vat_noted_no),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/**
 * Thẻ "Thử lại gửi" (chỉ khi hóa đơn chờ hoặc lỗi): số lần thử, lần thử tiếp theo, trạng thái gửi, lỗi gần nhất, ghi chú
 * cố định, cảnh báo quá hạn phát hành và kết quả lần thử lại vừa rồi (NONE hoặc chưa đăng ký).
 */
@Composable
fun RetryCard(uiState: TaxEinvoiceUiState, e: Einvoice, modifier: Modifier = Modifier) {
    AppSectionCard(title = stringResource(R.string.m11_einv_retry_card), icon = Icons.Default.Replay, modifier = modifier, tonal = true) {
        InfoRow(stringResource(R.string.m11_einv_attempt), displayAttemptOf(e, uiState.detail?.outbox.orEmpty()).toString())
        InfoRow(stringResource(R.string.m11_einv_next_attempt), nextAttemptText(e, uiState.nowMillis))
        InfoRow(
            stringResource(R.string.m11_einv_outbox_state),
            stringResource(outboxStateRes(e.outboxState))
        )
        val lastError = (e.lastError ?: e.errorMessage)?.takeIf { it.isNotBlank() }
        if (lastError != null) LongText(stringResource(R.string.m11_einv_last_error), lastError)
        val notices = retryNoticesOf(e, uiState.nowMillis)
        if (notices.autoRetryHint) Text(stringResource(R.string.m11_einv_retry_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (notices.outcomeUnknown) {
            TaxAlertCard(ChipTone.Warning, Icons.Default.WarningAmber, stringResource(R.string.m11_einv_outcome_unknown_msg), modifier = Modifier.testTag("einv_outcome_unknown"))
        }
        if (notices.overdue) {
            TaxAlertCard(ChipTone.Error, Icons.Default.ErrorOutline, stringResource(R.string.m11_einv_missing_alert), modifier = Modifier.testTag("einv_missing_alert"))
        }
        if (uiState.retryNone) {
            TaxAlertCard(ChipTone.Info, Icons.Default.Info, stringResource(R.string.m11_einv_retry_none), modifier = Modifier.testTag("einv_retry_none"))
        }
        if (uiState.retryError == RetryError.NotRegistered) {
            TaxAlertCard(ChipTone.Warning, Icons.Default.WarningAmber, stringResource(R.string.m11_einv_err_not_registered), modifier = Modifier.testTag("einv_not_registered"))
        }
    }
}

@Composable
private fun nextAttemptText(e: Einvoice, nowMillis: Long): String = when (val next = nextAttemptOf(e, nowMillis)) {
    is NextAttempt.At -> einvoiceTime(next.iso)
    NextAttempt.Soon -> stringResource(R.string.m11_einv_next_soon)
    NextAttempt.Sending -> stringResource(R.string.m11_einv_row_sending)
    NextAttempt.None ->
        if (e.status == EinvoiceDocStatus.FAILED) stringResource(R.string.m11_einv_no_auto_retry) else stringResource(R.string.m11_einv_outbox_none)
}

/**
 * Thẻ "Liên kết": hóa đơn điều chỉnh đi tới hóa đơn gốc và phiếu trả; hóa đơn gốc có điều chỉnh chờ hiện cảnh báo
 * (API không trả liên kết ngược nên không có nút sang bản điều chỉnh); mọi loại có nút xem hóa đơn bán.
 */
@Composable
fun LinksCard(e: Einvoice, onEvent: (TaxEinvoiceUiEvent) -> Unit, modifier: Modifier = Modifier) {
    val adjustment = e.kind == EinvoiceKind.ADJUSTMENT
    val hasInvoice = e.invoiceId.isNotBlank()
    val hasOriginal = adjustment && e.originalId != null
    val hasReturn = e.returnOrderId != null
    val showAlert = e.kind == EinvoiceKind.ORIGINAL && e.needsAdjustment
    if (!hasInvoice && !hasOriginal && !hasReturn && !showAlert) return
    AppSectionCard(title = stringResource(R.string.m11_einv_links), icon = Icons.Default.Link, modifier = modifier, tonal = true) {
        if (hasOriginal) {
            Text(stringResource(R.string.m11_einv_adjusts_original), style = MaterialTheme.typography.bodyMedium)
            LinkButton(R.string.m11_einv_open_original, "einv_open_original") { onEvent(TaxEinvoiceUiEvent.OnOpenOriginal) }
        }
        if (adjustment && hasReturn) {
            InfoRow(stringResource(R.string.m11_einv_return_order), e.returnOrderId!!.takeLast(RETURN_ID_TAIL))
            LinkButton(R.string.m11_einv_open_return, "einv_open_return") { onEvent(TaxEinvoiceUiEvent.OnOpenReturn) }
        }
        if (showAlert) {
            TaxAlertCard(ChipTone.Warning, Icons.Default.WarningAmber, stringResource(R.string.m11_einv_needs_adjust_msg), modifier = Modifier.testTag("einv_needs_adjust"))
        }
        if (hasInvoice) {
            val label = e.invoiceCode?.let { stringResource(R.string.m11_einv_open_sale, it) } ?: stringResource(R.string.m11_einv_open_sale_plain)
            TextButton(onClick = { onEvent(TaxEinvoiceUiEvent.OnOpenInvoice) }, modifier = Modifier.heightIn(min = PosSize.touch).testTag("einv_open_sale")) { Text(label) }
        }
    }
}

@Composable
private fun LinkButton(labelRes: Int, tag: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = PosSize.touch).testTag(tag)) { Text(stringResource(labelRes)) }
}

private const val RETURN_ID_TAIL = 8

/**
 * Thẻ "Thông tin phát hành": đã phát hành thì ký hiệu, số, mã cơ quan thuế, mã nhà cung cấp, thời điểm phát hành;
 * lỗi thì mã lỗi, thông báo và lần lỗi đầu. Mọi trạng thái đều có thời điểm tạo. Mã kỹ thuật rút gọn giữa, có nút Sao chép.
 */
@Composable
fun IssueInfoCard(e: Einvoice, onEvent: (TaxEinvoiceUiEvent) -> Unit, modifier: Modifier = Modifier) {
    AppSectionCard(title = stringResource(R.string.m11_einv_issue_info), icon = Icons.Default.VerifiedUser, modifier = modifier, tonal = true) {
        when (e.status) {
            EinvoiceDocStatus.ISSUED -> {
                e.series?.let { InfoRow(stringResource(R.string.m11_einv_series), it) }
                e.number?.let { InfoRow(stringResource(R.string.m11_einv_number), it.toString()) }
                e.taxAuthorityCode?.let { CopyRow(stringResource(R.string.m11_einv_tax_authority_code), it, onEvent) }
                e.providerRef?.let { CopyRow(stringResource(R.string.m11_einv_provider_ref), it, onEvent) }
                e.issuedAt?.let { InfoRow(stringResource(R.string.m11_einv_issued_at), einvoiceTime(it)) }
            }
            EinvoiceDocStatus.FAILED -> {
                e.errorCode?.takeIf { it.isNotBlank() }?.let { InfoRow(stringResource(R.string.m11_einv_error_code), shortenMiddle(it)) }
                e.errorMessage?.takeIf { it.isNotBlank() }?.let { LongText(stringResource(R.string.m11_einv_last_error), it) }
                e.firstFailedAt?.let { Text(stringResource(R.string.m11_einv_first_failed, einvoiceTime(it)), style = MaterialTheme.typography.bodySmall) }
            }
            else -> Unit
        }
        InfoRow(stringResource(R.string.m11_einv_created_at), einvoiceTime(e.createdAt))
    }
}

/** Thẻ "Lịch sử gửi": tăng dần theo thời gian, mặc định ba dòng cuối, "Xem thêm" mở hết. Mã lạ hiện nguyên mã. */
@Composable
fun OutboxHistoryCard(uiState: TaxEinvoiceUiState, onEvent: (TaxEinvoiceUiEvent) -> Unit, modifier: Modifier = Modifier) {
    val rows = uiState.visibleOutbox()
    if (rows.isEmpty()) return
    AppSectionCard(title = stringResource(R.string.m11_einv_history), icon = Icons.Default.History, modifier = modifier, tonal = true) {
        rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            OutboxRow(row)
        }
        if (uiState.hasHiddenHistory) {
            TextButton(onClick = { onEvent(TaxEinvoiceUiEvent.OnToggleHistory) }, modifier = Modifier.heightIn(min = PosSize.touch).testTag("einv_history_more")) {
                Text(stringResource(R.string.m11_einv_see_more))
            }
        }
    }
}

@Composable
private fun OutboxRow(row: EinvoiceOutbox) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = Modifier.fillMaxWidth().padding(vertical = PosSpacing.xs)) {
        Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), verticalAlignment = Alignment.CenterVertically) {
            val operation = outboxOperationRes(row.operation)?.let { stringResource(it) } ?: row.operation
            val state = outboxHistoryStateRes(row.state)?.let { stringResource(it) } ?: row.state
            Text(
                stringResource(R.string.m11_einv_history_row, row.attempt, "$operation · $state"),
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)
            )
            Text(einvoiceTime(row.createdAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        row.lastError?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Một dòng nhãn trái, giá trị phải (xuống dòng được). */
@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth().padding(vertical = PosSpacing.xs)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/** Mã kỹ thuật: rút gọn giữa, nút "Sao chép" 48dp (chép bản đầy đủ, không ghi log). */
@Composable
private fun CopyRow(label: String, value: String, onEvent: (TaxEinvoiceUiEvent) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        InfoRow(label, shortenMiddle(value))
        TextButton(onClick = { onEvent(TaxEinvoiceUiEvent.OnCopy(value)) }, modifier = Modifier.heightIn(min = PosSize.touch)) {
            Text(stringResource(R.string.m11_einv_copy))
        }
    }
}

/** Chuỗi do nhà cung cấp trả: tối đa 3 dòng kèm "Xem thêm"; chỉ hiển thị, không dùng để suy ra logic. */
@Composable
private fun LongText(label: String, value: String) {
    var expanded by rememberSaveable(value) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value, style = MaterialTheme.typography.bodyMedium,
            maxLines = if (expanded) Int.MAX_VALUE else LONG_TEXT_LINES, overflow = TextOverflow.Ellipsis
        )
        if (!expanded && value.length > LONG_TEXT_HINT_CHARS) {
            TextButton(onClick = { expanded = true }, modifier = Modifier.heightIn(min = PosSize.touch)) { Text(stringResource(R.string.m11_einv_see_more)) }
        }
    }
}

private const val LONG_TEXT_LINES = 3
private const val LONG_TEXT_HINT_CHARS = 90
