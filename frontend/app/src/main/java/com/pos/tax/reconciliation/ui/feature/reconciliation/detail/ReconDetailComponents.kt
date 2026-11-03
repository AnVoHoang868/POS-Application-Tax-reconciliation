package com.pos.tax.reconciliation.ui.feature.reconciliation.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.PaymentSuggestion
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveAction
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.cashbook.components.ChoiceField
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.BasisPoints
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconFormat
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconLabels
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconPrimaryAction
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconResultChip
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

/** Dòng "nhãn: giá trị". Giá trị có thể nhiều dòng (nội dung chuyển khoản hiện đầy đủ, không sao chép). */
@Composable
internal fun DetailRow(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Thẻ giao dịch: số tiền lớn kèm nhãn "Tiền vào", chip kết quả và trạng thái xử lý, rồi các dòng thông tin theo bốn mốc
 * thời gian. Số tài khoản đối tác chỉ ở dạng che do máy chủ trả; không có nút sao chép.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransactionCard(detail: ReconDetail, modifier: Modifier = Modifier) {
    val txn = detail.txn.brief
    AppSurfaceCard(modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = ReconFormat.signedMoney(txn.amount),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.tertiary
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.recon_common_amount_in),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 4.dp)
                )
                ReconResultChip(detail.result)
                if (detail.isHandled) {
                    AppStatusChip(stringResource(R.string.recon_status_resolved), ChipTone.Success)
                } else if (detail.result != ReconResult.MATCHED && detail.result != ReconResult.MANUAL_CONFIRMED) {
                    AppStatusChip(stringResource(R.string.recon_status_pending), ChipTone.Warning)
                }
            }
            DetailRow(stringResource(R.string.recon_det_time), ReconFormat.dateTime(txn.transactionTimeIso))
            val bank = detail.txn.provider?.let { stringResource(R.string.recon_common_account_label, txn.accountName, it) } ?: txn.accountName
            DetailRow(stringResource(R.string.recon_det_account), bank)
            txn.counterpartyName?.let { DetailRow(stringResource(R.string.recon_det_counterparty), it) }
            txn.counterpartyAccountMasked?.let { DetailRow(stringResource(R.string.recon_det_cp_account), it) }
            txn.description?.let { DetailRow(stringResource(R.string.recon_det_description), it) }
            DetailRow(
                stringResource(R.string.recon_det_source),
                stringResource(if (detail.txn.isManualEntry) R.string.recon_det_source_manual else R.string.recon_det_source_import)
            )
            detail.txn.importedAtIso?.let { DetailRow(stringResource(R.string.recon_det_imported_at), ReconFormat.dateTime(it)) }
            detail.reconciliationTimeIso?.let { DetailRow(stringResource(R.string.recon_det_reconciled_at), ReconFormat.dateTime(it)) }
            detail.resolution?.processedAtIso?.let { DetailRow(stringResource(R.string.recon_det_processed_at), ReconFormat.dateTime(it)) }
            detail.resolution?.processedByName?.let { DetailRow(stringResource(R.string.recon_det_processed_by), it) }
        }
    }
}

/** Thẻ kết quả: lý do, cần thu, đã nhận, chênh lệch (thiếu hoặc thừa) và khoản thanh toán liên quan kèm "Mở hóa đơn". */
@Composable
internal fun ResultCard(detail: ReconDetail, onOpenInvoice: (String) -> Unit, modifier: Modifier = Modifier) {
    val reason = ReconLabels.reasonRes(detail.discrepancyReason)
    val payment = detail.relatedPayment
    val showAmounts = detail.result == ReconResult.UNDERPAID || detail.result == ReconResult.OVERPAID
    if (reason == null && !showAmounts && payment == null) return
    AppSurfaceCard(modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            reason?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold) }
            if (showAmounts) {
                DetailRow(stringResource(R.string.recon_det_expected), ReconFormat.money(detail.expectedAmount))
                DetailRow(stringResource(R.string.recon_det_actual), ReconFormat.money(detail.actualAmount))
                DetailRow(stringResource(R.string.recon_det_difference), ReconFormat.signedMoney(detail.differenceAmount))
            }
            if (payment != null) {
                Text(
                    stringResource(R.string.recon_det_related_payment),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                DetailRow(stringResource(R.string.recon_det_invoice), payment.invoiceCode)
                payment.transferCode?.let { DetailRow(stringResource(R.string.recon_det_transfer_code), it) }
                ReconLabels.invoiceStatusRes(payment.invoiceStatus)?.let {
                    DetailRow(stringResource(R.string.recon_det_invoice_status), stringResource(it))
                }
                TextButton(onClick = { onOpenInvoice(payment.invoiceId) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.recon_common_open_invoice))
                }
            }
        }
    }
}

/** Thẻ "Đã xử lý": hành động, lý do, thời điểm, người xử lý (nếu có). Không có nút ghi. */
@Composable
internal fun ResolvedCard(detail: ReconDetail, modifier: Modifier = Modifier) {
    val resolution = detail.resolution
    AppSurfaceCard(modifier = modifier, tone = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.recon_det_resolved_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            resolution?.action?.let { DetailRow(stringResource(R.string.recon_det_action_title), stringResource(ReconLabels.actionRes(it))) }
            resolution?.note?.takeIf { it.isNotBlank() }?.let { DetailRow(stringResource(R.string.recon_det_note_label), it) }
        }
    }
}

