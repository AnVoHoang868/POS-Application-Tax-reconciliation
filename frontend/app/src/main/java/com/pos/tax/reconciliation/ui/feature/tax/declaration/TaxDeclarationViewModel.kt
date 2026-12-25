package com.pos.tax.reconciliation.ui.feature.tax.declaration

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.share.TaxExportSharer
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.core.guides.EtaxGuideProvider
import com.pos.tax.reconciliation.domain.model.tax.DeclarationSpecParams
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.TaxDeclaration
import com.pos.tax.reconciliation.domain.model.tax.TaxErrorCode
import com.pos.tax.reconciliation.domain.model.tax.TaxNotApplicableReason
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.TaxWarning
import com.pos.tax.reconciliation.domain.model.tax.UnsupportedProduct
import com.pos.tax.reconciliation.domain.model.tax.WarningSeverity
import com.pos.tax.reconciliation.domain.usecase.tax.AmendTaxDeclarationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.CreateTaxDeclarationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.ExportTaxDeclarationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.FinalizeTaxDeclarationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetDeclarationOverpaidUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetNoticeHalvesUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxDeclarationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxProfileUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.MarkTaxDeclarationSubmittedUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.PreviewTaxDeclarationUseCase
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_DECLARATION_ID
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_NOTICE
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_PREVIEW_NO
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_PREVIEW_TYPE
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_YEAR
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.currentTaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.declarations.DeclarationNotice
import com.pos.tax.reconciliation.ui.feature.tax.detailString
import com.pos.tax.reconciliation.ui.feature.tax.taxAccessFlow
import com.pos.tax.reconciliation.ui.feature.tax.toTaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.toTaxMessageRes
import com.pos.tax.reconciliation.ui.feature.tax.validationFields
import com.pos.tax.reconciliation.ui.feature.tax.vnToday
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M11-S4: chi tiết tờ khai, bốn biến thể (xem thử, nháp, đã chốt, đã nộp). Mọi số lấy nguyên từ máy chủ; thao tác ghi
 * (tính lại, chốt, ghi nhận đã nộp, bổ sung) dùng phản hồi làm trạng thái mới. Lỗi của hộp thoại hiện trong hộp.
 */
