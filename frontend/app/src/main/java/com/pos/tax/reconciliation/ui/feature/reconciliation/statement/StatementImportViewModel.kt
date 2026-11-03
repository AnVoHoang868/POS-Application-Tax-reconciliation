package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview
import com.pos.tax.reconciliation.domain.model.reconciliation.PendingStatementShare
import com.pos.tax.reconciliation.domain.model.reconciliation.PreviewImportParams
import com.pos.tax.reconciliation.domain.model.reconciliation.StageResult
import com.pos.tax.reconciliation.domain.model.reconciliation.StagedStatementFile
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementFormat
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.CommitStatementImportUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ConsumePendingStatementShareUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.DiscardPendingStatementShareUseCase
import com.pos.tax.reconciliation.domain.model.reconciliation.MappingRequiredInfo
import com.pos.tax.reconciliation.domain.model.reconciliation.SaveMappingParams
import com.pos.tax.reconciliation.domain.usecase.reconciliation.DiscardStatementFileUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetSavedStatementMappingUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.SaveStatementMappingUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ObservePendingStatementShareUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.PreviewStatementImportUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.StageStatementFileUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.StatementFileExistsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M10-S1 (pha 1): nhập sao kê tới màn xem trước (dry-run). Dùng chung cho bước 1 (chọn tài khoản và tệp) và bước xem
 * trước vì cùng nằm trong đồ thị con `recon_import_graph` (thiết kế M10 mục 1.4).
 *
 * - `import_batch_id` UUIDv7 sinh một lần khi chọn tệp hoặc đổi tài khoản, giữ trong SavedStateHandle, gửi lại cùng id khi
 *   thử lại (UI-02). Không sinh id mới khi xoay màn hình.
 * - Bản sao tạm của tệp chỉ nằm trong bộ nhớ riêng của ứng dụng; bị xóa khi bỏ tệp, đổi tệp, rời luồng ([onCleared]),
 *   đăng xuất hoặc khởi động lại ứng dụng.
 * - Không ghi tên tệp hay nội dung vào log. Tên tệp chỉ để hiển thị.
 * - Bước ghi (pha 2): `dry_run = false` với CÙNG `import_batch_id` và cùng tệp; thử lại sau khi mất mạng cũng cùng id (máy chủ
 *   trả kết quả cũ với `replayed = true` nếu đã ghi). Không bao giờ sinh id mới khi thử lại ghi.
 */