/** Gợi ý khoản đang chờ (tối đa 5, chọn một): thẻ cao >= 72dp, cả thẻ chạm được. Gợi ý không ghi gì cho tới khi xác nhận. */
@Composable
internal fun SuggestionsSection(
    suggestions: List<PaymentSuggestion>,
    selectedId: String?,
    enabled: Boolean,
    issue: ReconIssue?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.recon_det_suggest_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        if (suggestions.isEmpty()) {
            Text(
                stringResource(R.string.recon_det_suggest_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        suggestions.forEach { suggestion ->
            SuggestionCard(suggestion, selected = suggestion.paymentId == selectedId, enabled = enabled, onSelect = { onSelect(suggestion.paymentId) })
        }
        issue?.let {
            Text(
                text = stringResource(ReconLabels.issueRes(it)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionCard(suggestion: PaymentSuggestion, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = 72.dp).padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
        ) {
            RadioButton(selected = selected, onClick = null, enabled = enabled, modifier = Modifier.padding(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(suggestion.invoiceCode, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                suggestion.transferCode?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = stringResource(R.string.recon_det_suggest_need, ReconFormat.money(suggestion.paymentAmount)),
                    style = MaterialTheme.typography.bodyMedium
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (suggestion.sameAmount) {
                        AppStatusChip(stringResource(R.string.recon_det_suggest_same_amount), ChipTone.Success)
                    } else {
                        AppStatusChip(
                            stringResource(R.string.recon_det_suggest_near_amount, BasisPoints.percentText(suggestion.differenceBp)),
                            ChipTone.Warning
                        )
                    }
                    suggestion.createdAtIso?.let {
                        Text(
                            text = stringResource(R.string.recon_det_suggest_created, ReconFormat.dateTime(it)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** Thẻ chọn một hành động (cao >= 64dp): tên và mô tả một dòng. Chỉ dựng hành động nằm trong `allowed_actions`. */
@Composable
internal fun ActionChoice(action: ResolveAction, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = 64.dp).padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
        ) {
            RadioButton(selected = selected, onClick = null, enabled = enabled, modifier = Modifier.padding(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(ReconLabels.actionRes(action)),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    stringResource(ReconLabels.actionDescRes(action)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Khối thông tin theo hành động đã chọn (hoàn tiền, thu phần còn thiếu, bỏ qua). Null nếu hành động không cần giải thích. */
@Composable
internal fun ActionInfo(state: ReconDetailUiState, modifier: Modifier = Modifier) {
    val detail = state.detail ?: return
    val text = when (state.selectedAction) {
        ResolveAction.REFUND_CUSTOMER -> stringResource(R.string.recon_det_refund_info)
        ResolveAction.IGNORE -> stringResource(R.string.recon_det_ignore_info)
        ResolveAction.COLLECT_REMAINDER -> stringResource(
            R.string.recon_det_collect_info,
            ReconFormat.money(detail.actualAmount),
            ReconFormat.money(kotlin.math.abs(detail.differenceAmount))
        )
        else -> null
    } ?: return
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
    }
}

/** Cảnh báo vàng khi số tiền chuyển khác số cần thu của khoản đã chọn (G-8); máy chủ có thể từ chối với AMOUNT_MISMATCH. */
@Composable
internal fun AmountMismatchWarning(transferred: Long, expected: Long, modifier: Modifier = Modifier) {
    Surface(
        color = SemanticWarning.copy(alpha = 0.18f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = SemanticWarning, modifier = Modifier.size(20.dp))
            Text(
                text = stringResource(R.string.recon_det_amount_mismatch, ReconFormat.money(transferred), ReconFormat.money(expected)),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/** Ô chọn danh mục thu khác (chạm mở bảng đáy). Lỗi hiện ngay dưới ô. */
@Composable
internal fun CategoryField(state: ReconDetailUiState, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val error = state.categoryIssue?.let { stringResource(ReconLabels.issueRes(it)) }
    ChoiceField(
        label = stringResource(R.string.recon_det_category_label),
        value = state.selectedCategory?.name,
        placeholder = stringResource(R.string.recon_det_hint_category),
        onClick = onClick,
        enabled = enabled,
        error = error,
        modifier = modifier
    )
}

/** Ô lý do bắt buộc: nhiều dòng, đếm ký tự, lỗi "tối thiểu 5 ký tự" khi đã chạm mà chưa đạt. */
@Composable
internal fun NoteField(
    state: ReconDetailUiState,
    enabled: Boolean,
    focusRequester: FocusRequester,
    onChange: (String) -> Unit,
    onFocusLost: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hadFocus = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AppTextField(
            value = state.note,
            onValueChange = onChange,
            label = stringResource(R.string.recon_det_note_label),
            placeholder = stringResource(R.string.recon_det_note_hint),
            error = if (state.showNoteError) stringResource(R.string.recon_det_err_note_short) else null,
            enabled = enabled,
            singleLine = false,
            minLines = 3,
            maxLength = NOTE_MAX_LENGTH,
            imeAction = androidx.compose.ui.text.input.ImeAction.Done,
            modifier = Modifier
                .focusRequester(focusRequester)
                .onFocusChanged {
                    if (hadFocus.value && !it.hasFocus) onFocusLost()
                    hadFocus.value = it.hasFocus
                }
        )
        Text(
            text = stringResource(R.string.recon_det_note_counter, state.noteLength),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.End)
        )
    }
}

/** Đang gửi hoặc kiểm tra: vòng xoay nhỏ ở khối lỗi mạng. */
@Composable
internal fun RecheckButton(rechecking: Boolean, onClick: () -> Unit) {
    if (rechecking) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.recon_det_recheck), style = MaterialTheme.typography.bodyMedium)
        }
    } else {
        ReconPrimaryAction(text = stringResource(R.string.recon_det_recheck), onClick = onClick)
    }
}