@HiltViewModel
class TaxDeclarationViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getDeclaration: GetTaxDeclarationUseCase,
    private val previewDeclaration: PreviewTaxDeclarationUseCase,
    private val createDeclaration: CreateTaxDeclarationUseCase,
    private val finalizeDeclaration: FinalizeTaxDeclarationUseCase,
    private val amendDeclaration: AmendTaxDeclarationUseCase,
    private val markSubmitted: MarkTaxDeclarationSubmittedUseCase,
    private val exportDeclaration: ExportTaxDeclarationUseCase,
    private val exportSharer: TaxExportSharer,
    private val getOverpaid: GetDeclarationOverpaidUseCase,
    private val getNoticeHalves: GetNoticeHalvesUseCase,
    private val getProfile: GetTaxProfileUseCase,
    private val etaxGuides: EtaxGuideProvider
) : ViewModel() {

    private val source: DeclarationSource = sourceOf(savedStateHandle)

    private val _uiState = MutableStateFlow(
        TaxDeclarationUiState(source = source, today = clock.vnToday(), access = permissionChecker.currentTaxAccess())
    )
    val uiState: StateFlow<TaxDeclarationUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<TaxDeclarationUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var loadRequested = false

    init {
        viewModelScope.launch { permissionChecker.taxAccessFlow().collect { onAccess(it) } }
    }

    private fun sourceOf(handle: SavedStateHandle): DeclarationSource {
        val id = handle.get<String>(ARG_TAX_DECLARATION_ID)?.takeIf { it.isNotBlank() }
        if (id != null) return DeclarationSource.Saved(id)
        val year = handle.get<Int>(ARG_TAX_YEAR) ?: clock.vnToday().year
        val type = TaxPeriodType.fromCode(handle.get<String>(ARG_TAX_PREVIEW_TYPE))
        return DeclarationSource.Preview(DeclarationSpecParams(year, type, handle.get<Int>(ARG_TAX_PREVIEW_NO) ?: 0))
    }

    private fun onAccess(access: TaxAccess) {
        _uiState.update { it.copy(access = access) }
        if (!access.permissionsLoaded) return
        if (!access.canView) {
            loadRequested = false
            loadJob?.cancel()
            _uiState.update { it.copy(isLoading = false, declaration = null, dialog = null) }
        } else if (!loadRequested) {
            load()
        }
    }

    fun onEvent(event: TaxDeclarationUiEvent) {
        when (event) {
            TaxDeclarationUiEvent.OnRetry -> if (_uiState.value.canView) load()
            is TaxDeclarationUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            is TaxDeclarationUiEvent.OnInput15Changed -> onInput(15, event.value)
            is TaxDeclarationUiEvent.OnInput16Changed -> onInput(16, event.value)
            TaxDeclarationUiEvent.OnRecompute -> recompute()
            TaxDeclarationUiEvent.OnSaveDraft -> saveDraft()
            TaxDeclarationUiEvent.OnOpenFinalize -> if (_uiState.value.canFinalize) setDialog(DeclarationDialog.Finalize())
            TaxDeclarationUiEvent.OnConfirmFinalize -> finalizeNow()
            TaxDeclarationUiEvent.OnFinalizeRecompute -> {
                setDialog(null)
                recompute()
            }
            TaxDeclarationUiEvent.OnOpenSubmit -> openSubmit()
            is TaxDeclarationUiEvent.OnSubmitDateChanged -> updateSubmit { it.copy(date = event.date, dateErrorRes = null, error = null) }
            is TaxDeclarationUiEvent.OnSubmitRefChanged ->
                updateSubmit { it.copy(ref = DeclarationRules.sanitizeRef(event.value), refErrorRes = null, error = null) }
            TaxDeclarationUiEvent.OnConfirmSubmit -> submitNow()
            TaxDeclarationUiEvent.OnOpenAmend -> openAmend()
            TaxDeclarationUiEvent.OnConfirmAmend -> amendNow()
            TaxDeclarationUiEvent.OnDismissDialog -> dismissDialog()
            TaxDeclarationUiEvent.OnDialogBackToList, TaxDeclarationUiEvent.OnBack -> {
                setDialog(null)
                send(TaxDeclarationUiEffect.NavigateBack)
            }
            is TaxDeclarationUiEvent.OnDialogOpenLatest -> {
                setDialog(null)
                send(TaxDeclarationUiEffect.ReplaceWithDeclaration(event.id))
            }
            is TaxDeclarationUiEvent.OnDialogOpenProfile -> {
                setDialog(null)
                send(TaxDeclarationUiEffect.NavigateToProfile(event.year))
            }
            TaxDeclarationUiEvent.OnOpenProfile -> send(TaxDeclarationUiEffect.NavigateToProfile(yearOfScreen()))
            TaxDeclarationUiEvent.OnOpenExport -> openExportCheck()
            TaxDeclarationUiEvent.OnOpenGuides -> {
                val form = _uiState.value.declaration?.item?.formCode.orEmpty()
                val guides = etaxGuides.guidesFor(form)
                if (guides.isNotEmpty()) setDialog(DeclarationDialog.Guides(guides))
            }
            is TaxDeclarationUiEvent.OnOpenGuide -> send(TaxDeclarationUiEffect.OpenLink(event.url))
            TaxDeclarationUiEvent.OnConfirmExport -> {
                setDialog(null)
                export()
            }
            TaxDeclarationUiEvent.OnConfirmExportBoth -> {
                setDialog(null)
                exportBoth()
            }
            TaxDeclarationUiEvent.OnExport -> export()
            TaxDeclarationUiEvent.OnExportPitReduction -> export(pitReduction = true)
            is TaxDeclarationUiEvent.OnExportHalf -> export(half = event.half)
            is TaxDeclarationUiEvent.OnOverpaidActionChanged -> _uiState.update { it.copy(overpaidAction = event.action) }
        }
    }

    private fun send(effect: TaxDeclarationUiEffect) {
        viewModelScope.launch { _uiEffect.send(effect) }
    }

    private fun setDialog(dialog: DeclarationDialog?) = _uiState.update { it.copy(dialog = dialog) }

    private fun yearOfScreen(): Int = _uiState.value.declaration?.item?.taxYear
        ?: (source as? DeclarationSource.Preview)?.spec?.taxYear ?: clock.vnToday().year

    // ---- Tải ----

    private fun load() {
        loadRequested = true
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null, notFound = false, previewError = null) }
            when (val s = source) {
                is DeclarationSource.Saved -> onLoaded(getDeclaration(s.id))
                is DeclarationSource.Preview -> onLoaded(previewDeclaration(s.spec, null))
            }
        }
    }

    private suspend fun onLoaded(result: AppResult<TaxDeclaration>) {
        when (result) {
            is AppResult.Success -> {
                applyDeclaration(result.data)
                loadOverpaid(result.data)
                announceNoticeOnce(result.data)
            }
            is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = null, notFound = false).withLoadFailure(result.error) }
            AppResult.Loading -> Unit
        }
    }

    private fun TaxDeclarationUiState.withLoadFailure(error: AppError): TaxDeclarationUiState {
        val api = error as? AppError.Api
        return when {
            api?.httpStatus == HTTP_NOT_FOUND -> copy(notFound = true)
            api?.code == TaxErrorCode.TAX_PROFILE_REQUIRED -> copy(previewError = PreviewError.ProfileRequired(yearOfScreen()))
            api?.code == TaxErrorCode.TAX_DECLARATION_NOT_APPLICABLE -> copy(previewError = PreviewError.NotApplicable(notApplicableRes(error)))
            api?.code == TaxErrorCode.TAX_OUT_OF_SCOPE -> copy(previewError = PreviewError.OutOfScope(error.detailString("reason")))
            api?.code == TaxErrorCode.TAX_PROFIT_METHOD_UNSUPPORTED -> copy(previewError = PreviewError.ProfitUnsupported)
            else -> copy(loadError = error.toTaxLoadError())
        }
    }

    /** Dùng một phản hồi làm trạng thái mới của màn và đặt lại hai ô nhập theo số máy chủ đã lưu. */
    private fun applyDeclaration(d: TaxDeclaration) {
        _uiState.update {
            it.copy(
                declaration = d, isLoading = false, loadError = null, notFound = false, previewError = null,
                input15 = d.manualInputs.pitProvisionalPaid?.toString().orEmpty(),
                input16 = d.manualInputs.disasterReduction.toString(),
                input15ErrorRes = null, input16ErrorRes = null
            )
        }
    }

    /** Chỉ thông báo năm đã lưu mới có số nộp thừa; lỗi thì coi như 0 (xuất vẫn dùng được, chỉ không điền mục E). */
    private suspend fun loadOverpaid(d: TaxDeclaration) {
        val id = d.id ?: return
        if (d.periodType != TaxPeriodType.ANNUAL_NOTICE) return
        val total = (getOverpaid(id) as? AppResult.Success)?.data ?: 0L
        val halves = (getNoticeHalves(id) as? AppResult.Success)?.data.orEmpty()
        _uiState.update { it.copy(overpaidTotal = total, noticeHalves = halves) }
    }

    /** Thông báo "Đã tạo bản nháp" từ danh sách: chỉ hiện một lần (kể cả sau xoay màn hình). */
    private suspend fun announceNoticeOnce(d: TaxDeclaration) {
        if (savedStateHandle.get<Boolean>(KEY_NOTICE_CONSUMED) == true) return
        savedStateHandle[KEY_NOTICE_CONSUMED] = true
        when (DeclarationNotice.fromCode(savedStateHandle.get<String>(ARG_TAX_NOTICE))) {
            DeclarationNotice.CREATED -> _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(R.string.m11_new_created))
            DeclarationNotice.RECOMPUTED -> _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(R.string.m11_new_recomputed))
            DeclarationNotice.AMENDED -> _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(R.string.m11_amend_done, d.amendmentNo))
            null -> Unit
        }
    }

    // ---- Hai ô nhập của quyết toán ----

    private fun onInput(which: Int, raw: String) {
        if (!_uiState.value.inputsEditable) return
        val text = DeclarationRules.sanitizeAmount(raw)
        val error = if (DeclarationRules.isOverMax(text)) R.string.m11_decl_in_err_max else null
        _uiState.update {
            if (which == 15) it.copy(input15 = text, input15ErrorRes = error) else it.copy(input16 = text, input16ErrorRes = error)
        }
    }

    // ---- Tính lại, lưu nháp ----

    /** Tính lại bản nháp với số đã nhập (hoặc không số với quý/thông báo). Không bao giờ tự chốt. */
    private fun recompute() {
        val s = _uiState.value
        val d = s.declaration ?: return
        if (!s.canManage || !s.isDraft || s.isRecomputing || !s.isOnline || s.isReadOnly) return
        if (s.input15ErrorRes != null || s.input16ErrorRes != null) return
        _uiState.update { it.copy(isRecomputing = true) }
        viewModelScope.launch {
            when (val result = createDeclaration(specOf(d), s.manualInputs)) {
                is AppResult.Success -> {
                    applyDeclaration(result.data.declaration)
                    // The surplus depends on the recomputed annual figures, so it must be read again (it was stale after "Tính lại").
                    loadOverpaid(result.data.declaration)
                    _uiState.update { it.copy(isRecomputing = false) }
                    _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(R.string.m11_decl_recomputed))
                }
                is AppResult.Failure -> onRecomputeFailure(result.error)
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onRecomputeFailure(error: AppError) {
        val fields = error.validationFields()
        val code = (error as? AppError.Api)?.code
        _uiState.update {
            it.copy(
                isRecomputing = false,
                input15ErrorRes = if ("pit_provisional_paid" in fields) R.string.m11_decl_in_err_max else it.input15ErrorRes,
                input16ErrorRes = if ("disaster_reduction" in fields) R.string.m11_decl_in_err_max else it.input16ErrorRes
            )
        }
        when {
            code == TaxErrorCode.TAX_DECLARATION_FINALIZED -> load()
            fields.isNotEmpty() -> Unit
            else -> _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(recomputeMessage(error)))
        }
    }

    private fun recomputeMessage(error: AppError): Int = when {
        error is AppError.Network -> R.string.m11_err_network
        (error as? AppError.Api)?.code == TaxErrorCode.TAX_OUT_OF_SCOPE -> R.string.m11_new_err_scope_out
        (error as? AppError.Api)?.code == TaxErrorCode.TAX_PROFIT_METHOD_UNSUPPORTED -> R.string.m11_new_err_profit_unsupported
        else -> R.string.m11_decl_recompute_failed
    }

    /** Xem thử: "Lưu thành bản nháp" tạo bản nháp (hoặc tính lại bản đang có) rồi thay màn bằng bản đã lưu. */
    private fun saveDraft() {
        val s = _uiState.value
        val d = s.declaration ?: return
        if (!s.isPreview || !s.writeEnabled || s.isSavingDraft) return
        _uiState.update { it.copy(isSavingDraft = true) }
        viewModelScope.launch {
            when (val result = createDeclaration(specOf(d), null)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSavingDraft = false) }
                    val notice = if (result.data.created) DeclarationNotice.CREATED else DeclarationNotice.RECOMPUTED
                    result.data.declaration.id?.let { _uiEffect.send(TaxDeclarationUiEffect.ReplaceWithDeclaration(it, notice)) }
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isSavingDraft = false) }
                    _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(saveDraftMessage(result.error)))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun saveDraftMessage(error: AppError): Int = when ((error as? AppError.Api)?.code) {
        TaxErrorCode.TAX_DECLARATION_FINALIZED -> R.string.m11_new_err_finalized
        TaxErrorCode.TAX_PROFILE_REQUIRED -> R.string.m11_fin_err_profile
        TaxErrorCode.TAX_DECLARATION_NOT_APPLICABLE -> notApplicableRes(error)
        TaxErrorCode.TAX_OUT_OF_SCOPE -> R.string.m11_new_err_scope_out
        TaxErrorCode.TAX_PROFIT_METHOD_UNSUPPORTED -> R.string.m11_new_err_profit_unsupported
        else -> if (error is AppError.Network) R.string.m11_err_network else R.string.m11_decl_save_draft_failed
    }

    private fun specOf(d: TaxDeclaration) = DeclarationSpecParams(d.item.taxYear, d.periodType, d.item.periodNo)

    private fun notApplicableRes(error: AppError): Int = when (error.detailString("reason")) {
        TaxNotApplicableReason.NOT_PROFIT_BASED -> R.string.m11_new_err_not_profit
        TaxNotApplicableReason.REVENUE_ABOVE_EXEMPT -> R.string.m11_new_err_above_exempt
        else -> R.string.m11_new_err_not_applicable
    }

    // ---- D1: chốt ----

    private fun finalizeNow() {
        val s = _uiState.value
        val d = s.declaration ?: return
        val dialog = s.dialog as? DeclarationDialog.Finalize ?: return
        val id = d.id ?: return
        if (dialog.loading || s.isReadOnly) return
        setDialog(dialog.copy(loading = true, error = null))
        viewModelScope.launch {
            // Gửi inputs_hash của bản ĐANG HIỂN THỊ, không tự lấy hash mới.
            when (val result = finalizeDeclaration(id, d.inputsHash)) {
                is AppResult.Success -> {
                    applyDeclaration(result.data)
                    setDialog(null)
                    _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(R.string.m11_decl_finalized_done))
                }
                is AppResult.Failure -> onFinalizeFailure(result.error, d)
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onFinalizeFailure(error: AppError, d: TaxDeclaration) {
        val api = error as? AppError.Api
        val failure: FinalizeError = when {
            api?.code == TaxErrorCode.TAX_PERIOD_NOT_ENDED -> FinalizeError.PeriodNotEnded(VnDate.parse(error.detailString("period_last_day"))?.plusDays(1))
            api?.code == TaxErrorCode.TAX_DRAFT_STALE -> FinalizeError.Stale
            // TAX_OUT_OF_SCOPE có `reason` là năm ngoài phạm vi; không có `reason` là phần sản phẩm ngành chưa hỗ trợ.
            api?.code == TaxErrorCode.TAX_OUT_OF_SCOPE && error.detailString("reason") != null -> FinalizeError.ScopeOut(error.detailString("reason"))
            api?.code == TaxErrorCode.TAX_OUT_OF_SCOPE -> outOfScopeOf(error, d)
            api?.code == TaxErrorCode.TAX_PROFIT_METHOD_UNSUPPORTED -> FinalizeError.ProfitUnsupported
            api?.code == TaxErrorCode.TAX_DECLARATION_FINALIZED -> FinalizeError.AlreadyFinalized
            api?.code == TaxErrorCode.TAX_DECLARATION_NOT_APPLICABLE -> FinalizeError.NotApplicable
            api?.code == TaxErrorCode.TAX_PROFILE_REQUIRED -> FinalizeError.ProfileRequired(d.item.taxYear)
            api?.httpStatus == HTTP_NOT_FOUND -> FinalizeError.NotFound
            error is AppError.Network -> FinalizeError.Network
            else -> FinalizeError.Generic(error.toTaxMessageRes())
        }
        val current = _uiState.value.dialog as? DeclarationDialog.Finalize ?: return
        setDialog(current.copy(loading = false, error = failure))
        // Bản đã chốt ở nơi khác: tải lại chi tiết để màn khớp (hộp vẫn hiện lỗi cho tới khi đóng).
        if (failure is FinalizeError.AlreadyFinalized) reloadQuietly()
        if (failure is FinalizeError.OutOfScope) markBlockedLocally(failure.warnings)
    }

    /** Cảnh báo BLOCKING và sản phẩm ngành chưa hỗ trợ lấy từ `details` của TAX_OUT_OF_SCOPE. */
    private fun outOfScopeOf(error: AppError, d: TaxDeclaration): FinalizeError.OutOfScope {
        val details = (error as? AppError.Api)?.details
        val warnings = (details?.get("warnings") as? List<*>).orEmpty().mapNotNull { parseWarning(it) }
            .ifEmpty { d.blockingWarnings }
        val products = (details?.get("unsupported_products") as? List<*>).orEmpty().mapNotNull { parseProduct(it) }
        return FinalizeError.OutOfScope(warnings, products)
    }

    private fun parseWarning(raw: Any?): TaxWarning? {
        val m = raw as? Map<*, *> ?: return null
        val code = m["code"] as? String ?: return null
        @Suppress("UNCHECKED_CAST")
        val params = (m["params"] as? Map<String, Any?>).orEmpty().mapValues { it.value?.toString().orEmpty() }
        val quarter = (m["quarter"] as? Number)?.toInt()
        return TaxWarning(code, WarningSeverity.fromCode(m["severity"] as? String), quarter, params)
    }

    private fun parseProduct(raw: Any?): UnsupportedProduct? {
        val m = raw as? Map<*, *> ?: return null
        val name = m["name"] as? String ?: return null
        return UnsupportedProduct(m["product_id"] as? String ?: "", name, m["industry_code"] as? String ?: "")
    }

    /** Máy chủ đã nói tờ khai có phần chặn: cập nhật cờ `blocked` và cảnh báo ở màn nền. */
    private fun markBlockedLocally(warnings: List<TaxWarning>) {
        _uiState.update { s ->
            val d = s.declaration ?: return@update s
            val merged = (d.warnings + warnings).distinctBy { Triple(it.code, it.quarter, it.severity) }
            s.copy(declaration = d.copy(blocked = true, warnings = merged))
        }
    }

    private fun reloadQuietly() {
        val s = source as? DeclarationSource.Saved ?: return
        viewModelScope.launch {
            val result = getDeclaration(s.id)
            if (result is AppResult.Success) applyDeclaration(result.data)
        }
    }

    // ---- D2: ghi nhận đã nộp ----

    private fun openSubmit() {
        val s = _uiState.value
        if (!s.canManage || !s.isFinalized || s.isNotLatest) return
        setDialog(DeclarationDialog.Submit(date = s.today))
    }

    private fun updateSubmit(change: (DeclarationDialog.Submit) -> DeclarationDialog.Submit) {
        _uiState.update { s -> (s.dialog as? DeclarationDialog.Submit)?.takeIf { !it.loading }?.let { s.copy(dialog = change(it)) } ?: s }
    }

    private fun submitNow() {
        val s = _uiState.value
        val d = s.declaration ?: return
        val dialog = s.dialog as? DeclarationDialog.Submit ?: return
        val id = d.id ?: return
        if (dialog.loading || !s.writeEnabled) return
        val ref = dialog.ref.trim()
        val finalizedDate = VnTime.dateOf(d.finalizedAt)
        val dateError = if (DeclarationRules.isSubmitDateValid(dialog.date, finalizedDate, s.today)) null else R.string.m11_sub_err_date
        val refError = if (ref.isEmpty() || ref.length > DeclarationRules.MAX_SUBMISSION_REF) R.string.m11_sub_err_ref else null
        if (dateError != null || refError != null) {
            setDialog(dialog.copy(dateErrorRes = dateError, refErrorRes = refError))
            return
        }
        setDialog(dialog.copy(loading = true, error = null, dateErrorRes = null, refErrorRes = null))
        val iso = DeclarationRules.submittedAtIso(dialog.date, s.today, clock.nowMillis(), IsoDate.toMillis(d.finalizedAt))
        viewModelScope.launch {
            when (val result = markSubmitted(id, iso, ref)) {
                is AppResult.Success -> {
                    applyDeclaration(result.data)
                    setDialog(null)
                    _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(R.string.m11_sub_done))
                }
                is AppResult.Failure -> onSubmitFailure(result.error)
                AppResult.Loading -> Unit
            }
        }
    }

    private fun onSubmitFailure(error: AppError) {
        val current = _uiState.value.dialog as? DeclarationDialog.Submit ?: return
        val fields = error.validationFields()
        val failure: SubmitError? = when ((error as? AppError.Api)?.code) {
            TaxErrorCode.TAX_NOT_LATEST_AMENDMENT -> SubmitError.NotLatest
            TaxErrorCode.TAX_DECLARATION_NOT_FINALIZED -> SubmitError.NotFinalized
            TaxErrorCode.TAX_DECLARATION_FINALIZED -> SubmitError.AlreadySubmittedDifferently
            TaxErrorCode.VALIDATION_FAILED -> null
            else -> if (error is AppError.Network) SubmitError.Network else SubmitError.Generic(error.toTaxMessageRes())
        }
        setDialog(
            current.copy(
                loading = false,
                error = failure,
                dateErrorRes = if ("submitted_at" in fields) R.string.m11_sub_err_date else null,
                refErrorRes = if ("submission_ref" in fields) R.string.m11_sub_err_ref else null
            )
        )
        // Chỉ ghi nhận cho bản mới nhất / trạng thái đã đổi: tải lại để màn khớp máy chủ.
        if (failure is SubmitError.NotLatest || failure is SubmitError.AlreadySubmittedDifferently || failure is SubmitError.NotFinalized) reloadQuietly()
    }

    // ---- D3: lập bản bổ sung ----

    private fun openAmend() {
        val s = _uiState.value
        if (!s.canManage || !(s.isFinalized || s.isSubmitted) || s.isNotLatest) return
        setDialog(DeclarationDialog.Amend())
    }

    private fun amendNow() {
        val s = _uiState.value
        val d = s.declaration ?: return
        val dialog = s.dialog as? DeclarationDialog.Amend ?: return
        val id = d.id ?: return
        if (dialog.loading || !s.writeEnabled) return
        setDialog(dialog.copy(loading = true, error = null))
        viewModelScope.launch {
            when (val result = amendDeclaration(id)) {
                is AppResult.Success -> {
                    setDialog(null)
                    result.data.id?.let { _uiEffect.send(TaxDeclarationUiEffect.ReplaceWithDeclaration(it, DeclarationNotice.AMENDED)) }
                }
                is AppResult.Failure -> onAmendFailure(result.error, d)
                AppResult.Loading -> Unit
            }
        }
    }

    private fun onAmendFailure(error: AppError, d: TaxDeclaration) {
        val current = _uiState.value.dialog as? DeclarationDialog.Amend ?: return
        val failure: AmendError = when ((error as? AppError.Api)?.code) {
            TaxErrorCode.TAX_DRAFT_EXISTS -> AmendError.DraftExists
            TaxErrorCode.TAX_NOT_LATEST_AMENDMENT ->
                AmendError.NotLatest(error.detailString("latest_id"), ((error as AppError.Api).details?.get("latest_amendment_no") as? Number)?.toInt())
            TaxErrorCode.TAX_PROFILE_REQUIRED -> AmendError.ProfileRequired(d.item.taxYear)
            else -> if (error is AppError.Network) AmendError.Network else AmendError.Generic(error.toTaxMessageRes())
        }
        setDialog(current.copy(loading = false, error = failure))
    }

    private fun dismissDialog() {
        val dialog = _uiState.value.dialog ?: return
        // Đang gửi thì không đóng, tránh mất kết quả lệnh đang chạy.
        val busy = when (dialog) {
            is DeclarationDialog.Finalize -> dialog.loading
            is DeclarationDialog.Submit -> dialog.loading
            is DeclarationDialog.Amend -> dialog.loading
            is DeclarationDialog.ExportCheck -> false
            is DeclarationDialog.ExportDone -> false
            is DeclarationDialog.Guides -> false
        }
        if (!busy) setDialog(null)
    }

    // ---- X1: xuất tệp (Word cho tờ khai quý, Excel đối chiếu cho loại còn lại) ----

    /** Tệp Word (nộp cho cơ quan thuế) hiện bảng "Trước khi xuất"; Excel đối chiếu xuất ngay. */
    private fun openExportCheck() {
        val s = _uiState.value
        val d = s.declaration ?: return
        if (!s.canView || !s.isOnline || s.isExporting || s.exportCoolingDown || s.dialog != null) return
        if (!s.exportsAsWord) {
            export()
            return
        }
        viewModelScope.launch {
            // An unreadable profile must not block the export, so it counts as "nothing missing".
            val missing = when (val r = getProfile(d.item.taxYear)) {
                is AppResult.Success -> r.data.locationCode.isNullOrBlank()
                else -> false
            }
            setDialog(DeclarationDialog.ExportCheck(locationMissing = missing))
        }
    }

    /** 01/CNKD và Mẫu số 01 cùng lúc: hai lần xuất rồi một lần chia sẻ, để người dùng không quên nộp kèm. */
    private fun exportBoth() {
        val s = _uiState.value
        val id = s.declaration?.id ?: return
        if (!s.canView || !s.isOnline || s.isExporting || s.exportCoolingDown || !s.exportsPitReductionForm) return
        _uiState.update { it.copy(isExporting = true) }
        viewModelScope.launch {
            val main = exportDeclaration(id, true, false, null, null)
            val second = if (main is AppResult.Success) exportDeclaration(id, true, true, null, null) else main
            when {
                main is AppResult.Success && second is AppResult.Success -> {
                    val shared = runCatching { exportSharer.saveAll(listOf(main.data, second.data)) }.getOrNull()
                    _uiState.update { it.copy(isExporting = false) }
                    if (shared != null) {
                        _uiEffect.send(TaxDeclarationUiEffect.ShareFiles(shared))
                        setDialog(DeclarationDialog.ExportDone(finalized = s.declaration?.status == DeclarationStatus.FINALIZED))
                    } else _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(R.string.m11_exp_err_server))
                }
                second is AppResult.Failure -> onExportFailure(second.error)
                else -> _uiState.update { it.copy(isExporting = false) }
            }
        }
    }

    private fun export(pitReduction: Boolean = false, half: Int? = null) {
        val s = _uiState.value
        val id = s.declaration?.id ?: return
        val word = s.exportsAsWord
        if (!s.canView || !s.isOnline || s.isExporting || s.exportCoolingDown) return
        if (pitReduction && !s.exportsPitReductionForm) return
        _uiState.update { it.copy(isExporting = true) }
        viewModelScope.launch {
            when (val result = exportDeclaration(
                id, word || pitReduction, pitReduction,
                if (half == null && s.showsOverpaidChoice) s.overpaidAction.code else null, half
            )) {
                is AppResult.Success -> {
                    val shared = runCatching { exportSharer.save(result.data) }.getOrNull()
                    _uiState.update { it.copy(isExporting = false) }
                    if (shared != null) {
                        _uiEffect.send(TaxDeclarationUiEffect.ShareFile(shared))
                        if (word || pitReduction) setDialog(DeclarationDialog.ExportDone(finalized = s.declaration?.status == DeclarationStatus.FINALIZED))
                    } else _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(R.string.m11_exp_err_server))
                }
                is AppResult.Failure -> onExportFailure(result.error)
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onExportFailure(error: AppError) {
        val api = error as? AppError.Api
        _uiState.update { it.copy(isExporting = false) }
        when {
            api?.httpStatus == HTTP_RATE_LIMITED -> {
                startCooldown()
                _uiEffect.send(TaxDeclarationUiEffect.ExportRateLimited)
            }
            api?.code == ENTITLEMENT_REQUIRED -> _uiState.update { it.copy(exportNeedsUpgrade = true) }
            api?.code == TaxErrorCode.PERMISSION_DENIED -> _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(R.string.m11_exp_err_permission))
            api?.httpStatus == HTTP_NOT_FOUND -> _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(R.string.m11_exp_err_not_found))
            error is AppError.Network -> _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(R.string.m11_exp_err_network))
            else -> _uiEffect.send(TaxDeclarationUiEffect.ShowMessage(R.string.m11_exp_err_server))
        }
    }

    /** Sau 429 nút xuất mờ 3 giây rồi bấm lại được; không tự lặp. */
    private fun startCooldown() {
        _uiState.update { it.copy(exportCoolingDown = true) }
        viewModelScope.launch {
            delay(EXPORT_COOLDOWN_MS)
            _uiState.update { it.copy(exportCoolingDown = false) }
        }
    }

    private companion object {
        const val HTTP_NOT_FOUND = 404
        const val HTTP_RATE_LIMITED = 429
        const val ENTITLEMENT_REQUIRED = "ENTITLEMENT_REQUIRED"
    }
}
