package com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.RetryButton
import com.pos.tax.reconciliation.ui.common.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.FileProblem
import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.StatementImportUiState
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import java.util.Locale

@Composable
fun StepTitle(textRes: Int) {
    Text(stringResource(textRes), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
}

/** Bank accounts to import into: spinner, retry on error, a hint when there is none, otherwise radio rows. */
@Composable
fun AccountPicker(
    state: StatementImportUiState,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = modifier.fillMaxWidth().testTag("recon_import_accounts")) {
        StepTitle(R.string.m10_rec_import_step_account)
        when {
            state.accountsLoading -> Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.padding(PosSpacing.xs))
                Text(stringResource(R.string.m10_rec_import_accounts_loading), style = MaterialTheme.typography.bodyMedium)
            }
            state.accountsError -> Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Text(stringResource(R.string.m10_rec_import_accounts_error), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                RetryButton(stringResource(R.string.m10_rec_retry), onRetry)
            }
            state.accounts.isEmpty() -> Text(
                stringResource(R.string.m10_rec_import_accounts_empty),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("recon_import_accounts_empty")
            )
            else -> state.accounts.forEach { account -> AccountRow(account, account.id == state.accountId, enabled, onSelect) }
        }
    }
}

@Composable
private fun AccountRow(account: Account, selected: Boolean, enabled: Boolean, onSelect: (String) -> Unit) {
    // The bank name is enough to tell accounts apart; the account number is never shown here.
    SheetOptionRow(
        text = account.name,
        selected = selected,
        onClick = { onSelect(account.id) },
        supporting = account.bankName,
        enabled = enabled,
        modifier = Modifier.testTag("recon_import_account_${account.id}")
    )
}

/** File chooser button, the chosen file (name and size) and the problem with it, if any. */
@Composable
fun FilePicker(state: StatementImportUiState, enabled: Boolean, onPick: () -> Unit, modifier: Modifier = Modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = modifier.fillMaxWidth().testTag("recon_import_file")) {
        StepTitle(R.string.m10_rec_import_step_file)
        AppOutlinedButton(
            text = stringResource(if (state.fileName == null) R.string.m10_rec_import_pick_file else R.string.m10_rec_import_change_file),
            onClick = onPick,
            enabled = enabled,
            leadingIcon = Icons.Default.AttachFile,
            modifier = Modifier.testTag("recon_import_pick_file")
        )
        Text(stringResource(R.string.m10_rec_import_file_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.fileName?.let {
            Text(
                stringResource(R.string.m10_rec_import_file_info, it, formatFileSize(state.fileSize)),
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold
            )
        }
        state.fileProblem?.let {
            Text(stringResource(problemRes(it)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("recon_import_file_problem"))
        }
    }
}

private fun problemRes(problem: FileProblem): Int = when (problem) {
    FileProblem.TooLarge -> R.string.m10_rec_import_file_too_large
    FileProblem.BadType -> R.string.m10_rec_import_file_bad_type
    FileProblem.Unreadable -> R.string.m10_rec_import_file_unreadable
}

/** "1.5 MB", "320 KB" or "800 B". */
fun formatFileSize(bytes: Long): String = when {
    bytes >= MB -> String.format(Locale.US, "%.1f MB", bytes / MB.toDouble())
    bytes >= KB -> String.format(Locale.US, "%d KB", bytes / KB)
    else -> "$bytes B"
}

private const val KB = 1024L
private const val MB = 1024L * 1024L
