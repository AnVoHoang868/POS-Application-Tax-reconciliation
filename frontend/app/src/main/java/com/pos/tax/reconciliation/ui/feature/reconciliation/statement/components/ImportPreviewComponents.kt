package com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.reconciliation.BalanceCheck
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview
import com.pos.tax.reconciliation.domain.model.reconciliation.InvalidStatementRow
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementFileRules
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementFormat
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.BankAccountOption
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.ImportLabels
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.StatementImportUiEvent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.StatementImportUiState
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

private const val MAX_INLINE_INVALID_ROWS = 5

/**
 * Thẻ "Sẽ ghi vào tài khoản" luôn ở đầu màn xem trước (spec M10 mục 10: hiển thị tên tài khoản đã chọn).
 * Chỉ có tên, ngân hàng, 4 số cuối và tên tệp trên máy; không có số tài khoản đầy đủ.
 */
@Composable
fun TargetAccountCard(
    account: BankAccountOption?,
    state: StatementImportUiState,
    preview: ImportPreview?,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppSurfaceCard(modifier = modifier, tone = MaterialTheme.colorScheme.primaryContainer) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.recon_prev_target_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = account?.name.orEmpty(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                account?.maskedLine()?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                state.file?.let { file ->
                    val format = stringResource(
                        if (file.format == StatementFormat.XLSX) R.string.recon_imp_format_xlsx else R.string.recon_imp_format_csv
                    )
                    Text(
                        text = stringResource(
                            R.string.recon_prev_file_line,
                            file.displayName,
                            stringResource(R.string.recon_imp_file_meta, format, StatementFileRules.formatSize(file.sizeBytes))
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val from = StatementFileRules.formatIsoDate(preview?.dateFromIso)
                val to = StatementFileRules.formatIsoDate(preview?.dateToIso)
                if (from != null && to != null) {
                    Text(
                        text = stringResource(R.string.recon_prev_range, from, to),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            TextButton(onClick = onEdit, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.recon_prev_edit_account))
            }
        }
    }
}

/** Lưới số liệu 2x3, mỗi ô có nhãn chữ. Không có "kết quả khớp dự kiến": pha này backend chưa đánh giá khớp. */
@Composable
fun PreviewStatsGrid(preview: ImportPreview, modifier: Modifier = Modifier) {
    val invalidCount = preview.invalidRows.size
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCell(stringResource(R.string.recon_prev_stat_total), preview.totalRows, Modifier.weight(1f))
            StatCell(
                stringResource(R.string.recon_prev_stat_credit), preview.creditRows, Modifier.weight(1f),
                valueColor = MaterialTheme.colorScheme.tertiary
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCell(stringResource(R.string.recon_prev_stat_debit), preview.debitRows, Modifier.weight(1f))
            StatCell(stringResource(R.string.recon_prev_stat_new), preview.newRows, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCell(stringResource(R.string.recon_prev_stat_duplicate), preview.duplicateRows, Modifier.weight(1f))
            StatCell(
                stringResource(R.string.recon_prev_stat_invalid), invalidCount, Modifier.weight(1f),
                tone = if (invalidCount > 0) MaterialTheme.colorScheme.errorContainer else null,
                valueColor = if (invalidCount > 0) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun StatCell(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
    tone: Color? = null,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    AppSurfaceCard(modifier = modifier, tone = tone) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (tone != null) valueColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = ImportLabels.formatCount(value),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = valueColor
            )
        }
    }
}

/**
 * Kết quả kiểm chuỗi số dư (thiết kế M10 mục 3.6). PASSED: nhãn xanh. SKIPPED hoặc giá trị lạ: cảnh báo vàng và ô tích
 * bắt buộc "Tôi đã kiểm tra tệp". Lỗi lệch số dư (422) là khối chặn riêng, không đi qua thẻ này.
 */
@Composable
fun BalanceCheckCard(
    preview: ImportPreview,
    confirmed: Boolean,
    onConfirmChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    AppSurfaceCard(modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (preview.balanceCheck == BalanceCheck.PASSED) {
                AppStatusChip(
                    text = stringResource(R.string.recon_prev_balance_passed),
                    tone = ChipTone.Success,
                    icon = Icons.Default.CheckCircle
                )
                val opening = preview.openingBalance
                val end = preview.statementEndBalance
                if (opening != null && end != null) {
                    Text(
                        text = stringResource(
                            R.string.recon_prev_balance_range, MoneyInput.format(opening), MoneyInput.format(end)
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                AppStatusChip(
                    text = stringResource(R.string.recon_prev_balance_skipped_label),
                    tone = ChipTone.Warning,
                    icon = Icons.Default.Warning
                )
                Text(
                    text = stringResource(R.string.recon_prev_balance_skipped),
                    style = MaterialTheme.typography.bodyMedium
                )
                ConfirmCheckRow(
                    checked = confirmed,
                    text = stringResource(R.string.recon_prev_balance_skipped_check),
                    onCheckedChange = onConfirmChange,
                    enabled = enabled
                )
            }
        }
    }
}

/** Cảnh báo riêng của máy chủ chưa có thẻ nào khác nói tới (ví dụ tệp không có số tài khoản). */
@Composable
fun PreviewWarnings(warnings: List<String>, modifier: Modifier = Modifier) {
    val messages = warnings.mapNotNull { ImportLabels.warningRes(it) }.distinct()
    if (messages.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        messages.forEach { res ->
            AppSurfaceCard(tone = SemanticWarning.copy(alpha = 0.18f)) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = SemanticWarning,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(res),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * Danh sách dòng lỗi: tối đa 5 hàng "Dòng 42 · Ngày không hợp lệ", "Xem tất cả (N)" mở bảng đáy và ô tích bắt buộc.
 * Chỉ số dòng và lý do (mã cố định đã dịch); không có nội dung ô.
 */
@Composable
fun InvalidRowsCard(
    rows: List<InvalidStatementRow>,
    confirmed: Boolean,
    onConfirmChange: (Boolean) -> Unit,
    onShowAll: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    AppSurfaceCard(modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AppStatusChip(
                text = stringResource(R.string.recon_prev_invalid_title, rows.size),
                tone = ChipTone.Error,
                icon = Icons.Default.Warning
            )
            rows.take(MAX_INLINE_INVALID_ROWS).forEach { row -> InvalidRowText(row) }
            if (rows.size > MAX_INLINE_INVALID_ROWS) {
                TextButton(onClick = onShowAll, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.recon_prev_invalid_all, rows.size))
                }
            }
            ConfirmCheckRow(
                checked = confirmed,
                text = stringResource(R.string.recon_prev_invalid_check, rows.size),
                onCheckedChange = onConfirmChange,
                enabled = enabled
            )
        }
    }
}

@Composable
private fun InvalidRowText(row: InvalidStatementRow) {
    Text(
        text = stringResource(
            R.string.recon_prev_invalid_row, row.row, stringResource(ImportLabels.invalidReasonRes(row.reason))
        ),
        style = MaterialTheme.typography.bodyMedium
    )
}

/** Bảng đáy cuộn được liệt kê mọi dòng lỗi (tối đa 5.000 nên dùng LazyColumn). */
@Composable
fun InvalidRowsSheet(rows: List<InvalidStatementRow>, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.recon_prev_invalid_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            LazyColumn(Modifier.heightIn(max = 520.dp)) {
                items(rows) { row ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        InvalidRowText(row)
                    }
                }
            }
        }
    }
}

/** Thẻ thông tin trung tính (tệp đã nhập trước đó, tệp không có giao dịch): không phải lỗi. */
@Composable
fun PreviewInfoCard(text: String, modifier: Modifier = Modifier) {
    AppSurfaceCard(modifier = modifier) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Text(text = text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        }
    }
}
