package com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.reconciliation.ColumnMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportRequest
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportSummary
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconErrorCode
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementLimits
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetImportMappingUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ImportStatementUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.SaveImportMappingUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M10 statement import: pick bank account and file, set columns, preview (dry run), write. The file bytes stay in
 * memory only (never saved to disk, never logged). The batch id lives in [SavedStateHandle] so a recreated screen
 * keeps sending the same id; it changes whenever the request content changes after a write was attempted.
 */
@HiltViewModel
class StatementImportViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val getAccounts: GetAccountsUseCase,
    private val getMapping: GetImportMappingUseCase,
    private val saveMapping: SaveImportMappingUseCase,
    private val importStatement: ImportStatementUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatementImportUiState(batchId = savedState.get<String>(KEY_BATCH) ?: newBatchId()))
    val uiState: StateFlow<StatementImportUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<StatementImportUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var fileBytes: ByteArray? = null

    /** Set synchronously before a request starts. */
    private var sending = false

    /** A write request was sent in this session; changing the content then needs a new batch id. */
    private var commitAttempted = false

    init {
        viewModelScope.launch {
            permissionChecker.subscriptionReadOnly.collect { ro -> _uiState.update { it.copy(isReadOnly = ro) } }
        }
    }

    fun onEvent(event: StatementImportUiEvent) {
        when (event) {
            StatementImportUiEvent.OnOpen -> open()
            is StatementImportUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            StatementImportUiEvent.OnRetryAccounts -> loadAccounts()
            is StatementImportUiEvent.OnAccountSelected -> selectAccount(event.accountId)
            is StatementImportUiEvent.OnFilePicked -> pickFile(event)
            is StatementImportUiEvent.OnFieldChanged -> edit { it.copy(draft = it.draft.with(event.field, event.value)) }
            is StatementImportUiEvent.OnModeChanged -> edit { it.copy(draft = it.draft.copy(mode = event.mode)) }
            is StatementImportUiEvent.OnRememberChanged -> _uiState.update { it.copy(rememberMapping = event.remember) }
            StatementImportUiEvent.OnPreview -> run(dryRun = true)
            StatementImportUiEvent.OnCommit -> run(dryRun = false)
            StatementImportUiEvent.OnStartOver -> open()
        }
    }

    private fun newBatchId(): String = UuidV7.generate().also { savedState[KEY_BATCH] = it }

    /** A clean session: new batch id, nothing picked yet. */
    private fun open() {
        fileBytes = null
        sending = false
        commitAttempted = false
        _uiState.update { StatementImportUiState(isOnline = it.isOnline, isReadOnly = it.isReadOnly, batchId = newBatchId()) }
        loadAccounts()
    }

    /** An edit of account, file or columns: the old preview no longer matches, and a sent write must not be re-sent. */
    private fun edit(change: (StatementImportUiState) -> StatementImportUiState) {
        if (sending) return
        if (commitAttempted && _uiState.value.result == null) {
            commitAttempted = false
            _uiState.update { it.copy(batchId = newBatchId()) }
        }
        _uiState.update { change(it).copy(preview = null, error = null, mappingSaveFailed = false) }
    }

    private fun loadAccounts() {
        _uiState.update { it.copy(accountsLoading = true, accountsError = false) }
        viewModelScope.launch {
            when (val result = getAccounts(AccountType.BANK, AccountStatus.ACTIVE)) {
                is AppResult.Success -> {
                    val banks = result.data.filter { it.accountType == AccountType.BANK && it.status == AccountStatus.ACTIVE }
                    _uiState.update { it.copy(accountsLoading = false, accounts = banks) }
                    // A single bank account needs no choice.
                    if (banks.size == 1 && _uiState.value.accountId == null) selectAccount(banks.first().id)
                }
                is AppResult.Failure -> _uiState.update { it.copy(accountsLoading = false, accountsError = true) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun selectAccount(accountId: String) {
        if (sending) return
        edit { it.copy(accountId = accountId, mappingLoading = true, mappingFromSaved = false) }
        viewModelScope.launch {
            val result = getMapping(accountId)
            // The user may have chosen another account meanwhile.
            if (_uiState.value.accountId != accountId) return@launch
            _uiState.update { s ->
                val saved = (result as? AppResult.Success)?.data
                if (saved != null) s.copy(mappingLoading = false, mappingFromSaved = true, draft = MappingDraft.from(saved))
                else s.copy(mappingLoading = false)
            }
        }
    }

    private fun pickFile(event: StatementImportUiEvent.OnFilePicked) {
        if (sending) return
        val problem = when {
            !MappingValidator.isStatementFileName(event.name) -> FileProblem.BadType
            event.size > StatementLimits.MAX_FILE_BYTES -> FileProblem.TooLarge
            event.bytes == null -> FileProblem.Unreadable
            else -> null
        }
        fileBytes = if (problem == null) event.bytes else null
        // A new file is a new request: never reuse the id of a write that may already have been applied.
        if (commitAttempted) _uiState.update { it.copy(batchId = newBatchId()) }
        commitAttempted = false
        edit { it.copy(fileName = event.name, fileSize = event.size, fileProblem = problem) }
    }

    private fun run(dryRun: Boolean) {
        val s = _uiState.value
        if (sending || !(if (dryRun) s.canPreview else s.canCommit)) return
        // The form is checked on tap, so the required-field errors appear only now.
        if (!s.validation.valid) {
            _uiState.update { it.copy(showErrors = true) }
            return
        }
        val bytes = fileBytes
        val mapping = s.validation.mapping
        val accountId = s.accountId
        if (bytes == null || mapping == null || accountId == null || s.fileName == null) return
        sending = true
        if (!dryRun) commitAttempted = true
        _uiState.update { it.copy(working = if (dryRun) ImportStep.Preview else ImportStep.Commit, error = null, showErrors = true) }
        viewModelScope.launch {
            try {
                val request = ImportRequest(s.fileName, bytes, s.batchId, accountId, mapping, dryRun)
                when (val result = importStatement(request)) {
                    is AppResult.Success ->
                        if (dryRun) _uiState.update { it.copy(preview = result.data) } else onWritten(accountId, mapping, result.data)
                    is AppResult.Failure -> _uiState.update { it.copy(error = result.error.toImportError()) }
                    AppResult.Loading -> Unit
                }
            } finally {
                sending = false
                _uiState.update { it.copy(working = null) }
            }
        }
    }

    private suspend fun onWritten(
        accountId: String,
        mapping: ColumnMapping,
        summary: ImportSummary
    ) {
        _uiState.update { it.copy(result = summary, preview = null) }
        _uiEffect.send(StatementImportUiEffect.Imported)
        if (_uiState.value.rememberMapping && saveMapping(accountId, mapping) is AppResult.Failure) {
            _uiState.update { it.copy(mappingSaveFailed = true) }
        }
    }

    private fun AppError.toImportError(): ImportError {
        val code = (this as? AppError.Api)?.code
        return when {
            code == ReconErrorCode.FILE_TOO_LARGE -> ImportError.FileTooLarge
            code == ReconErrorCode.FILE_INVALID -> ImportError.FileInvalid
            code == ReconErrorCode.MAPPING_REQUIRED -> ImportError.MappingRequired
            code == ReconErrorCode.ACCOUNT_NOT_BANK -> ImportError.NotBankAccount
            code == ReconErrorCode.VALIDATION_FAILED -> ImportError.Invalid
            this is AppError.Network && isTimeout -> ImportError.Timeout
            this is AppError.Network -> ImportError.Network
            else -> ImportError.Generic
        }
    }

    private companion object {
        const val KEY_BATCH = "recon_import_batch_id"
    }
}
