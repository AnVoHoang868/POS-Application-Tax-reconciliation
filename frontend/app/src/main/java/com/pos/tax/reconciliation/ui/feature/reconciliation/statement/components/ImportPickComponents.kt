package com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.AccountLabelFormat
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.StagedStatementFile
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementFileRules
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementFormat
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookSheet
import com.pos.tax.reconciliation.ui.feature.cashbook.components.ChoiceField
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.AccountsLoad
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.BankAccountOption
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.ImportFailure
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.ImportLabels
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.StatementImportUiEvent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.badRowsText
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.StatementImportUiState

/**
 * Dòng phụ dưới tên tài khoản: "MB Bank · ******6631" hoặc "******6631" (chỉ 4 số cuối, không bao giờ hiện số đầy đủ).
 * Không lặp lại tên tài khoản vì tên đã hiện ở dòng trên.
 */
@Composable
fun BankAccountOption.maskedLine(): String? = AccountLabelFormat.secondary(
    name = name,
    bankName = bankName,
    last4 = last4,
    bankTemplate = LocalContext.current.getString(R.string.recon_common_account_masked),
    last4Template = LocalContext.current.getString(R.string.recon_common_account_last4)
)

/** Ô chọn tài khoản BANK cùng các trạng thái tải, lỗi, rỗng (thiết kế M10 mục 3.1). */
@Composable
fun AccountSection(
    state: StatementImportUiState,
    onEvent: (StatementImportUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = state.selectedAccount
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            state.accountsLoad == AccountsLoad.ERROR -> ReconErrorBlock(
                message = stringResource(R.string.recon_imp_account_load_error)
            ) {
                ReconOutlinedAction(
                    text = stringResource(R.string.recon_common_retry),
                    onClick = { onEvent(StatementImportUiEvent.OnRetryAccounts) }
                )
            }
            state.accountsLoad == AccountsLoad.READY && state.accounts.isEmpty() -> NoBankAccountCard(state, onEvent)
            else -> ChoiceField(
                label = stringResource(R.string.recon_imp_account_label),
                value = selected?.name,
                placeholder = stringResource(
                    if (state.accountsLoad == AccountsLoad.LOADING) R.string.recon_imp_account_loading
                    else R.string.recon_imp_account_placeholder
                ),
                helper = selected?.maskedLine(),
                enabled = state.accountsLoad == AccountsLoad.READY && !state.previewLoading,
                onClick = { onEvent(StatementImportUiEvent.OnOpenAccountSheet) }
            )
        }
    }
    if (state.accountSheetOpen) {
        CashbookSheet(
            title = stringResource(R.string.recon_imp_account_sheet_title),
            onDismiss = { onEvent(StatementImportUiEvent.OnDismissAccountSheet) }
        ) {
            state.accounts.forEach { option ->
                SheetOptionRow(
                    text = option.name,
                    supporting = option.maskedLine(),
                    selected = option.id == state.selectedAccountId,
                    onClick = { onEvent(StatementImportUiEvent.OnAccountSelected(option.id)) }
                )
            }
        }
    }
}

@Composable
private fun NoBankAccountCard(state: StatementImportUiState, onEvent: (StatementImportUiEvent) -> Unit) {
    AppSurfaceCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.AccountBalance,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = stringResource(R.string.recon_imp_no_bank_account),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
            }
            if (state.canOpenAccounts) {
                ReconOutlinedAction(
                    text = stringResource(R.string.recon_common_open_accounts),
                    onClick = { onEvent(StatementImportUiEvent.OnOpenAccountsClicked) }
                )
            }
        }
    }
}

/** Khối chọn tệp: nút chọn khi chưa có tệp, thẻ tệp khi đã có, dòng lỗi tệp bên dưới (thiết kế M10 mục 3.1, 3.5). */
@Composable
fun FileSection(
    state: StatementImportUiState,
    onEvent: (StatementImportUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val file = state.file
    // Khối chọn tệp mờ khi chưa có tài khoản BANK nào, thuê bao chỉ đọc hoặc mất mạng.
    val canPick = state.canUse && state.isOnline && !state.isReadOnly && !state.stagingFile &&
        !(state.accountsLoad == AccountsLoad.READY && state.accounts.isEmpty())
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (file == null) {
            OutlinedButton(
                onClick = { onEvent(StatementImportUiEvent.OnPickFileClicked) },
                enabled = canPick,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            ) {
                if (state.stagingFile) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(22.dp))
                }
                Text(
                    text = stringResource(R.string.recon_imp_pick_file),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 10.dp)
                )
            }
        } else {
            FileCard(file = file, enabled = canPick && !state.previewLoading, onEvent = onEvent)
        }
        state.fileFailure?.let { FileFailureLine(it) }
    }
}

@Composable
private fun FileCard(file: StagedStatementFile, enabled: Boolean, onEvent: (StatementImportUiEvent) -> Unit) {
    val format = stringResource(
        if (file.format == StatementFormat.XLSX) R.string.recon_imp_format_xlsx else R.string.recon_imp_format_csv
    )
    val removeLabel = stringResource(R.string.recon_imp_remove_file)
    AppSurfaceCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)
        ) {
            Icon(
                Icons.Default.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(
                        R.string.recon_imp_file_meta, format, StatementFileRules.formatSize(file.sizeBytes)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(
                onClick = { onEvent(StatementImportUiEvent.OnPickFileClicked) },
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.recon_imp_change_file)) }
            IconButton(
                onClick = { onEvent(StatementImportUiEvent.OnRemoveFileClicked) },
                enabled = enabled,
                modifier = Modifier.size(48.dp).semantics { contentDescription = removeLabel }
            ) { Icon(Icons.Default.Close, contentDescription = null) }
        }
    }
}

/** Lỗi tệp ngay dưới khối chọn tệp (biểu tượng và chữ, màu lỗi). */
@Composable
private fun FileFailureLine(failure: ImportFailure) {
    val res = ImportLabels.pickIssueRes(failure) ?: return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
        Icon(
            Icons.Default.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = stringResource(res).let { head ->
                val rows = failure.badRowsText()
                if (rows.isEmpty()) head else head + "\n" + rows
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f)
        )
    }
}
