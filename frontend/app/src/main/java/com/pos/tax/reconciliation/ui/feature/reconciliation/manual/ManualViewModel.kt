package com.pos.tax.reconciliation.ui.feature.reconciliation.manual

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnParams
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnType
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.CreateManualBankTransactionUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconDetailUseCase
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.AccountsLoad
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.BankAccountOption
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M10-S5 nhập tay một giao dịch ngân hàng (m10-spec 5.9, 7.6.2; UC-M10-03).
 *
 * Chống lặp (BR-M10-30, UI-02): `id` UUIDv7 sinh MỘT lần khi mở màn, giữ trong SavedStateHandle; gửi lại sau lỗi mạng dùng
 * ĐÚNG cùng id và cùng payload (máy chủ trả bản đã ghi với `replayed = true`). Sau lần gửi KHÔNG RÕ KẾT QUẢ các ô bị khóa
 * và id được giữ. Sau lần bị từ chối RÕ RÀNG (4xx), đổi nội dung là một yêu cầu khác nên cần id mới. Không có hàng đợi,
 * không tự gửi lại. Không ghi tên, nội dung hay tài khoản đối tác vào log; số tài khoản đối tác chỉ nằm trong ô nhập và
 * payload đang gửi, không vào SavedStateHandle và bị xóa ngay khi gửi xong.
 */
