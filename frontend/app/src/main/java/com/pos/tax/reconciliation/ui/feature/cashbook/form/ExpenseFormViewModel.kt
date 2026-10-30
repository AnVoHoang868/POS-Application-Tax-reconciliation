package com.pos.tax.reconciliation.ui.feature.cashbook.form

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.TextInput
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookErrorCode
import com.pos.tax.reconciliation.domain.model.cashbook.CreateExpenseParams
import com.pos.tax.reconciliation.domain.model.cashbook.Expense
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.domain.usecase.cashbook.CreateExpenseUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetCashbookAccountOptionsUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.ARG_EXPENSE_TYPE
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.PostedNotice
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M9-S2: lập phiếu chi hoặc phiếu thu khác (loại cố định theo nút đã bấm).
 *
 * Chống lặp (BR-M9-20, 42): id UUIDv7 sinh một lần, giữ trong SavedStateHandle; gửi lại sau lỗi mạng dùng
 * đúng cùng id và đúng payload của lần gửi đầu. Sau một lần gửi KHÔNG RÕ KẾT QUẢ, id được giữ cho tới hết
 * vòng đời màn hình, kể cả khi người dùng đổi nội dung: nếu yêu cầu gốc commit muộn thì lần gửi khác nội dung
 * bị máy chủ từ chối 409 thay vì tạo hai phiếu. Toàn bộ trạng thái form nằm trong [ExpenseFormDraft]
 * để sống sót khi tiến trình bị thu hồi (CR-M9-01).
 */
