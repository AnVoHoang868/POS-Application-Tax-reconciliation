package com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.share.EinvoiceFileSharer
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFileKind
import com.pos.tax.reconciliation.domain.model.tax.RetryAction
import com.pos.tax.reconciliation.domain.usecase.tax.DownloadEinvoiceFileUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.AdjustInfoEinvoiceUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.ReplaceEinvoiceUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.RetryEinvoiceUseCase
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.currentTaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.ARG_EINVOICE_ID
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.FileError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.ReplaceError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.RetryError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.adjustMessageRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.messageRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.toReplaceError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.toRetryError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.toFileError
import com.pos.tax.reconciliation.ui.feature.tax.taxAccessFlow
import com.pos.tax.reconciliation.ui.feature.tax.toTaxLoadError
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

/** M11-E2: chi tiết hóa đơn điện tử, lịch sử gửi và thử lại (REQUEUED, DUE_NOW, NONE theo phản hồi máy chủ). */
@HiltViewModel
class TaxEinvoiceViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getEinvoice: GetEinvoiceUseCase,
    private val retryEinvoice: RetryEinvoiceUseCase,
    private val replaceEinvoice: ReplaceEinvoiceUseCase,
    private val adjustInfoEinvoice: AdjustInfoEinvoiceUseCase,
    private val downloadFile: DownloadEinvoiceFileUseCase,
    private val fileSharer: EinvoiceFileSharer
) : ViewModel() {

    private val einvoiceId: String = savedStateHandle.get<String>(ARG_EINVOICE_ID).orEmpty()

    private val _uiState = MutableStateFlow(
        TaxEinvoiceUiState(einvoiceId = einvoiceId, nowMillis = clock.nowMillis(), access = permissionChecker.currentTaxAccess())
    )
    val uiState: StateFlow<TaxEinvoiceUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<TaxEinvoiceUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var autoLoaded = false

    init {
        viewModelScope.launch { permissionChecker.taxAccessFlow().collect { onAccess(it) } }
    }

    private fun onAccess(access: TaxAccess) {
        _uiState.update { it.copy(access = access) }
        if (!access.permissionsLoaded) return
        if (!access.canView) {
            autoLoaded = false
            loadJob?.cancel()
            _uiState.update { it.copy(detail = null, isLoading = false) }
        } else if (!autoLoaded) {
            load(silent = false)
        }
    }

    fun onEvent(event: TaxEinvoiceUiEvent) {
        when (event) {
            TaxEinvoiceUiEvent.OnRetryLoad -> if (canCall()) load(silent = false)
            TaxEinvoiceUiEvent.OnRetrySend -> retry()
            TaxEinvoiceUiEvent.OnReplaceOpen -> openReplace()
            TaxEinvoiceUiEvent.OnReplaceDismiss -> _uiState.update { if (it.isReplacing) it else it.copy(replaceOpen = false) }
            is TaxEinvoiceUiEvent.OnReplaceTaxCodeChanged -> _uiState.update { it.copy(buyerTaxCode = event.value, replaceError = null, adjustError = null) }
            is TaxEinvoiceUiEvent.OnReplaceNameChanged -> _uiState.update { it.copy(buyerName = event.value, replaceError = null, adjustError = null) }
            is TaxEinvoiceUiEvent.OnReplaceAddressChanged -> _uiState.update { it.copy(buyerAddress = event.value, replaceError = null, adjustError = null) }
            is TaxEinvoiceUiEvent.OnReplaceEmailChanged -> _uiState.update { it.copy(buyerEmail = event.value, replaceError = null, adjustError = null) }
            is TaxEinvoiceUiEvent.OnReplaceTypeChanged -> _uiState.update { it.copy(buyerType = event.value, replaceError = null, adjustError = null) }
            is TaxEinvoiceUiEvent.OnReplaceContactNameChanged -> _uiState.update { it.copy(buyerContactName = event.value, replaceError = null, adjustError = null) }
            is TaxEinvoiceUiEvent.OnReplacePhoneChanged -> _uiState.update { it.copy(buyerPhone = event.value, replaceError = null, adjustError = null) }
            TaxEinvoiceUiEvent.OnReplaceConfirm -> replace()
            TaxEinvoiceUiEvent.OnAdjustOpen -> openAdjust()
            TaxEinvoiceUiEvent.OnAdjustDismiss -> _uiState.update { if (it.isAdjusting) it else it.copy(adjustOpen = false) }
            is TaxEinvoiceUiEvent.OnAdjustNoteChanged -> _uiState.update { it.copy(adjustNote = event.value, adjustError = null) }
            TaxEinvoiceUiEvent.OnAdjustConfirm -> adjust()
            is TaxEinvoiceUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            TaxEinvoiceUiEvent.OnToggleHistory -> _uiState.update { it.copy(historyExpanded = !it.historyExpanded) }
            is TaxEinvoiceUiEvent.OnDownloadFile -> download(event.kind)
            TaxEinvoiceUiEvent.OnOpenOriginal -> _uiState.value.detail?.einvoice?.originalId?.let { emit(TaxEinvoiceUiEffect.NavigateToEinvoice(it)) }
            TaxEinvoiceUiEvent.OnOpenInvoice -> _uiState.value.detail?.einvoice?.invoiceId?.takeIf { it.isNotBlank() }
                ?.let { emit(TaxEinvoiceUiEffect.NavigateToInvoice(it)) }
            TaxEinvoiceUiEvent.OnOpenReturn -> _uiState.value.detail?.einvoice?.returnOrderId?.let { emit(TaxEinvoiceUiEffect.NavigateToReturn(it)) }
            is TaxEinvoiceUiEvent.OnCopy -> emit(TaxEinvoiceUiEffect.CopyText(event.text))
            TaxEinvoiceUiEvent.OnBack -> emit(TaxEinvoiceUiEffect.NavigateBack)
        }
    }

    private fun emit(effect: TaxEinvoiceUiEffect) {
        viewModelScope.launch { _uiEffect.send(effect) }
    }

    private fun canCall(): Boolean = _uiState.value.let { it.access.permissionsLoaded && it.canView } && einvoiceId.isNotBlank()

    /** Tải chi tiết. [silent] giữ nội dung đang hiện (sau khi thử lại); lỗi khi silent không thay bằng khối lỗi. */
    private fun load(silent: Boolean) {
        if (!canCall()) return
        autoLoaded = true
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (!silent) _uiState.update { it.copy(isLoading = true, loadError = null, notFound = false) }
            when (val result = getEinvoice(einvoiceId)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(detail = result.data, isLoading = false, loadError = null, notFound = false, nowMillis = clock.nowMillis())
                }
                is AppResult.Failure -> _uiState.update {
                    when {
                        silent && it.detail != null -> it.copy(isLoading = false)
                        result.error.isNotFound() -> it.copy(isLoading = false, notFound = true, detail = null)
                        else -> it.copy(isLoading = false, loadError = result.error.toTaxLoadError())
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Gửi lại. Chặn bấm đúp bằng [TaxEinvoiceUiState.isRetrying]; máy chủ cũng chống lặp và giới hạn 6 lần/giờ. */
    private fun retry() {
        val s = _uiState.value
        if (!s.retryEnabled) return
        _uiState.update { it.copy(isRetrying = true, retryError = null, retryNone = false) }
        viewModelScope.launch {
            when (val result = retryEinvoice(einvoiceId)) {
                is AppResult.Success -> onRetried(result.data)
                is AppResult.Failure -> onRetryFailed(result.error.toRetryError())
                AppResult.Loading -> Unit
            }
        }
    }

    private fun openReplace() {
        if (!_uiState.value.canOpenReplace) return
        _uiState.update {
            it.withBuyerFilled().copy(
                replaceOpen = true, replaceError = null, replaceId = it.replaceId.ifEmpty { UuidV7.generate(clock.nowMillis()) }
            )
        }
    }

    /**
     * Lập hóa đơn thay thế. [TaxEinvoiceUiState.replaceId] là khóa chống lặp: bấm lại sau khi mất mạng gửi cùng mã nên máy
     * chủ trả về bản đã tạo, không tạo bản thứ hai.
     */
    private fun replace() {
        val s = _uiState.value
        if (!s.replaceEnabled) return
        _uiState.update { it.copy(isReplacing = true, replaceError = null) }
        viewModelScope.launch {
            when (val result = replaceEinvoice(einvoiceId, s.replaceId, s.replaceBuyer())) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isReplacing = false, replaceOpen = false, replaceId = "",
                            buyerTaxCode = "", buyerName = "", buyerAddress = "", buyerEmail = "",
                            buyerType = BUYER_COMPANY, buyerContactName = "", buyerPhone = ""
                        )
                    }
                    _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_replace_done))
                    _uiEffect.send(TaxEinvoiceUiEffect.NavigateToEinvoice(result.data.einvoice.id))
                }
                is AppResult.Failure -> onReplaceFailed(result.error.toReplaceError())
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onReplaceFailed(error: ReplaceError) {
        _uiState.update { it.copy(isReplacing = false) }
        when (error) {
            ReplaceError.NotAllowed -> {
                // Trạng thái đã đổi (đã có bản thay thế, đơn đã trả hàng...): đóng bảng, báo và tải lại chi tiết.
                _uiState.update { it.copy(replaceOpen = false, replaceId = "") }
                _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(error.messageRes()))
                load(silent = true)
            }
            ReplaceError.NotFound -> _uiState.update { it.copy(replaceOpen = false, notFound = true, detail = null) }
            // Mã đã gắn với nội dung khác: sinh mã mới để lần bấm sau không bị từ chối.
            ReplaceError.Duplicate -> _uiState.update { it.copy(replaceError = error, replaceId = UuidV7.generate(clock.nowMillis())) }
            else -> _uiState.update { it.copy(replaceError = error) }
        }
    }

    private fun openAdjust() {
        if (!_uiState.value.canOpenAdjust) return
        _uiState.update {
            it.withBuyerFilled().copy(
                adjustOpen = true, adjustError = null, adjustId = it.adjustId.ifEmpty { UuidV7.generate(clock.nowMillis()) },
                adjustNote = it.adjustNote.ifBlank { DEFAULT_ADJUST_NOTE }
            )
        }
    }

    /**
     * Lập hóa đơn điều chỉnh thông tin. [TaxEinvoiceUiState.adjustId] là khóa chống lặp, như ở thay thế: bấm lại sau khi mất
     * mạng gửi cùng mã nên máy chủ trả về bản đã tạo.
     */
    private fun adjust() {
        val s = _uiState.value
        val buyer = s.replaceBuyer()
        if (!s.adjustEnabled || buyer == null) return
        _uiState.update { it.copy(isAdjusting = true, adjustError = null) }
        viewModelScope.launch {
            when (val result = adjustInfoEinvoice(einvoiceId, s.adjustId, buyer, s.adjustNote.trim())) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isAdjusting = false, adjustOpen = false, adjustId = "", adjustNote = "",
                            buyerTaxCode = "", buyerName = "", buyerAddress = "", buyerEmail = "",
                            buyerType = BUYER_COMPANY, buyerContactName = "", buyerPhone = ""
                        )
                    }
                    _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_adjust_done))
                    _uiEffect.send(TaxEinvoiceUiEffect.NavigateToEinvoice(result.data.einvoice.id))
                }
                is AppResult.Failure -> onAdjustFailed(result.error.toReplaceError())
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onAdjustFailed(error: ReplaceError) {
        _uiState.update { it.copy(isAdjusting = false) }
        when (error) {
            ReplaceError.NotAllowed -> {
                // Trạng thái đã đổi (đã thay thế, đang có điều chỉnh chờ...): đóng bảng, báo và tải lại chi tiết.
                _uiState.update { it.copy(adjustOpen = false, adjustId = "") }
                _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(error.adjustMessageRes()))
                load(silent = true)
            }
            ReplaceError.NotFound -> _uiState.update { it.copy(adjustOpen = false, notFound = true, detail = null) }
            ReplaceError.Duplicate -> _uiState.update { it.copy(adjustError = error, adjustId = UuidV7.generate(clock.nowMillis())) }
            else -> _uiState.update { it.copy(adjustError = error) }
        }
    }

    private suspend fun onRetried(action: RetryAction) {
        _uiState.update { it.copy(isRetrying = false) }
        when (action) {
            RetryAction.REQUEUED -> {
                _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_retry_requeued))
                load(silent = true)
            }
            RetryAction.RECOVERED -> {
                // SePay đã phát hành rồi: chỉ ghi nhận, không gửi lại.
                _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_retry_recovered))
                load(silent = true)
            }
            RetryAction.DUE_NOW -> {
                _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_retry_due_now))
                load(silent = true)
            }
            RetryAction.NONE -> {
                // Không đổi gì: giải thích và khóa nút 3 giây để khỏi bấm dồn.
                _uiState.update { it.copy(retryNone = true, retryCooldown = true) }
                viewModelScope.launch {
                    delay(RETRY_COOLDOWN_MS)
                    _uiState.update { it.copy(retryCooldown = false) }
                }
            }
        }
    }

    private suspend fun onRetryFailed(error: RetryError) {
        _uiState.update { it.copy(isRetrying = false) }
        when (error) {
            RetryError.NotRegistered -> _uiState.update { it.copy(retryError = RetryError.NotRegistered) }
            RetryError.NotAllowed -> {
                _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_err_not_allowed))
                load(silent = true)
            }
            RetryError.NotFound -> _uiState.update { it.copy(notFound = true, detail = null) }
            RetryError.OutcomeUnknown -> {
                _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_err_outcome_unknown))
                load(silent = true)
            }
            RetryError.ProviderUnavailable -> _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_err_provider_unavailable))
            RetryError.Network -> _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_err_network))
            RetryError.PermissionDenied -> _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_permission_denied_snack))
            RetryError.Generic -> _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_retry_failed))
        }
    }

    /**
     * Tải PDF/XML qua máy chủ rồi mở bảng chia sẻ. Chặn bấm đúp bằng [TaxEinvoiceUiState.downloadingKind]; nội dung
     * tệp không được ghi log. Lỗi `EINVOICE_FILE_UNAVAILABLE` tải lại chi tiết để nút biến mất.
     */
    private fun download(kind: EinvoiceFileKind) {
        if (!_uiState.value.downloadEnabled) return
        _uiState.update { it.copy(downloadingKind = kind) }
        viewModelScope.launch {
            when (val result = downloadFile(einvoiceId, kind)) {
                is AppResult.Success -> {
                    val shared = runCatching { fileSharer.save(result.data) }.getOrNull()
                    _uiState.update { it.copy(downloadingKind = null) }
                    if (shared != null) _uiEffect.send(TaxEinvoiceUiEffect.ShareFile(shared))
                    else _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_file_err_generic))
                }
                is AppResult.Failure -> onDownloadFailed(result.error.toFileError())
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onDownloadFailed(error: FileError) {
        _uiState.update { it.copy(downloadingKind = null) }
        _uiEffect.send(TaxEinvoiceUiEffect.ShowMessage(error.messageRes()))
        if (error == FileError.Unavailable) load(silent = true)
    }

    private fun AppError.isNotFound(): Boolean = this is AppError.Api && httpStatus == HTTP_NOT_FOUND

    private companion object {
        const val RETRY_COOLDOWN_MS = 3_000L
        const val HTTP_NOT_FOUND = 404
    }
}

/** Fills the empty buyer form with the buyer of the document last sent, so only the wrong boxes need typing. */
private fun TaxEinvoiceUiState.withBuyerFilled(): TaxEinvoiceUiState {
    val buyer = detail?.buyer
    if (buyer == null || !buyerBlank) return this
    return copy(
        buyerType = buyer.type, buyerName = buyer.name, buyerContactName = buyer.contactName.orEmpty(),
        buyerTaxCode = buyer.taxCode.orEmpty(), buyerAddress = buyer.address.orEmpty(), buyerEmail = buyer.email.orEmpty(),
        buyerPhone = buyer.phone.orEmpty()
    )
}