@HiltViewModel
class ManualViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getAccounts: GetAccountsUseCase,
    private val createTransaction: CreateManualBankTransactionUseCase,
    private val getDetail: GetReconDetailUseCase
) : ViewModel() {

    private val restored: ManualDraft? = savedStateHandle.get<ManualDraft>(KEY_DRAFT)

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<ManualUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ManualUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    /** UUIDv7 sinh một lần khi mở màn hình, giữ qua xoay màn hình, thu hồi tiến trình và gửi lại. */
    private val requestId: String
        get() = savedStateHandle.get<String>(KEY_REQUEST_ID)
            ?: UuidV7.generate().also { savedStateHandle[KEY_REQUEST_ID] = it }

    /** Payload của lần gửi gần nhất; khác null nghĩa là đã từng gửi với [requestId] hiện tại. */
    private var lastParams: ManualTxnParams? = restored?.lastPayload?.let { p ->
        ManualTxnParams(
            id = requestId,
            accountId = p.accountId,
            transactionTimeIso = p.timeIso,
            amount = p.amount,
            type = if (p.type == ManualTxnType.DEBIT.code) ManualTxnType.DEBIT else ManualTxnType.CREDIT,
            description = p.description,
            sourceTransactionId = p.sourceId,
            counterpartyName = p.counterpartyName,
            counterpartyAccount = null
        )
    }

    /** Đã có lần gửi không rõ kết quả: đổi nội dung vẫn giữ id (ô bị khóa nên thực tế không đổi). */
    private var uncertain: Boolean = restored?.let { it.uncertain || it.inFlight || it.inputsLocked } == true

    private var finished = false
    private var accountsRequested = false

    init {
        requestId // sinh sớm để id đã nằm trong SavedStateHandle ngay từ khi mở màn
        viewModelScope.launch {
            combine(
                permissionChecker.loaded,
                permissionChecker.permissions,
                permissionChecker.subscriptionReadOnly
            ) { loaded, perms, readOnly -> Triple(loaded, perms, readOnly) }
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
                }
        }
        viewModelScope.launch { _uiState.collect { persistDraft() } }
    }

    private fun initialState(): ManualUiState {
        val base = ManualUiState(
            permissionsLoaded = permissionChecker.loaded.value,
            canUse = permissionChecker.has(Permissions.RECONCILIATION_MANAGE),
            canOpenAccounts = permissionChecker.has(Permissions.ACCOUNT_MANAGE),
            isReadOnly = permissionChecker.subscriptionReadOnly.value,
            nowMillis = clock.nowMillis()
        )
        val d = restored ?: return base
        val locked = d.inputsLocked || d.inFlight
        return base.copy(
            type = if (d.type == ManualTxnType.DEBIT.code) ManualTxnType.DEBIT else ManualTxnType.CREDIT,
            amountInput = d.amountInput,
            selectedAccountId = d.accountId,
            timeMillis = d.timeMillis,
            description = d.description,
            sourceId = d.sourceId,
            counterpartyName = d.counterpartyName,
            inputsLocked = locked,
            formIssue = if (locked) ManualIssue.UNKNOWN_OUTCOME else null
        )
    }

    private fun persistDraft() {
        if (finished || _uiState.value.result != null) return
        val s = _uiState.value
        savedStateHandle[KEY_DRAFT] = ManualDraft(
            type = s.type.code,
            amountInput = s.amountInput,
            accountId = s.selectedAccountId,
            timeMillis = s.timeMillis,
            description = s.description,
            sourceId = s.sourceId,
            counterpartyName = s.counterpartyName,
            inputsLocked = s.inputsLocked,
            inFlight = s.isSubmitting,
            uncertain = uncertain,
            lastPayload = lastParams?.let {
                ManualDraftPayload(
                    accountId = it.accountId,
                    timeIso = it.transactionTimeIso,
                    amount = it.amount,
                    type = it.type.code,
                    description = it.description,
                    sourceId = it.sourceTransactionId,
                    counterpartyName = it.counterpartyName
                )
            }
        )
    }

    fun onEvent(event: ManualUiEvent) {
        when (event) {
            is ManualUiEvent.OnTypeSelected -> edit { it.copy(type = event.type, errors = it.errors - ManualField.DESCRIPTION) }
            is ManualUiEvent.OnAmountChanged -> edit {
                it.copy(amountInput = ManualTxnRules.sanitizeAmount(event.raw), errors = it.errors - ManualField.AMOUNT)
            }
            is ManualUiEvent.OnDescriptionChanged -> edit {
                it.copy(description = ManualTxnRules.sanitizeDescription(event.raw), errors = it.errors - ManualField.DESCRIPTION)
            }
            is ManualUiEvent.OnSourceIdChanged -> edit {
                it.copy(sourceId = ManualTxnRules.sanitizeSourceId(event.raw), errors = it.errors - ManualField.SOURCE_ID)
            }
            is ManualUiEvent.OnCounterpartyNameChanged -> edit {
                it.copy(
                    counterpartyName = ManualTxnRules.sanitizeCounterpartyName(event.raw),
                    errors = it.errors - ManualField.COUNTERPARTY_NAME
                )
            }
            is ManualUiEvent.OnCounterpartyAccountChanged -> edit {
                it.copy(
                    counterpartyAccount = ManualTxnRules.sanitizeCounterpartyAccount(event.raw),
                    errors = it.errors - ManualField.COUNTERPARTY_ACCOUNT
                )
            }
            ManualUiEvent.OnOpenAccountSheet ->
                if (!locked() && _uiState.value.accounts.isNotEmpty()) _uiState.update { it.copy(sheet = ManualSheet.ACCOUNT) }
            ManualUiEvent.OnDismissSheet -> _uiState.update { it.copy(sheet = null) }
            is ManualUiEvent.OnAccountSelected -> edit { state ->
                val picked = state.accounts.firstOrNull { it.id == event.accountId }
                state.copy(
                    selectedAccountId = picked?.id ?: state.selectedAccountId,
                    sheet = null,
                    errors = state.errors - ManualField.ACCOUNT
                )
            }
            ManualUiEvent.OnRetryAccounts -> loadAccounts()
            ManualUiEvent.OnOpenAccountsClicked -> send(ManualUiEffect.NavigateToAccounts)
            ManualUiEvent.OnOpenTimePicker ->
                if (!locked()) _uiState.update { it.copy(sheet = ManualSheet.DATE_TIME, nowMillis = clock.nowMillis()) }
            is ManualUiEvent.OnTimePicked -> pickTime(event.millis)
            ManualUiEvent.OnResetTime -> edit { it.copy(timeMillis = null, errors = it.errors - ManualField.TIME) }
            is ManualUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            else -> onFlowEvent(event)
        }
    }

    /** Sự kiện điều khiển luồng (gửi, hộp thoại, điều hướng), tách khỏi sự kiện nhập liệu. */
    private fun onFlowEvent(event: ManualUiEvent) {
        when (event) {
            ManualUiEvent.OnSubmitClicked -> if (_uiState.value.canSubmit) {
                _uiState.update { it.copy(showConfirm = true, formIssue = null, formRetryable = false, nowMillis = clock.nowMillis()) }
            }
            ManualUiEvent.OnConfirmDismiss -> if (!_uiState.value.isSubmitting) _uiState.update { it.copy(showConfirm = false) }
            ManualUiEvent.OnConfirmSubmit -> submit()
            ManualUiEvent.OnRetrySend -> retrySend()
            ManualUiEvent.OnBackPressed -> back()
            ManualUiEvent.OnDiscardConfirm -> {
                finished = true
                savedStateHandle.remove<ManualDraft>(KEY_DRAFT)
                send(ManualUiEffect.Close)
            }
            ManualUiEvent.OnDiscardDismiss -> _uiState.update { it.copy(showDiscard = false) }
            ManualUiEvent.OnResultResolve ->
                _uiState.value.result?.result?.reconciliation?.let { send(ManualUiEffect.NavigateToDetail(it.id)) }
            ManualUiEvent.OnResultAgain -> startNewEntry()
            ManualUiEvent.OnGoHubClicked -> send(ManualUiEffect.Close)
            else -> Unit
        }
    }

    private fun send(effect: ManualUiEffect) {
        viewModelScope.launch { _uiEffect.send(effect) }
    }

    private fun locked(): Boolean = _uiState.value.inputsLocked || _uiState.value.isSubmitting || _uiState.value.result != null

    /**
     * Mọi chỉnh sửa nội dung đi qua đây. Ô đang khóa (đang gửi, chờ quyết định sau lỗi chưa rõ kết quả, đã có kết quả)
     * bỏ qua. Sau một lần gửi bị TỪ CHỐI RÕ RÀNG, đổi nội dung là yêu cầu khác nên cần id mới.
     */
    private fun edit(transform: (ManualUiState) -> ManualUiState) {
        if (locked()) return
        if (lastParams != null && !uncertain) {
            savedStateHandle[KEY_REQUEST_ID] = UuidV7.generate()
            lastParams = null
        }
        _uiState.update { transform(it).copy(formIssue = null, formRetryable = false) }
    }

    private fun pickTime(millis: Long) {
        val now = clock.nowMillis()
        when (ManualTxnRules.checkTime(millis, now)) {
            TimeCheck.TOO_OLD -> _uiState.update { it.copy(errors = it.errors + (ManualField.TIME to R.string.recon_man_time_err_old)) }
            TimeCheck.FUTURE -> _uiState.update { it.copy(errors = it.errors + (ManualField.TIME to R.string.recon_man_time_err_future)) }
            TimeCheck.OK -> edit { it.copy(timeMillis = millis, nowMillis = now, sheet = null, errors = it.errors - ManualField.TIME) }
        }
    }

    // ---------------------------------------------------------------- tài khoản

    private fun loadAccounts() {
        _uiState.update { it.copy(accountsLoad = AccountsLoad.LOADING) }
        viewModelScope.launch {
            when (val result = getAccounts(AccountType.BANK, AccountStatus.ACTIVE)) {
                is AppResult.Success -> {
                    val options = result.data
                        .filter { it.accountType == AccountType.BANK && it.status == AccountStatus.ACTIVE }
                        .map { it.toOption() }
                    _uiState.update { state ->
                        // Giữ tài khoản đã chọn (hoặc khôi phục) nếu còn; không thì chọn sẵn nếu chỉ có một.
                        val kept = state.selectedAccountId?.takeIf { id -> options.any { it.id == id } }
                        state.copy(
                            accountsLoad = AccountsLoad.READY,
                            accounts = options,
                            selectedAccountId = kept ?: options.singleOrNull()?.id
                        )
                    }
                }
                is AppResult.Failure -> {
                    val failure = ManualErrorMapper.map(result.error)
                    if (failure is ManualFailure.EntitlementRequired) {
                        _uiState.update { it.copy(planUnsupported = true, accountsLoad = AccountsLoad.READY) }
                    } else if (failure is ManualFailure.PermissionDenied) {
                        send(ManualUiEffect.Close)
                    } else {
                        _uiState.update { it.copy(accountsLoad = AccountsLoad.ERROR) }
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun Account.toOption() = BankAccountOption(
        id = id,
        name = name,
        bankName = bankName?.takeIf { it.isNotBlank() },
        last4 = accountNumber?.trim()?.takeIf { it.length >= 4 }?.takeLast(4)
    )

    // ---------------------------------------------------------------- gửi

    private fun back() {
        val state = _uiState.value
        if (state.isSubmitting) return
        when {
            state.result != null -> send(ManualUiEffect.Close)
            state.showConfirm -> _uiState.update { it.copy(showConfirm = false) }
            state.sheet != null -> _uiState.update { it.copy(sheet = null) }
            state.hasAnyInput || state.inputsLocked -> _uiState.update { it.copy(showDiscard = true) }
            else -> send(ManualUiEffect.Close)
        }
    }

    private fun submit() {
        val state = _uiState.value
        // ViewModel tự chặn bấm đúp, không chỉ dựa vào giao diện: cờ được bật đồng bộ trước khi gọi mạng.
        if (!state.showConfirm || state.isSubmitting) return
        if (!state.canUse || state.planUnsupported || !state.isOnline || state.isReadOnly || state.inputsLocked) return
        val account = state.selectedAccount ?: return
        val amount = state.amount ?: return
        if (!state.descriptionOk) return
        val now = clock.nowMillis()
        val time = state.timeMillis ?: now
        val check = ManualTxnRules.checkTime(time, now)
        if (check != TimeCheck.OK) {
            val res = if (check == TimeCheck.TOO_OLD) R.string.recon_man_time_err_old else R.string.recon_man_time_err_future
            _uiState.update { it.copy(showConfirm = false, errors = it.errors + (ManualField.TIME to res)) }
            send(ManualUiEffect.FocusField(ManualField.TIME))
            return
        }
        // Đã gửi một lần mà chưa đổi nội dung (lỗi bận, quá thời gian): gửi lại ĐÚNG payload cũ, không dựng lại (giờ "Bây giờ").
        val params = lastParams ?: ManualTxnParams(
            id = requestId,
            accountId = account.id,
            transactionTimeIso = ManualTxnRules.toIsoVn(time),
            amount = amount,
            type = state.type,
            description = ManualTxnRules.descriptionForSubmit(state.description),
            sourceTransactionId = ManualTxnRules.sourceIdForSubmit(state.sourceId),
            counterpartyName = ManualTxnRules.nameForSubmit(state.counterpartyName),
            counterpartyAccount = ManualTxnRules.counterpartyAccountForSubmit(state.counterpartyAccount)
        )
        lastParams = params
        post(params)
    }

    private fun retrySend() {
        val state = _uiState.value
        if (state.isSubmitting || !state.isOnline || state.isReadOnly || !state.canUse || state.planUnsupported) return
        post(lastParams ?: return)
    }

    /** Gửi đúng [params] với đúng id. 201 và 200 (`replayed`) xử lý như nhau. */
    private fun post(params: ManualTxnParams) {
        _uiState.update { it.copy(isSubmitting = true, formIssue = null, formRetryable = false, errors = emptyMap()) }
        viewModelScope.launch {
            when (val result = createTransaction(params)) {
                is AppResult.Success -> onSaved(result.data)
                is AppResult.Failure -> onSendFailure(result.error)
                AppResult.Loading -> Unit
            }
        }
    }

    private fun onSaved(data: ManualTxnResult) {
        finished = true
        savedStateHandle.remove<ManualDraft>(KEY_DRAFT)
        lastParams = null
        uncertain = false
        _uiState.update {
            it.copy(
                isSubmitting = false,
                showConfirm = false,
                showDiscard = false,
                inputsLocked = false,
                formIssue = null,
                formRetryable = false,
                errors = emptyMap(),
                // Quyền riêng tư: xóa ngay nội dung, tên và số tài khoản đối tác khỏi trạng thái sau khi gửi.
                description = "",
                sourceId = "",
                counterpartyName = "",
                counterpartyAccount = "",
                result = ManualResultState(data)
            )
        }
        val recon = data.reconciliation
        if (recon != null && recon.hasPayment) lookupInvoice(data.id, recon.id)
    }

    /** Tra mã hóa đơn đã khớp từ chi tiết đối soát (không bắt buộc: lỗi thì chỉ không hiện mã hóa đơn). */
    private fun lookupInvoice(txnId: String, reconciliationId: String) {
        viewModelScope.launch {
            val result = getDetail(reconciliationId)
            if (result is AppResult.Success) {
                val code = result.data.relatedPayment?.invoiceCode?.takeIf { it.isNotBlank() }
                _uiState.update { s ->
                    val current = s.result
                    if (current != null && current.result.id == txnId) s.copy(result = current.copy(invoiceCode = code)) else s
                }
            }
        }
    }

    private fun onSendFailure(error: AppError) {
        when (val failure = ManualErrorMapper.map(error)) {
            // Không biết máy chủ đã ghi chưa: khóa ô, "Thử lại" cùng id và cùng payload.
            ManualFailure.UnknownOutcome -> {
                uncertain = true
                _uiState.update {
                    it.copy(isSubmitting = false, showConfirm = false, inputsLocked = true, formIssue = ManualIssue.UNKNOWN_OUTCOME)
                }
            }
            else -> {
                // Bị từ chối rõ ràng: chắc chắn chưa ghi. Đóng hộp xác nhận, giữ nguyên dữ liệu, báo đúng chỗ.
                uncertain = false
                _uiState.update { it.copy(isSubmitting = false, showConfirm = false) }
                applyFailure(failure)
            }
        }
    }

    private fun applyFailure(failure: ManualFailure) {
        when (failure) {
            is ManualFailure.Field -> {
                val res = fieldReasonRes(failure.reason)
                _uiState.update {
                    it.copy(
                        errors = it.errors + (failure.field to res),
                        selectedAccountId = if (failure.reason == FieldReason.ACCOUNT_NOT_BANK) null else it.selectedAccountId
                    )
                }
                if (failure.reason == FieldReason.ACCOUNT_NOT_BANK) loadAccounts()
                send(ManualUiEffect.FocusField(failure.field))
            }
            is ManualFailure.Validation -> {
                _uiState.update { s ->
                    val withFields = s.copy(errors = s.errors + failure.fields.associateWith { R.string.recon_man_err_field_invalid })
                    if (failure.fields.isEmpty() || failure.generic) withFields.copy(formIssue = ManualIssue.VALIDATION) else withFields
                }
                failure.fields.minByOrNull { it.ordinal }?.let { send(ManualUiEffect.FocusField(it)) }
            }
            is ManualFailure.Form -> {
                if (failure.issue == ManualIssue.DUPLICATE_ID) {
                    // Cùng id nhưng khác nội dung: sinh id mới để các lần gửi sau không bị 409.
                    savedStateHandle[KEY_REQUEST_ID] = UuidV7.generate()
                    lastParams = null
                }
                if (failure.issue == ManualIssue.NOT_FOUND) loadAccounts()
                _uiState.update { it.copy(formIssue = failure.issue, formRetryable = failure.retryable) }
            }
            ManualFailure.PermissionDenied -> send(ManualUiEffect.Close)
            ManualFailure.ReadOnly -> permissionChecker.setSubscriptionReadOnly(true)
            ManualFailure.EntitlementRequired -> _uiState.update { it.copy(planUnsupported = true) }
            ManualFailure.UnknownOutcome -> Unit
        }
    }

    /** "Nhập tiếp": biểu mẫu mới với id mới; giữ chiều và tài khoản đang chọn để nhập nhiều giao dịch liên tiếp. */
    private fun startNewEntry() {
        savedStateHandle[KEY_REQUEST_ID] = UuidV7.generate()
        savedStateHandle.remove<ManualDraft>(KEY_DRAFT)
        lastParams = null
        uncertain = false
        finished = false
        _uiState.update {
            it.copy(
                amountInput = "", timeMillis = null, description = "", sourceId = "", counterpartyName = "", counterpartyAccount = "",
                errors = emptyMap(), formIssue = null, formRetryable = false, showConfirm = false, showDiscard = false,
                isSubmitting = false, inputsLocked = false, sheet = null, result = null, nowMillis = clock.nowMillis()
            )
        }
        send(ManualUiEffect.FocusField(ManualField.AMOUNT))
    }

    internal companion object {
        const val KEY_REQUEST_ID = "reconManualRequestId"
        const val KEY_DRAFT = "reconManualDraft"

        fun fieldReasonRes(reason: FieldReason): Int = when (reason) {
            FieldReason.ACCOUNT_NOT_BANK -> R.string.recon_man_err_account_not_bank
            FieldReason.SOURCE_ID_EXISTS -> R.string.recon_man_err_srcid_exists
            FieldReason.INVALID -> R.string.recon_man_err_field_invalid
        }
    }
}