@HiltViewModel
class ExpenseFormViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getCategories: GetExpenseCategoriesUseCase,
    private val getAccountOptions: GetCashbookAccountOptionsUseCase,
    private val createExpense: CreateExpenseUseCase,
    private val getExpense: GetExpenseUseCase
) : ViewModel() {

    private val type: ExpenseType = ExpenseType.fromCode(savedStateHandle.get<String>(ARG_EXPENSE_TYPE))
    private val restored: ExpenseFormDraft? = savedStateHandle.get<ExpenseFormDraft>(KEY_DRAFT)

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<ExpenseFormUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ExpenseFormUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    /** UUIDv7 sinh một lần khi mở màn hình, giữ qua xoay màn hình, thu hồi tiến trình và gửi lại. */
    private val requestId: String
        get() = savedStateHandle.get<String>(KEY_REQUEST_ID)
            ?: UuidV7.generate().also { savedStateHandle[KEY_REQUEST_ID] = it }

    /** Payload của lần gửi gần nhất (không gồm id); khác null nghĩa là đã từng gửi. */
    private var lastPayload: CreateExpenseParams? = restored?.lastPayload?.toParams(requestId)

    /** Đã có lần gửi không rõ kết quả: đổi nội dung vẫn giữ id. */
    private var uncertain: Boolean = restored?.let { it.uncertain || it.inFlight || it.netError } == true

    private var finished = false

    private var restoredCategoryId: String? = restored?.categoryId
    private var restoredAccountId: String? = restored?.accountId

    init {
        requestId // sinh sớm để id đã nằm trong SavedStateHandle ngay từ khi mở màn
        viewModelScope.launch {
            permissionChecker.subscriptionReadOnly.collect { ro -> _uiState.update { it.copy(isReadOnly = ro) } }
        }
        viewModelScope.launch {
            combine(permissionChecker.permissions, permissionChecker.canManageExpenseCategories) { _, _ -> }
                .collect {
                    _uiState.update {
                        it.copy(
                            canManageAccounts = permissionChecker.has(Permissions.ACCOUNT_MANAGE),
                            canManageCategories = permissionChecker.canManageCategories()
                        )
                    }
                }
        }
        viewModelScope.launch {
            _uiState.collect { persistDraft() }
        }
        loadLists(selectCategoryId = null)
    }

    private fun initialState(): ExpenseFormUiState = ExpenseFormUiState(
        type = type,
        isReadOnly = permissionChecker.subscriptionReadOnly.value,
        canManageAccounts = permissionChecker.has(Permissions.ACCOUNT_MANAGE),
        canManageCategories = permissionChecker.canManageCategories(),
        nowMillis = clock.nowMillis()
    ).restoreFrom(restored)

    private fun persistDraft() {
        if (!finished) savedStateHandle[KEY_DRAFT] = _uiState.value.toDraft(restoredCategoryId, restoredAccountId, uncertain, lastPayload)
    }

    fun onEvent(event: ExpenseFormUiEvent) {
        when (event) {
            is ExpenseFormUiEvent.OnAmountChanged -> edit {
                it.copy(amountInput = MoneyInput.sanitize(event.raw), amountError = null, accountHighlight = false, formErrorRes = null)
            }
            ExpenseFormUiEvent.OnOpenCategorySheet -> openSheet(FormSheet.CATEGORY)
            is ExpenseFormUiEvent.OnCategorySelected -> edit { state ->
                val picked = state.categories.firstOrNull { it.id == event.categoryId && it.isActive }
                state.copy(category = picked ?: state.category, sheet = null, categoryError = null, formErrorRes = null)
            }
            ExpenseFormUiEvent.OnOpenAccountSheet -> openSheet(FormSheet.ACCOUNT)
            is ExpenseFormUiEvent.OnAccountSelected -> edit { state ->
                val picked = state.accounts.firstOrNull { it.id == event.accountId && it.isActive }
                state.copy(
                    account = picked ?: state.account, sheet = null, accountError = null,
                    accountHighlight = false, formErrorRes = null
                )
            }
            ExpenseFormUiEvent.OnOpenTimePicker -> if (!locked()) _uiState.update {
                it.copy(sheet = FormSheet.DATE_TIME, nowMillis = clock.nowMillis())
            }
            is ExpenseFormUiEvent.OnTimePicked -> pickTime(event.millis)
            ExpenseFormUiEvent.OnPickYesterday -> pickTime(ExpenseTimeRules.yesterdayAtNow(clock.nowMillis()))
            ExpenseFormUiEvent.OnResetTime -> edit { it.copy(timeMillis = null, timeError = null, formErrorRes = null) }
            ExpenseFormUiEvent.OnDismissSheet -> _uiState.update { it.copy(sheet = null) }
            is ExpenseFormUiEvent.OnRecipientChanged -> edit {
                it.copy(
                    recipient = TextInput.sanitizeSingleLine(event.raw, ExpenseFormLimits.MAX_RECIPIENT),
                    recipientError = null, formErrorRes = null
                )
            }
            is ExpenseFormUiEvent.OnNoteChanged -> edit {
                it.copy(
                    note = TextInput.sanitizeMultiLine(event.raw, ExpenseFormLimits.MAX_NOTE),
                    noteError = null, formErrorRes = null
                )
            }
            else -> onFlowEvent(event)
        }
    }

    /** Sự kiện điều khiển luồng (gửi, hộp thoại, tải lại, điều hướng), tách khỏi sự kiện nhập liệu. */
    private fun onFlowEvent(event: ExpenseFormUiEvent) {
        when (event) {
            ExpenseFormUiEvent.OnSubmitClicked -> openConfirm()
            ExpenseFormUiEvent.OnConfirmDismiss -> if (!_uiState.value.isSubmitting) _uiState.update { it.copy(showConfirm = false) }
            ExpenseFormUiEvent.OnConfirmSubmit -> submit()
            ExpenseFormUiEvent.OnRetrySend -> retrySend()
            ExpenseFormUiEvent.OnEditAfterNetError -> checkThenEdit()
            ExpenseFormUiEvent.OnBackPressed -> back()
            ExpenseFormUiEvent.OnDiscardConfirm -> {
                finished = true
                savedStateHandle.remove<ExpenseFormDraft>(KEY_DRAFT)
                send(ExpenseFormUiEffect.Close)
            }
            ExpenseFormUiEvent.OnDiscardDismiss -> _uiState.update { it.copy(showDiscard = false) }
            ExpenseFormUiEvent.OnRetryLoad -> loadLists(selectCategoryId = null)
            ExpenseFormUiEvent.OnCreateCategoryClicked ->
                if (!_uiState.value.isReadOnly && _uiState.value.isOnline && _uiState.value.canManageCategories) {
                    _uiState.update { it.copy(sheet = null) }
                    send(ExpenseFormUiEffect.NavigateToCreateCategory(type))
                }
            // Danh mục vừa tạo ở S5: tải lại danh sách rồi chọn sẵn.
            is ExpenseFormUiEvent.OnCategoryCreated -> loadLists(selectCategoryId = event.categoryId)
            ExpenseFormUiEvent.OnDuplicateAction -> send(ExpenseFormUiEffect.NavigateToList)
            is ExpenseFormUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            else -> Unit
        }
    }

    private fun send(effect: ExpenseFormUiEffect) {
        viewModelScope.launch { _uiEffect.send(effect) }
    }

    private fun locked(): Boolean = _uiState.value.inputsLocked || _uiState.value.isSubmitting

    private fun openSheet(sheet: FormSheet) {
        if (!locked()) _uiState.update { it.copy(sheet = sheet) }
    }

    /**
     * Mọi chỉnh sửa nội dung đi qua đây. Ô đang khóa (đang gửi, hoặc chờ quyết định sau lỗi mạng) bỏ qua.
     * Sau một lần gửi bị TỪ CHỐI RÕ RÀNG (4xx), đổi nội dung là một yêu cầu khác nên cần id mới. Sau lần gửi
     * KHÔNG RÕ KẾT QUẢ thì giữ id (xem mô tả lớp).
     */
    private fun edit(transform: (ExpenseFormUiState) -> ExpenseFormUiState) {
        if (locked()) return
        if (lastPayload != null && !uncertain) {
            savedStateHandle[KEY_REQUEST_ID] = UuidV7.generate()
            lastPayload = null
        }
        _uiState.update(transform)
    }

    private fun pickTime(millis: Long) {
        val now = clock.nowMillis()
        when {
            millis > now -> _uiState.update { it.copy(timeError = R.string.m9_form_time_err_future) }
            !ExpenseTimeRules.isInRange(millis, now) -> _uiState.update { it.copy(timeError = R.string.m9_form_err_time_range) }
            else -> edit { it.copy(timeMillis = millis, timeError = null, sheet = null, formErrorRes = null) }
        }
    }

    private fun loadLists(selectCategoryId: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(categoriesState = LoadState.Loading, accountsState = LoadState.Loading) }
            when (val result = getCategories(type, ExpenseCategoryStatus.ACTIVE)) {
                is AppResult.Success -> _uiState.update { state ->
                    val active = result.data.filter { it.isActive && it.type == type }
                    val wanted = selectCategoryId ?: state.category?.id ?: restoredCategoryId
                    state.copy(categories = active, categoriesState = LoadState.Loaded, category = active.firstOrNull { it.id == wanted })
                }
                is AppResult.Failure -> _uiState.update { it.copy(categoriesState = LoadState.Error) }
                AppResult.Loading -> Unit
            }
            when (val result = getAccountOptions(includeInactive = false)) {
                is AppResult.Success -> _uiState.update { state ->
                    val active = result.data.filter { it.isActive }
                    val wanted = state.account?.id ?: restoredAccountId
                    // Chỉ có đúng một tài khoản ACTIVE thì chọn sẵn; ngược lại để trống (không đoán khi chi tiền).
                    state.copy(
                        accounts = active, accountsState = LoadState.Loaded,
                        account = active.firstOrNull { it.id == wanted } ?: active.singleOrNull()
                    )
                }
                is AppResult.Failure -> _uiState.update { it.copy(accountsState = LoadState.Error) }
                AppResult.Loading -> Unit
            }
            restoredCategoryId = null
            restoredAccountId = null
        }
    }

    private fun back() {
        val state = _uiState.value
        if (state.isSubmitting || state.isChecking) return
        when {
            state.showConfirm -> _uiState.update { it.copy(showConfirm = false) }
            state.sheet != null -> _uiState.update { it.copy(sheet = null) }
            state.hasAnyInput -> _uiState.update { it.copy(showDiscard = true) }
            else -> send(ExpenseFormUiEffect.Close)
        }
    }

    private fun openConfirm() {
        if (!_uiState.value.canSubmit) return
        _uiState.update { it.copy(showConfirm = true, formErrorRes = null, showDuplicateAction = false) }
    }

    private fun submit() {
        val state = _uiState.value
        // ViewModel tự chặn bấm đúp, không chỉ dựa vào giao diện: cờ được bật đồng bộ trước khi gọi mạng.
        if (!state.showConfirm || state.isSubmitting || !state.canSubmitIgnoringSubmitting()) return
        val payload = state.toPayload(requestId, clock.nowMillis()) ?: return
        lastPayload = payload
        post(payload)
    }

    private fun ExpenseFormUiState.canSubmitIgnoringSubmitting(): Boolean =
        missingHint == null && !amountOverMax && !listsLoading && !inputsLocked && !isReadOnly && isOnline

    private fun retrySend() {
        val state = _uiState.value
        if (state.isSubmitting || state.isChecking || !state.isOnline || state.isReadOnly) return
        post(lastPayload ?: return)
    }

    /** Gửi đúng [payload] với đúng id; thành công 201 hoặc 200 xử lý như nhau. */
    private fun post(payload: CreateExpenseParams) {
        _uiState.update {
            it.copy(
                isSubmitting = true, netError = false, checkOffline = false, formErrorRes = null,
                showDuplicateAction = false, amountError = null, categoryError = null, accountError = null,
                accountHighlight = false, timeError = null, recipientError = null, noteError = null
            )
        }
        viewModelScope.launch {
            when (val result = createExpense(payload)) {
                is AppResult.Success -> onCreated(result.data)
                is AppResult.Failure -> onSendFailure(result.error)
                AppResult.Loading -> Unit
            }
        }
    }

    private fun onCreated(expense: Expense) {
        finished = true
        savedStateHandle.remove<ExpenseFormDraft>(KEY_DRAFT)
        _uiState.update { it.copy(isSubmitting = false, showConfirm = false, netError = false, inputsLocked = false) }
        send(ExpenseFormUiEffect.Created(PostedNotice(expense.id, expense.code, expense.amount, expense.type)))
    }

    private fun onSendFailure(error: AppError) {
        when (val failure = ExpenseSubmitErrorMapper.map(error)) {
            // Không biết máy chủ đã ghi chưa: khóa ô, cho Thử lại cùng id hoặc kiểm tra rồi Sửa (giữ id).
            SubmitFailure.UnknownOutcome -> {
                uncertain = true
                _uiState.update { it.copy(isSubmitting = false, showConfirm = false, inputsLocked = true, netError = true) }
            }
            else -> {
                // Lỗi xác nhận (4xx): chắc chắn chưa ghi. Đóng hộp xác nhận, giữ nguyên dữ liệu, báo đúng chỗ.
                uncertain = false
                _uiState.update { it.copy(isSubmitting = false, showConfirm = false) }
                applyFailure(failure)
            }
        }
    }

    private fun applyFailure(failure: SubmitFailure) {
        when (failure) {
            is SubmitFailure.Field -> {
                _uiState.update { it.withFieldError(failure) }
                send(ExpenseFormUiEffect.FocusField(failure.field))
                if (failure.reloadLists) loadLists(selectCategoryId = null)
            }
            is SubmitFailure.Validation -> applyValidation(failure)
            SubmitFailure.NotFound -> {
                _uiState.update { it.copy(formErrorRes = R.string.m9_form_err_not_found) }
                loadLists(selectCategoryId = null)
            }
            SubmitFailure.Duplicate -> {
                // Cùng id nhưng khác nội dung: sinh id mới để các lần gửi sau không bị 409.
                savedStateHandle[KEY_REQUEST_ID] = UuidV7.generate()
                lastPayload = null
                _uiState.update { it.copy(formErrorRes = R.string.m9_form_err_duplicate, showDuplicateAction = true) }
            }
            SubmitFailure.PermissionDenied -> send(ExpenseFormUiEffect.Close)
            SubmitFailure.ReadOnly -> permissionChecker.setSubscriptionReadOnly(true)
            SubmitFailure.Generic -> _uiState.update { it.copy(formErrorRes = R.string.m9_form_err_generic) }
            SubmitFailure.UnknownOutcome -> Unit
        }
    }

    private fun applyValidation(v: SubmitFailure.Validation) {
        _uiState.update { it.withValidation(v) }
        v.fields.minByOrNull { it.ordinal }?.let { send(ExpenseFormUiEffect.FocusField(it)) }
    }

    /**
     * "Sửa nội dung" sau lỗi mạng: hỏi máy chủ xem phiếu đã được ghi chưa. 200 = đã ghi, hiện như thành công.
     * 404 một lần CHƯA đủ kết luận (yêu cầu gốc có thể còn đang xử lý), nên hỏi lại [CHECK_ATTEMPTS] lần cách
     * nhau [CHECK_DELAY_MS]. Hết lượt vẫn 404 thì mở khóa nhưng GIỮ id: nếu yêu cầu gốc commit muộn, lần gửi
     * khác nội dung bị máy chủ từ chối 409 (DUPLICATE_REQUEST) thay vì tạo hai phiếu.
     */
    private fun checkThenEdit() {
        val state = _uiState.value
        if (!state.netError || state.isChecking || state.isSubmitting) return
        _uiState.update { it.copy(isChecking = true, checkOffline = false) }
        viewModelScope.launch {
            var notFound = 0
            while (true) {
                when (val result = getExpense(requestId)) {
                    is AppResult.Success -> {
                        _uiState.update { it.copy(isChecking = false) }
                        onCreated(result.data)
                        return@launch
                    }
                    is AppResult.Failure -> {
                        if (result.error.apiCode != CashbookErrorCode.NOT_FOUND) {
                            _uiState.update { it.copy(isChecking = false, checkOffline = true) }
                            return@launch
                        }
                        if (++notFound >= CHECK_ATTEMPTS) {
                            _uiState.update { it.copy(isChecking = false, netError = false, inputsLocked = false) }
                            return@launch
                        }
                        delay(CHECK_DELAY_MS)
                    }
                    AppResult.Loading -> return@launch
                }
            }
        }
    }

    companion object {
        const val KEY_REQUEST_ID = "expenseRequestId"
        const val KEY_DRAFT = "expenseFormDraft"
        const val CHECK_ATTEMPTS = 3
        const val CHECK_DELAY_MS = 3_000L
    }
}
