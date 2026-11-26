package com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppStatusBanners
import com.pos.tax.reconciliation.ui.common.SwitchRow
import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.components.AccountPicker
import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.components.FilePicker
import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.components.ImportSummaryCard
import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.components.MappingForm
import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.components.StepTitle
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import kotlinx.coroutines.launch

/** MIME types offered by the file picker: Excel (.xlsx, .xls) and CSV. Some devices report CSV as octet-stream. */
private val STATEMENT_MIME_TYPES = arrayOf(
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-excel",
    "text/csv",
    "text/comma-separated-values",
    "application/csv",
    "application/octet-stream"
)

/**
 * M10 statement import as a full-screen dialog (opened from the reconciliation tab). [onImported] is called once the
 * write succeeded so the tab behind reloads; the dialog stays open to show the result.
 */
@Composable
fun StatementImportDialog(
    isOnline: Boolean,
    onClose: () -> Unit,
    onImported: () -> Unit,
    viewModel: StatementImportViewModel = hiltViewModel(key = "recon_import")
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val file = StatementFileReader.read(context, uri)
            viewModel.onEvent(StatementImportUiEvent.OnFilePicked(file.name, file.size, file.bytes))
        }
    }

    // A rotation recreates this composable but must not reset the session (picked file, columns): open once per show.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened) {
            opened = true
            viewModel.onEvent(StatementImportUiEvent.OnOpen)
        }
    }
    LaunchedEffect(isOnline) { viewModel.onEvent(StatementImportUiEvent.OnConnectivityChanged(isOnline)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                StatementImportUiEffect.Imported -> onImported()
            }
        }
    }

    Dialog(
        onDismissRequest = { if (uiState.working == null) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)
    ) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            StatementImportContent(
                uiState = uiState,
                onEvent = viewModel::onEvent,
                onClose = onClose,
                onPickFile = { picker.launch(STATEMENT_MIME_TYPES) }
            )
        }
    }
}

@Composable
fun StatementImportContent(
    uiState: StatementImportUiState,
    onEvent: (StatementImportUiEvent) -> Unit,
    onClose: () -> Unit,
    onPickFile: () -> Unit
) {
    Column(Modifier.fillMaxSize().testTag("recon_import_screen")) {
        TopRow(onClose, closeEnabled = uiState.working == null)
        AppStatusBanners(
            isReadOnly = uiState.isReadOnly,
            isOnline = uiState.isOnline,
            readOnlyText = stringResource(R.string.m10_rec_banner_read_only),
            offlineText = stringResource(R.string.m10_rec_banner_offline)
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.l),
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(PosSpacing.l)
        ) {
            val editable = uiState.isIdle && uiState.canWrite
            AccountPicker(uiState, editable, onSelect = { onEvent(StatementImportUiEvent.OnAccountSelected(it)) }, onRetry = { onEvent(StatementImportUiEvent.OnRetryAccounts) })
            FilePicker(uiState, editable, onPickFile)
            ColumnsSection(uiState, editable, onEvent)
            uiState.preview?.let { ImportSummaryCard(it, written = false) }
            uiState.result?.let { ImportSummaryCard(it, written = true) }
            if (uiState.result != null) {
                Text(stringResource(R.string.m10_rec_import_done_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (uiState.mappingSaveFailed) {
                Text(stringResource(R.string.m10_rec_import_saved_mapping_failed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("recon_mapping_save_failed"))
            }
            uiState.error?.let {
                Text(stringResource(importErrorRes(it)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("recon_import_error"))
            }
        }
        BottomAction(uiState, onEvent)
    }
}

@Composable
private fun TopRow(onClose: () -> Unit, closeEnabled: Boolean) {
    val closeLabel = stringResource(R.string.m10_rec_import_close)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = PosSpacing.xs)) {
        IconButton(onClick = onClose, enabled = closeEnabled, modifier = Modifier.padding(PosSpacing.xs).semantics { contentDescription = closeLabel }.testTag("recon_import_close")) {
            Icon(Icons.Default.Close, contentDescription = null)
        }
        Text(stringResource(R.string.m10_rec_import_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
    }
}

/** Step 3: mapping form while a file is chosen, plus the loading hint and the remember switch. */
@Composable
private fun ColumnsSection(uiState: StatementImportUiState, editable: Boolean, onEvent: (StatementImportUiEvent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
        StepTitle(R.string.m10_rec_import_step_columns)
        when {
            uiState.mappingLoading -> Text(stringResource(R.string.m10_rec_import_mapping_loading), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            uiState.mappingFromSaved -> Text(stringResource(R.string.m10_rec_import_mapping_saved), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("recon_mapping_saved"))
        }
        MappingForm(
            draft = uiState.draft,
            validation = uiState.validation,
            showErrors = uiState.showErrors,
            enabled = editable,
            onFieldChange = { f, v -> onEvent(StatementImportUiEvent.OnFieldChanged(f, v)) },
            onModeChange = { onEvent(StatementImportUiEvent.OnModeChanged(it)) }
        )
        SwitchRow(
            title = stringResource(R.string.m10_rec_import_remember),
            supporting = stringResource(R.string.m10_rec_import_remember_hint),
            checked = uiState.rememberMapping,
            onCheckedChange = { onEvent(StatementImportUiEvent.OnRememberChanged(it)) },
            leadingIcon = Icons.Default.Save,
            enabled = uiState.result == null,
            modifier = Modifier.testTag("recon_remember_switch")
        )
    }
}

/** One primary action that follows the flow: Preview, then Write, then Import another file. */
@Composable
private fun BottomAction(uiState: StatementImportUiState, onEvent: (StatementImportUiEvent) -> Unit) {
    AppBottomActionBar {
        Box(Modifier.padding(horizontal = PosSpacing.l, vertical = PosSpacing.m)) {
            when {
                uiState.result != null -> AppPrimaryButton(
                    stringResource(R.string.m10_rec_import_start_over), { onEvent(StatementImportUiEvent.OnStartOver) },
                    modifier = Modifier.testTag("recon_import_start_over")
                )
                uiState.preview != null -> AppPrimaryButton(
                    stringResource(R.string.m10_rec_import_commit), { onEvent(StatementImportUiEvent.OnCommit) },
                    enabled = uiState.canCommit, loading = uiState.working == ImportStep.Commit, legibleDisabled = true,
                    modifier = Modifier.testTag("recon_import_commit")
                )
                else -> AppPrimaryButton(
                    stringResource(R.string.m10_rec_import_preview), { onEvent(StatementImportUiEvent.OnPreview) },
                    enabled = uiState.canPreview, loading = uiState.working == ImportStep.Preview, legibleDisabled = true,
                    modifier = Modifier.testTag("recon_import_preview_button")
                )
            }
        }
    }
}

private fun importErrorRes(error: ImportError): Int = when (error) {
    ImportError.FileTooLarge -> R.string.m10_rec_import_error_too_large
    ImportError.FileInvalid -> R.string.m10_rec_import_error_file_invalid
    ImportError.MappingRequired -> R.string.m10_rec_import_error_mapping_required
    ImportError.NotBankAccount -> R.string.m10_rec_import_error_not_bank
    ImportError.Invalid -> R.string.m10_rec_import_error_invalid
    ImportError.Network -> R.string.m10_rec_import_error_network
    ImportError.Timeout -> R.string.m10_rec_import_error_timeout
    ImportError.Generic -> R.string.m10_rec_import_error_generic
}
