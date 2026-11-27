package com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport

import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportSummary

enum class FileProblem { TooLarge, BadType, Unreadable }

/** Why a preview or a write failed (by server `error.code`). */
enum class ImportError { FileTooLarge, FileInvalid, MappingRequired, NotBankAccount, Invalid, Network, Timeout, Generic }

enum class ImportStep { Preview, Commit }

/**
 * Statement import screen. One import session has one [batchId] (UUIDv7); preview and write share it, so sending the
 * write again after a lost answer returns the first result instead of writing twice.
 */
data class StatementImportUiState(
    val isOnline: Boolean = true,
    val isReadOnly: Boolean = false,
    val accounts: List<Account> = emptyList(),
    val accountsLoading: Boolean = false,
    val accountsError: Boolean = false,
    val accountId: String? = null,
    val fileName: String? = null,
    val fileSize: Long = 0,
    val fileProblem: FileProblem? = null,
    val draft: MappingDraft = MappingDraft(),
    val mappingLoading: Boolean = false,
    /** The form was filled from a saved mapping (shown as a hint). */
    val mappingFromSaved: Boolean = false,
    /** Required-field errors only show after the first attempt to preview. */
    val showErrors: Boolean = false,
    val rememberMapping: Boolean = true,
    val batchId: String = "",
    val working: ImportStep? = null,
    val preview: ImportSummary? = null,
    val result: ImportSummary? = null,
    val error: ImportError? = null,
    /** The write worked but saving the column setup failed (a light notice, the result stays valid). */
    val mappingSaveFailed: Boolean = false
) {
    val validation: MappingValidation get() = MappingValidator.validate(draft)
    val hasFile: Boolean get() = fileName != null && fileProblem == null
    val canWrite: Boolean get() = isOnline && !isReadOnly
    val isIdle: Boolean get() = working == null && result == null

    val canPreview: Boolean
        get() = canWrite && isIdle && accountId != null && hasFile && !mappingLoading

    /** Writing needs a fresh preview with something new to write. */
    val canCommit: Boolean get() = canWrite && isIdle && preview != null && preview.newRows > 0 && accountId != null
}

sealed interface StatementImportUiEvent {
    data object OnOpen : StatementImportUiEvent
    data class OnConnectivityChanged(val online: Boolean) : StatementImportUiEvent
    data object OnRetryAccounts : StatementImportUiEvent
    data class OnAccountSelected(val accountId: String) : StatementImportUiEvent

    /** The reader already checked the size; [bytes] is null when the file is too large or could not be read. */
    data class OnFilePicked(val name: String, val size: Long, val bytes: ByteArray?) : StatementImportUiEvent
    data class OnFieldChanged(val field: MappingField, val value: String) : StatementImportUiEvent
    data class OnModeChanged(val mode: MoneyMode) : StatementImportUiEvent
    data class OnRememberChanged(val remember: Boolean) : StatementImportUiEvent
    data object OnPreview : StatementImportUiEvent
    data object OnCommit : StatementImportUiEvent

    /** "Nhập tệp khác" after a result: a clean session with a new batch id. */
    data object OnStartOver : StatementImportUiEvent
}

sealed interface StatementImportUiEffect {
    /** The write succeeded: the lists and the summary behind the screen must reload. */
    data object Imported : StatementImportUiEffect
}