@HiltViewModel
class StatementImportViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val getAccounts: GetAccountsUseCase,
    private val previewImport: PreviewStatementImportUseCase,
    private val stageFile: StageStatementFileUseCase,
    private val fileExists: StatementFileExistsUseCase,
    private val discardFile: DiscardStatementFileUseCase,
    observePendingShare: ObservePendingStatementShareUseCase,
    private val consumePendingShare: ConsumePendingStatementShareUseCase,
    private val discardPendingShare: DiscardPendingStatementShareUseCase,
    private val commitImport: CommitStatementImportUseCase,
    private val getSavedMapping: GetSavedStatementMappingUseCase,
    private val saveStatementMapping: SaveStatementMappingUseCase
) : ViewModel() {

    private val pendingShare = observePendingShare()

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<StatementImportUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<StatementImportUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var previewJob: Job? = null
    private var commitJob: Job? = null
    private var accountsJob: Job? = null
    private var mappingJob: Job? = null
    private var prefillJob: Job? = null
    private var saveJob: Job? = null
    private var accountsRequested = false

    /** Chuỗi `mapping` đã lưu thành công ở lần chạy này: không gọi PUT lần nữa khi chọn lại đúng cấu hình đó. */
    private var lastSavedJson: String? = null

    /** Tài khoản cần chọn sẵn khi mở từ thẻ "Lần nhập gần nhất"; áp dụng khi danh sách tài khoản đã tải. */
    private var pendingPreselect: String? = null

    init {
        viewModelScope.launch {
            combine(
                permissionChecker.loaded,
                permissionChecker.permissions,
                permissionChecker.subscriptionReadOnly
            ) { loaded, perms, readOnly -> Triple(loaded, perms, readOnly) }
                .distinctUntilChanged()
                .collect { (loaded, perms, readOnly) ->
                    val canUse = Permissions.RECONCILIATION_MANAGE in perms
                    _uiState.update {
                        it.copy(
                            permissionsLoaded = loaded,
                            canUse = canUse,
                            canOpenAccounts = Permissions.ACCOUNT_MANAGE in perms,
                            isReadOnly = readOnly
                        )
                    }
                    if (loaded && canUse && !accountsRequested) {
                        accountsRequested = true
                        loadAccounts()
                    }
                    tryConsumeShare()
                }
        }
        viewModelScope.launch { pendingShare.collect { tryConsumeShare() } }
    }

    private fun initialState(): StatementImportUiState {
        val path = savedStateHandle.get<String>(KEY_FILE_PATH)
        val restoredFile = path?.let {
            StagedStatementFile(
                path = it,
                displayName = savedStateHandle.get<String>(KEY_FILE_NAME).orEmpty(),
                sizeBytes = savedStateHandle.get<Long>(KEY_FILE_SIZE) ?: 0L,
                format = runCatching { StatementFormat.valueOf(savedStateHandle.get<String>(KEY_FILE_FORMAT).orEmpty()) }
                    .getOrDefault(StatementFormat.CSV)
            )
        }
        val fileGone = restoredFile != null && !fileExists(restoredFile.path)
        if (fileGone) {
            clearPersistedFile()
            clearPersistedMapping()
        }
        return StatementImportUiState(
            permissionsLoaded = permissionChecker.loaded.value,
            canUse = permissionChecker.has(Permissions.RECONCILIATION_MANAGE),
            canOpenAccounts = permissionChecker.has(Permissions.ACCOUNT_MANAGE),
            isReadOnly = permissionChecker.subscriptionReadOnly.value,
            selectedAccountId = savedStateHandle.get<String>(KEY_ACCOUNT_ID),
            file = if (fileGone) null else restoredFile,
            // Tệp tạm bị hệ thống dọn (hoặc tiến trình khởi động lại): báo để chọn lại (thiết kế mục 3.5).
            fileFailure = if (fileGone) ImportFailure(ImportIssue.FILE_LOST) else null,
            // Đã ghi xong trước khi tiến trình bị thu hồi: vẫn hiện được màn kết quả (chỉ có số đếm).
            result = savedStateHandle.get<ImportResultSummary>(KEY_RESULT),
            // Cách chọn cột đang soạn và chuỗi `mapping` đang dùng: giữ qua xoay màn hình và thu hồi tiến trình.
            mapping = MappingStepState(
                draft = if (fileGone) null else savedStateHandle.get<MappingDraft>(KEY_MAPPING_DRAFT),
                activeJson = if (fileGone) null else savedStateHandle.get<String>(KEY_MAPPING_JSON)
            )
        )
    }

    fun onEvent(event: StatementImportUiEvent) {
        when (event) {
            StatementImportUiEvent.OnPickFileClicked -> {
                val s = _uiState.value
                if (s.canUse && !s.planUnsupported && s.isOnline && !s.isReadOnly && !s.stagingFile && !s.committing && s.result == null) {
                    emit(StatementImportUiEffect.LaunchFilePicker)
                }
            }
            is StatementImportUiEvent.OnFilePicked -> event.uri?.let(::onFilePicked)
            StatementImportUiEvent.OnRemoveFileClicked -> removeFile()
            StatementImportUiEvent.OnOpenAccountSheet -> {
                val s = _uiState.value
                if (s.canUse && s.accounts.isNotEmpty() && !s.previewLoading && !s.committing) _uiState.update { it.copy(accountSheetOpen = true) }
            }
            StatementImportUiEvent.OnDismissAccountSheet -> _uiState.update { it.copy(accountSheetOpen = false) }
            is StatementImportUiEvent.OnAccountSelected -> selectAccount(event.accountId)
            StatementImportUiEvent.OnRetryAccounts -> loadAccounts()
            StatementImportUiEvent.OnOpenAccountsClicked -> emit(StatementImportUiEffect.NavigateToAccounts)
            StatementImportUiEvent.OnPreviewClicked -> startPreview(navigate = true)
            StatementImportUiEvent.OnRetryPreview -> startPreview(navigate = false)
            StatementImportUiEvent.OnPreviewScreenOpened -> onPreviewScreenOpened()
            StatementImportUiEvent.OnCancelPreview -> cancelPreview()
            StatementImportUiEvent.OnBackToPickClicked ->
                if (!_uiState.value.committing) emit(StatementImportUiEffect.NavigateBackToPick)
            is StatementImportUiEvent.OnBalanceConfirmToggled -> _uiState.update {
                if (it.committing) it else it.copy(balanceConfirmed = event.checked)
            }
            is StatementImportUiEvent.OnInvalidConfirmToggled -> _uiState.update {
                if (it.committing) it else it.copy(invalidConfirmed = event.checked)
            }
            StatementImportUiEvent.OnShowAllInvalidRows -> _uiState.update { it.copy(invalidSheetOpen = true) }
            StatementImportUiEvent.OnDismissAllInvalidRows -> _uiState.update { it.copy(invalidSheetOpen = false) }
            StatementImportUiEvent.OnReplaceShareConfirmed -> {
                val share = _uiState.value.replacePrompt ?: return
                cancelPreviewJob()
                _uiState.update { it.copy(replacePrompt = null) }
                applyShare(share)
                emit(StatementImportUiEffect.NavigateBackToPick)
            }
            StatementImportUiEvent.OnReplaceShareDismissed -> {
                _uiState.value.replacePrompt?.file?.let { discardFile(it.path) }
                _uiState.update { it.copy(replacePrompt = null) }
            }
            is StatementImportUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            StatementImportUiEvent.OnLeaveFlowClicked -> emit(StatementImportUiEffect.ExitFlow)
            is StatementImportUiEvent.OnPreselectAccount -> preselectAccount(event.accountId)
            StatementImportUiEvent.OnCommitClicked -> {
                if (_uiState.value.canCommit) _uiState.update { it.copy(commitConfirmOpen = true) }
            }
            StatementImportUiEvent.OnCommitConfirmDismissed -> {
                // Đang gửi thì hộp không đóng được (Back bị bỏ qua).
                if (!_uiState.value.committing) _uiState.update { it.copy(commitConfirmOpen = false) }
            }
            StatementImportUiEvent.OnCommitConfirmed -> startCommit(requireFreshState = true)
            StatementImportUiEvent.OnRetryCommit -> startCommit(requireFreshState = false)
            StatementImportUiEvent.OnResultScreenOpened -> {
                // Không có kết quả để hiện (ví dụ mở lại sau khi tiến trình bị thu hồi mà không còn dữ liệu): về tổng quan.
                if (_uiState.value.result == null) emit(StatementImportUiEffect.ExitFlow)
            }
            StatementImportUiEvent.OnResultTodoClicked -> emit(StatementImportUiEffect.NavigateToTodo)
            else -> onMappingEvent(event)
        }
    }

    // ---------------------------------------------------------------- bước chọn cột (pha 3a)

    private fun onMappingEvent(event: StatementImportUiEvent) {
        when (event) {
            StatementImportUiEvent.OnMappingScreenOpened -> {
                val s = _uiState.value
                // Không còn bản nháp (tiến trình bị thu hồi): không có nhãn cột để chọn, quay về bước chọn tệp.
                if (s.mapping.draft == null && s.permissionsLoaded && !s.planUnsupported && !s.mapping.submitting) {
                    emit(StatementImportUiEffect.NavigateBackToPick)
                }
            }
            is StatementImportUiEvent.OnMappingSheetOpened ->
                if (_uiState.value.canEditMapping) updateMapping { it.copy(sheet = event.sheet) }
            StatementImportUiEvent.OnMappingSheetDismissed -> updateMapping { it.copy(sheet = null) }
            is StatementImportUiEvent.OnMappingColumnSelected -> editDraft { it.withColumn(event.field, event.label) }
            is StatementImportUiEvent.OnMappingAmountModeSelected -> editDraft { it.withAmountMode(event.mode) }
            is StatementImportUiEvent.OnMappingDateFormatSelected -> editDraft { it.copy(dateFormat = event.format) }
            is StatementImportUiEvent.OnMappingThousandSelected -> editDraft { it.copy(thousandSeparator = event.separator) }
            is StatementImportUiEvent.OnMappingSaveToggled -> editDraft { it.copy(saveForAccount = event.checked) }
            StatementImportUiEvent.OnMappingNextClicked -> submitMapping()
            StatementImportUiEvent.OnMappingCancelSubmit -> {
                mappingJob?.cancel()
                mappingJob = null
                updateMapping { it.copy(submitting = false) }
            }
            StatementImportUiEvent.OnMappingReselectClicked -> {
                val s = _uiState.value
                if (s.mapping.draft != null && !s.committing && !s.previewLoading && s.result == null) {
                    updateMapping { it.copy(failure = null, sheet = null) }
                    emit(StatementImportUiEffect.NavigateToMapping)
                }
            }
            StatementImportUiEvent.OnRetrySaveMapping -> {
                val s = _uiState.value
                val json = s.mapping.activeJson
                val account = s.selectedAccount
                if (s.canRetrySaveMapping && json != null && account != null) saveMapping(account.id, json)
            }
            else -> Unit
        }
    }

    private fun updateMapping(transform: (MappingStepState) -> MappingStepState) {
        _uiState.update { it.copy(mapping = transform(it.mapping)) }
    }

    /** Sửa bản nháp: chỉ khi được phép sửa. Xóa lỗi cũ (nó nói về lần gửi trước) và lưu bản nháp để xoay màn hình không mất. */
    private fun editDraft(transform: (MappingDraft) -> MappingDraft) {
        val s = _uiState.value
        val draft = s.mapping.draft ?: return
        if (!s.canEditMapping) return
        val next = transform(draft)
        updateMapping { it.copy(draft = next, failure = null, sheet = null) }
        persistMapping()
    }

    /**
     * 422 IMPORT_MAPPING_REQUIRED: mở bước chọn cột với nhãn cột máy chủ trả. Giữ lựa chọn cũ khi nhãn không đổi (mapping sai
     * thì quay lại đúng chỗ đã chọn kèm lỗi, người dùng sửa; không tự gửi lại nên không có vòng lặp).
     */
    private fun openMappingStep(error: AppError, accountId: String) {
        val info = MappingRequiredInfo.fromDetails((error as? AppError.Api)?.details)
        val before = _uiState.value.mapping
        val sentMapping = before.activeJson != null || before.submitting
        val kept = before.draft?.takeIf { it.headers == info.headers }
        val draft = kept ?: MappingDraft.initial(info)
        _uiState.update {
            it.copy(
                previewLoading = false,
                committing = false,
                commitConfirmOpen = false,
                preview = null,
                previewFailure = null,
                balanceConfirmed = false,
                invalidConfirmed = false,
                mapping = it.mapping.copy(
                    draft = draft,
                    prefillLoading = kept == null && info.headers.isNotEmpty(),
                    submitting = false,
                    failure = if (sentMapping) ImportFailure(ImportIssue.MAPPING_REQUIRED) else null,
                    sheet = null,
                    activeJson = null,
                    saveStatus = MappingSaveStatus.IDLE,
                    saveFailure = null
                )
            )
        }
        persistMapping()
        emit(StatementImportUiEffect.NavigateToMapping)
        if (kept == null && info.headers.isNotEmpty()) startPrefill(accountId)
    }

    /** Gợi ý từ cấu hình đã lưu của tài khoản (GET). Lỗi hay không có thì bỏ qua: không chặn việc chọn cột. */
    private fun startPrefill(accountId: String) {
        prefillJob?.cancel()
        prefillJob = viewModelScope.launch {
            val result = getSavedMapping(accountId)
            if (result is AppResult.Success) {
                val saved = result.data
                if (saved != null) {
                    _uiState.update { s ->
                        val draft = s.mapping.draft ?: return@update s
                        s.copy(mapping = s.mapping.copy(draft = draft.withSaved(saved)))
                    }
                }
            }
            updateMapping { it.copy(prefillLoading = false) }
            persistMapping()
        }
    }

    private fun submitMapping() {
        if (mappingJob?.isActive == true) return
        val s = _uiState.value
        if (!s.canSubmitMapping) return
        val json = s.mapping.draft?.toJson() ?: return
        val account = s.selectedAccount ?: return
        val file = s.file ?: return
        if (!fileExists(file.path)) {
            dropFile()
            _uiState.update { it.copy(fileFailure = ImportFailure(ImportIssue.FILE_LOST)) }
            emit(StatementImportUiEffect.NavigateBackToPick)
            return
        }
        updateMapping { it.copy(submitting = true, failure = null, sheet = null) }
        mappingJob = viewModelScope.launch { runMappingPreview(account, file, json, allowDuplicateRetry = true) }
    }

    /** Gửi lại xem trước (dry_run = true) với `mapping`, cùng tệp và cùng `import_batch_id`. */
    private suspend fun runMappingPreview(
        account: BankAccountOption,
        file: StagedStatementFile,
        json: String,
        allowDuplicateRetry: Boolean
    ) {
        when (val result = previewImport(PreviewImportParams(account.id, currentBatchId(), file, json))) {
            is AppResult.Success ->
                if (result.data.isWriteResult) {
                    updateMapping { it.copy(submitting = false) }
                    completeWrite(result.data)
                } else {
                    val saveWanted = _uiState.value.mapping.draft?.saveForAccount == true
                    val alreadySaved = saveWanted && lastSavedJson == json
                    _uiState.update {
                        it.copy(
                            previewLoading = false,
                            preview = result.data,
                            previewFailure = null,
                            balanceConfirmed = false,
                            invalidConfirmed = false,
                            mapping = it.mapping.copy(
                                submitting = false, failure = null, activeJson = json,
                                saveStatus = if (alreadySaved) MappingSaveStatus.SAVED else MappingSaveStatus.IDLE,
                                saveFailure = null
                            )
                        )
                    }
                    persistMapping()
                    emit(StatementImportUiEffect.NavigateToPreview)
                    // Lưu cấu hình CHỈ SAU KHI xem trước thành công (thiết kế mục 3.2), để không lưu cách chọn sai.
                    if (saveWanted && !alreadySaved) saveMapping(account.id, json)
                }
            is AppResult.Failure -> handleMappingFailure(result.error, account, file, json, allowDuplicateRetry)
            AppResult.Loading -> Unit
        }
    }

    private suspend fun handleMappingFailure(
        error: AppError,
        account: BankAccountOption,
        file: StagedStatementFile,
        json: String,
        allowDuplicateRetry: Boolean
    ) {
        val failure = ImportErrorMapper.map(error)
        when (failure.issue) {
            // Lỗi của chính bước chọn cột: ở lại màn này, hiện khối lỗi ở đầu, người dùng sửa rồi bấm lại.
            ImportIssue.MAPPING_REQUIRED, ImportIssue.FILE_INVALID, ImportIssue.INVALID_MAPPING ->
                updateMapping { it.copy(submitting = false, failure = failure) }
            ImportIssue.NETWORK, ImportIssue.GENERIC, ImportIssue.RATE_LIMITED, ImportIssue.IN_PROGRESS,
            ImportIssue.QUEUE_FULL, ImportIssue.STORE_BUSY, ImportIssue.LOCK_CONFLICT, ImportIssue.TIMEOUT,
            ImportIssue.STATE_CONFLICT ->
                updateMapping { it.copy(submitting = false, failure = failure) }
            ImportIssue.DUPLICATE_REQUEST ->
                if (allowDuplicateRetry) {
                    newBatchId()
                    emit(StatementImportUiEffect.ShowMessage(R.string.recon_err_duplicate_request))
                    runMappingPreview(account, file, json, allowDuplicateRetry = false)
                } else {
                    updateMapping { it.copy(submitting = false, failure = ImportFailure(ImportIssue.GENERIC)) }
                }
            // Lỗi dứt khoát khác (gói, quyền, hết hạn, tài khoản, tệp quá lớn): xử lý như xem trước thường.
            else -> {
                updateMapping { it.copy(submitting = false) }
                handleImportFailure(error, account.id, file, allowDuplicateRetry = false, isCommit = false)
            }
        }
    }

    /**
     * PUT import-mapping. Lỗi không chặn việc xem trước hay ghi đã làm được: chỉ đặt [MappingSaveStatus.FAILED] để hiện
     * thông báo riêng kèm "Thử lại". Thuê bao hết hạn thì cập nhật biểu ngữ chỉ đọc.
     */
    private fun saveMapping(accountId: String, json: String) {
        saveJob?.cancel()
        updateMapping { it.copy(saveStatus = MappingSaveStatus.SAVING, saveFailure = null) }
        saveJob = viewModelScope.launch {
            when (val result = saveStatementMapping(SaveMappingParams(accountId, json))) {
                is AppResult.Success -> {
                    lastSavedJson = json
                    updateMapping { it.copy(saveStatus = MappingSaveStatus.SAVED, saveFailure = null) }
                }
                is AppResult.Failure -> {
                    val failure = ImportErrorMapper.map(result.error)
                    if (failure.issue == ImportIssue.SUBSCRIPTION_READ_ONLY) {
                        permissionChecker.setSubscriptionReadOnly(true)
                        _uiState.update { it.copy(isReadOnly = true) }
                    }
                    updateMapping { it.copy(saveStatus = MappingSaveStatus.FAILED, saveFailure = failure) }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun persistMapping() {
        val m = _uiState.value.mapping
        if (m.draft == null) savedStateHandle.remove<MappingDraft>(KEY_MAPPING_DRAFT) else savedStateHandle[KEY_MAPPING_DRAFT] = m.draft
        if (m.activeJson == null) savedStateHandle.remove<String>(KEY_MAPPING_JSON) else savedStateHandle[KEY_MAPPING_JSON] = m.activeJson
    }

    private fun clearPersistedMapping() {
        savedStateHandle.remove<MappingDraft>(KEY_MAPPING_DRAFT)
        savedStateHandle.remove<String>(KEY_MAPPING_JSON)
    }

    /** Đổi tài khoản hoặc tệp: cách chọn cột gắn với nhãn cột của tệp cũ nên bỏ hết, kể cả lệnh đang chạy. */
    private fun resetMapping() {
        mappingJob?.cancel()
        prefillJob?.cancel()
        saveJob?.cancel()
        mappingJob = null
        prefillJob = null
        saveJob = null
        lastSavedJson = null
        clearPersistedMapping()
        _uiState.update { it.copy(mapping = MappingStepState()) }
    }

    // ---------------------------------------------------------------- tài khoản

    private fun loadAccounts() {
        accountsJob?.cancel()
        _uiState.update { it.copy(accountsLoad = AccountsLoad.LOADING) }
        accountsJob = viewModelScope.launch {
            when (val result = getAccounts(AccountType.BANK, AccountStatus.ACTIVE)) {
                is AppResult.Success -> {
                    val options = result.data
                        .filter { it.accountType == AccountType.BANK && it.status == AccountStatus.ACTIVE }
                        .map { it.toOption() }
                    val before = _uiState.value.selectedAccountId
                    val kept = before?.takeIf { id -> options.any { it.id == id } }
                    val selected = kept ?: options.singleOrNull()?.id
                    _uiState.update { it.copy(accountsLoad = AccountsLoad.READY, accounts = options, selectedAccountId = selected) }
                    if (selected != before) onSelectionChanged()
                    persistSelection()
                    pendingPreselect?.let { preselectAccount(it) }
                }
                is AppResult.Failure -> {
                    val issue = ImportErrorMapper.map(result.error).issue
                    if (issue == ImportIssue.ENTITLEMENT_REQUIRED) markPlanUnsupported()
                    else _uiState.update { it.copy(accountsLoad = AccountsLoad.ERROR) }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun selectAccount(accountId: String) {
        val s = _uiState.value
        _uiState.update { it.copy(accountSheetOpen = false) }
        if (s.previewLoading || s.committing || s.result != null) return
        if (s.accounts.none { it.id == accountId } || accountId == s.selectedAccountId) return
        _uiState.update { it.copy(selectedAccountId = accountId) }
        onSelectionChanged()
        persistSelection()
    }

    /**
     * Chọn sẵn tài khoản khi mở từ thẻ "Lần nhập gần nhất". Chỉ áp dụng một lần cho mỗi tài khoản (nhớ trong
     * SavedStateHandle) để xoay màn hình không ghi đè lựa chọn sau đó của người dùng.
     */
    private fun preselectAccount(accountId: String) {
        if (savedStateHandle.get<String>(KEY_PRESELECT_DONE) == accountId) {
            pendingPreselect = null
            return
        }
        val s = _uiState.value
        if (s.accountsLoad != AccountsLoad.READY) {
            pendingPreselect = accountId
            return
        }
        pendingPreselect = null
        savedStateHandle[KEY_PRESELECT_DONE] = accountId
        selectAccount(accountId)
    }

    /** Đổi tài khoản hoặc tệp: bỏ kết quả xem trước và sinh `import_batch_id` mới (thiết kế mục 3.1). */
    private fun onSelectionChanged() {
        resetMapping()
        _uiState.update {
            it.copy(
                preview = null,
                previewFailure = null,
                balanceConfirmed = false,
                invalidConfirmed = false,
                invalidSheetOpen = false,
                commitConfirmOpen = false,
                commitFailure = null,
                fileFailure = it.fileFailure?.takeIf { f -> f.issue != ImportIssue.ACCOUNT_NOT_BANK && f.issue != ImportIssue.ACCOUNT_UNAVAILABLE }
            )
        }
        newBatchId()
    }

    // ---------------------------------------------------------------- tệp

    private fun onFilePicked(uri: String) {
        val s = _uiState.value
        if (s.stagingFile || s.committing || s.result != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(stagingFile = true, fileFailure = null) }
            when (val result = stageFile(uri)) {
                is StageResult.Staged -> replaceFile(result.file)
                is StageResult.Rejected -> {
                    dropFile()
                    _uiState.update {
                        it.copy(fileFailure = ImportFailure(ImportErrorMapper.fromFileCheck(result.error)))
                    }
                }
            }
            _uiState.update { it.copy(stagingFile = false) }
        }
    }

    private fun removeFile() {
        val s = _uiState.value
        if (s.previewLoading || s.committing || s.result != null) return
        dropFile()
        _uiState.update { it.copy(fileFailure = null) }
    }

    /** Xóa bản sao tạm hiện tại và mọi kết quả phụ thuộc vào nó. */
    private fun dropFile() {
        _uiState.value.file?.let { discardFile(it.path) }
        clearPersistedFile()
        _uiState.update { it.copy(file = null) }
        onSelectionChanged()
    }

    private fun replaceFile(file: StagedStatementFile) {
        val old = _uiState.value.file
        if (old != null && old.path != file.path) discardFile(old.path)
        _uiState.update { it.copy(file = file, fileFailure = null) }
        savedStateHandle[KEY_FILE_PATH] = file.path
        savedStateHandle[KEY_FILE_NAME] = file.displayName
        savedStateHandle[KEY_FILE_SIZE] = file.sizeBytes
        savedStateHandle[KEY_FILE_FORMAT] = file.format.name
        onSelectionChanged()
        // onSelectionChanged xóa lỗi tệp cũ; giữ file mới.
    }

    private fun clearPersistedFile() {
        savedStateHandle.remove<String>(KEY_FILE_PATH)
        savedStateHandle.remove<String>(KEY_FILE_NAME)
        savedStateHandle.remove<Long>(KEY_FILE_SIZE)
        savedStateHandle.remove<String>(KEY_FILE_FORMAT)
    }

    private fun persistSelection() {
        val id = _uiState.value.selectedAccountId
        if (id == null) savedStateHandle.remove<String>(KEY_ACCOUNT_ID) else savedStateHandle[KEY_ACCOUNT_ID] = id
    }

    // ---------------------------------------------------------------- tệp chia sẻ từ ứng dụng khác

    /**
     * Nhận tệp đang chờ ở hộp chờ khi đã có quyền. Không có quyền thì để NavGraph hủy; gói không hỗ trợ thì hủy ngay.
     * Bước xem trước đang mở thì hỏi trước khi thay (thiết kế mục 3.4).
     */
    private fun tryConsumeShare() {
        val s = _uiState.value
        if (pendingShare.value == null || !s.permissionsLoaded || !s.canUse) return
        // Đang ghi hoặc đã ghi xong: để tệp mới chờ, luồng nhập tiếp theo sẽ nhận (không xen vào lần ghi).
        if (s.committing || s.result != null) return
        if (s.planUnsupported) {
            discardPendingShare()
            return
        }
        val share = consumePendingShare() ?: return
        if (s.preview != null || s.previewLoading) {
            _uiState.update { it.copy(replacePrompt = share) }
        } else {
            applyShare(share)
        }
    }

    private fun applyShare(share: PendingStatementShare) {
        if (share.multipleFiles) emit(StatementImportUiEffect.ShowMessage(R.string.recon_imp_multi_file))
        val file = share.file
        if (file != null) {
            replaceFile(file)
        } else {
            dropFile()
            val issue = share.error?.let(ImportErrorMapper::fromFileCheck) ?: ImportIssue.FILE_UNREADABLE
            _uiState.update { it.copy(fileFailure = ImportFailure(issue)) }
        }
    }

    // ---------------------------------------------------------------- xem trước

    private fun startPreview(navigate: Boolean) {
        if (previewJob?.isActive == true) return
        val s = _uiState.value
        if (!s.canPreview) return
        val account = s.selectedAccount ?: return
        val file = s.file ?: return
        if (!fileExists(file.path)) {
            dropFile()
            _uiState.update { it.copy(fileFailure = ImportFailure(ImportIssue.FILE_LOST)) }
            return
        }
        _uiState.update {
            it.copy(
                previewLoading = true,
                previewFailure = null,
                fileFailure = null,
                preview = null,
                balanceConfirmed = false,
                invalidConfirmed = false
            )
        }
        if (navigate) emit(StatementImportUiEffect.NavigateToPreview)
        previewJob = viewModelScope.launch { runPreview(account.id, file, allowDuplicateRetry = true) }
    }

    private suspend fun runPreview(accountId: String, file: StagedStatementFile, allowDuplicateRetry: Boolean) {
        val mappingJson = _uiState.value.mapping.activeJson
        when (val result = previewImport(PreviewImportParams(accountId, currentBatchId(), file, mappingJson))) {
            is AppResult.Success ->
                if (result.data.isWriteResult) {
                    // `import_batch_id` này đã ghi rồi: máy chủ trả kết quả cũ (replayed = true) cả khi gửi xem trước
                    // (spec 14.1 mục 20). Hiện thẳng màn kết quả thay vì một bản xem trước sai.
                    _uiState.update { it.copy(previewLoading = false) }
                    completeWrite(result.data)
                } else {
                    _uiState.update { it.copy(previewLoading = false, preview = result.data, previewFailure = null) }
                }
            is AppResult.Failure -> handleImportFailure(result.error, accountId, file, allowDuplicateRetry, isCommit = false)
            AppResult.Loading -> Unit
        }
    }

    // ---------------------------------------------------------------- ghi và đối soát

    /**
     * Gửi `dry_run = false` với cùng `import_batch_id` và cùng tệp đã xem trước. Bỏ qua khi đang gửi (không chỉ khóa nút).
     * [requireFreshState] true cho lần bấm xác nhận trong hộp (phải đủ điều kiện ghi); false cho "Thử lại" sau lỗi ghi.
     * Không bao giờ sinh `import_batch_id` mới ở đây: gửi lại cùng id là cách an toàn khi chưa rõ đã ghi chưa.
     */
    private fun startCommit(requireFreshState: Boolean) {
        if (commitJob?.isActive == true) return
        val s = _uiState.value
        val allowed = if (requireFreshState) s.canCommit && s.commitConfirmOpen else s.canRetryCommit
        if (!allowed) return
        val account = s.selectedAccount ?: return
        val file = s.file ?: return
        if (!fileExists(file.path)) {
            dropFile()
            _uiState.update { it.copy(fileFailure = ImportFailure(ImportIssue.FILE_LOST), commitConfirmOpen = false) }
            emit(StatementImportUiEffect.NavigateBackToPick)
            return
        }
        _uiState.update { it.copy(committing = true, commitFailure = null) }
        commitJob = viewModelScope.launch {
            // Ghi gửi CÙNG chuỗi `mapping` đã dùng khi xem trước (máy chủ băm chuỗi này để nhận ra gửi lại).
            val mappingJson = _uiState.value.mapping.activeJson
            when (val result = commitImport(PreviewImportParams(account.id, currentBatchId(), file, mappingJson))) {
                is AppResult.Success -> completeWrite(result.data)
                is AppResult.Failure -> handleImportFailure(result.error, account.id, file, allowDuplicateRetry = true, isCommit = true)
                AppResult.Loading -> Unit
            }
        }
    }

    /** Đã ghi xong (hoặc nhận kết quả cũ): xóa bản sao tệp, lưu số đếm kết quả và sang màn kết quả. */
    private fun completeWrite(data: ImportPreview) {
        val s = _uiState.value
        val summary = ImportResultSummary.from(data, s.selectedAccount)
        s.file?.let { discardFile(it.path) }
        clearPersistedFile()
        savedStateHandle[KEY_RESULT] = summary
        _uiState.update {
            it.copy(
                committing = false,
                commitConfirmOpen = false,
                commitFailure = null,
                result = summary,
                preview = null,
                file = null
            )
        }
        emit(StatementImportUiEffect.NavigateToResult)
    }

    /**
     * Lỗi của xem trước ([isCommit] = false) hoặc của lần ghi ([isCommit] = true). Lỗi dứt khoát (sai tài khoản, sai số dư,
     * tệp hỏng, mất quyền, gói) xử lý như nhau. Lỗi tạm thời khi ghi (mất mạng, đang có lần nhập khác, hàng đợi đầy,
     * lỗi chung) giữ nguyên bản xem trước và cho thử lại cùng `import_batch_id`.
     */
    private suspend fun handleImportFailure(
        error: AppError,
        accountId: String,
        file: StagedStatementFile,
        allowDuplicateRetry: Boolean,
        isCommit: Boolean
    ) {
        val failure = ImportErrorMapper.map(error)
        _uiState.update { it.copy(committing = false, commitConfirmOpen = false) }
        when (failure.issue) {
            ImportIssue.ENTITLEMENT_REQUIRED -> {
                dropFile()
                markPlanUnsupported()
            }
            ImportIssue.PERMISSION_DENIED -> {
                // Thông báo và làm mới quyền do xử lý toàn cục; ở đây chỉ dọn tệp và rời luồng.
                dropFile()
                _uiState.update { it.copy(previewLoading = false) }
                emit(StatementImportUiEffect.ExitFlow)
            }
            ImportIssue.SUBSCRIPTION_READ_ONLY -> {
                permissionChecker.setSubscriptionReadOnly(true)
                _uiState.update { it.copy(previewLoading = false, isReadOnly = true) }
                // Xem trước: về bước chọn tệp. Ghi: giữ nguyên bản xem trước và dữ liệu, nút ghi mờ theo biểu ngữ.
                if (!isCommit) emit(StatementImportUiEffect.NavigateBackToPick)
            }
            ImportIssue.DUPLICATE_REQUEST -> {
                // Cùng import_batch_id nhưng khác nội dung: sinh id mới và chạy lại xem trước (thiết kế mục 3.8).
                // Khi ghi, người dùng phải xem lại bản xem trước mới rồi xác nhận lại (không ghi ngầm bằng id mới).
                if (allowDuplicateRetry) {
                    newBatchId()
                    emit(StatementImportUiEffect.ShowMessage(R.string.recon_err_duplicate_request))
                    if (isCommit) {
                        _uiState.update {
                            it.copy(
                                previewLoading = true, preview = null, previewFailure = null, commitFailure = null,
                                balanceConfirmed = false, invalidConfirmed = false
                            )
                        }
                        previewJob = viewModelScope.launch { runPreview(accountId, file, allowDuplicateRetry = false) }
                    } else {
                        runPreview(accountId, file, allowDuplicateRetry = false)
                    }
                } else {
                    _uiState.update { it.copy(previewLoading = false, previewFailure = ImportFailure(ImportIssue.GENERIC)) }
                }
            }
            ImportIssue.ACCOUNT_NOT_BANK, ImportIssue.ACCOUNT_UNAVAILABLE -> {
                onSelectionChanged()
                _uiState.update { it.copy(previewLoading = false, selectedAccountId = null, fileFailure = failure) }
                persistSelection()
                loadAccounts()
                emit(StatementImportUiEffect.NavigateBackToPick)
            }
            // Máy chủ cần người dùng chọn cột: mở bước chọn cột (kèm nhãn cột). Không tự gửi lại, nên không có vòng lặp.
            ImportIssue.MAPPING_REQUIRED -> openMappingStep(error, accountId)
            ImportIssue.FILE_INVALID, ImportIssue.FILE_TOO_LARGE -> {
                if (isCommit) onSelectionChanged()
                _uiState.update { it.copy(previewLoading = false, fileFailure = failure) }
                emit(StatementImportUiEffect.NavigateBackToPick)
            }
            // Lỗi tạm thời khi ghi: giữ bản xem trước, cho thử lại cùng import_batch_id và cùng tệp.
            ImportIssue.IN_PROGRESS, ImportIssue.NETWORK, ImportIssue.GENERIC, ImportIssue.RATE_LIMITED,
            ImportIssue.QUEUE_FULL, ImportIssue.STORE_BUSY, ImportIssue.LOCK_CONFLICT, ImportIssue.TIMEOUT,
            ImportIssue.STATE_CONFLICT ->
                _uiState.update {
                    if (isCommit) it.copy(previewLoading = false, commitFailure = failure)
                    else it.copy(previewLoading = false, previewFailure = failure)
                }
            // 401: ErrorHandler toàn cục kết thúc phiên và về đăng nhập; M10 không hiện lỗi riêng, chỉ nhả trạng thái đang gửi.
            ImportIssue.SESSION_ENDED -> _uiState.update { it.copy(previewLoading = false, committing = false) }
            else -> _uiState.update { it.copy(previewLoading = false, previewFailure = failure) }
        }
    }

    /**
     * Mở màn xem trước mà chưa có kết quả (ví dụ tiến trình bị thu hồi rồi khôi phục): chạy lại nếu đủ dữ liệu,
     * không thì về bước chọn tệp.
     */
    private fun onPreviewScreenOpened() {
        val s = _uiState.value
        if (s.preview != null || s.previewLoading || s.previewFailure != null || s.planUnsupported) return
        if (s.result != null || s.committing) return
        if (s.file != null && s.selectedAccount != null && s.canPreview) startPreview(navigate = false)
        else if (s.permissionsLoaded && s.accountsLoad != AccountsLoad.LOADING) emit(StatementImportUiEffect.NavigateBackToPick)
    }

    private fun cancelPreview() {
        cancelPreviewJob()
        emit(StatementImportUiEffect.NavigateBackToPick)
    }

    private fun cancelPreviewJob() {
        previewJob?.cancel()
        previewJob = null
        _uiState.update { it.copy(previewLoading = false) }
    }

    private fun markPlanUnsupported() {
        discardPendingShare()
        _uiState.update { it.copy(planUnsupported = true, previewLoading = false, accountsLoad = AccountsLoad.READY) }
    }

    // ---------------------------------------------------------------- khác

    /** UUIDv7 sinh một lần khi chọn tệp hoặc đổi tài khoản; giữ qua xoay màn hình và thu hồi tiến trình. */
    private fun currentBatchId(): String = savedStateHandle.get<String>(KEY_BATCH_ID) ?: newBatchId()

    private fun newBatchId(): String = UuidV7.generate().also { savedStateHandle[KEY_BATCH_ID] = it }

    private fun emit(effect: StatementImportUiEffect) {
        _uiEffect.trySend(effect)
    }

    private fun Account.toOption() = BankAccountOption(
        id = id,
        name = name,
        bankName = bankName?.takeIf { it.isNotBlank() },
        last4 = accountNumber?.trim()?.takeIf { it.length >= 4 }?.takeLast(4)
    )

    /** Rời luồng (đồ thị con ra khỏi back stack): xóa bản sao tạm của tệp (thiết kế mục 3.5). */
    override fun onCleared() {
        _uiState.value.file?.let { discardFile(it.path) }
        _uiState.value.replacePrompt?.file?.let { discardFile(it.path) }
        super.onCleared()
    }

    private companion object {
        const val KEY_ACCOUNT_ID = "recon_import_account_id"
        const val KEY_FILE_PATH = "recon_import_file_path"
        const val KEY_FILE_NAME = "recon_import_file_name"
        const val KEY_FILE_SIZE = "recon_import_file_size"
        const val KEY_FILE_FORMAT = "recon_import_file_format"
        const val KEY_BATCH_ID = "recon_import_batch_id"
        const val KEY_RESULT = "recon_import_result"
        const val KEY_MAPPING_DRAFT = "recon_import_mapping_draft"
        const val KEY_MAPPING_JSON = "recon_import_mapping_json"
        const val KEY_PRESELECT_DONE = "recon_import_preselect_done"
    }
}
