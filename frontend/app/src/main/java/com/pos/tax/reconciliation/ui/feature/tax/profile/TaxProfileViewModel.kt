package com.pos.tax.reconciliation.ui.feature.tax.profile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.domain.model.tax.TaxErrorCode
import com.pos.tax.reconciliation.domain.model.tax.TaxProfileUpdate
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxProfileUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.SaveTaxProfileUseCase
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_YEAR
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.currentTaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.taxAccessFlow
import com.pos.tax.reconciliation.ui.feature.tax.toTaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.toTaxMessageRes
import com.pos.tax.reconciliation.ui.feature.tax.validationFields
import com.pos.tax.reconciliation.ui.feature.tax.vnToday
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M11-S2: hồ sơ thuế của một năm. PUT thay toàn bộ nên luôn gửi đủ 7 trường; công tắc giảm VAT 20% không hiện cho
 * người dùng (cờ cấu hình backend đang tắt) và giá trị đã lưu được gửi lại nguyên vẹn. Giá trị lạ từ máy chủ ở
 * phương pháp hoặc kiểu tạm nộp chặn nút Lưu để không ghi đè giá trị thật.
 */
@HiltViewModel
class TaxProfileViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getProfile: GetTaxProfileUseCase,
    private val saveProfile: SaveTaxProfileUseCase
) : ViewModel() {

    private val year: Int = savedStateHandle.get<Int>(ARG_TAX_YEAR) ?: clock.vnToday().year

    private val _uiState = MutableStateFlow(
        TaxProfileUiState(year = year, today = clock.vnToday(), access = permissionChecker.currentTaxAccess())
    )
    val uiState: StateFlow<TaxProfileUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<TaxProfileUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var loadRequested = false

    init {
        viewModelScope.launch {
            permissionChecker.taxAccessFlow().collect { access -> onAccess(access) }
        }
    }

    private fun onAccess(access: TaxAccess) {
        _uiState.update { it.copy(access = access) }
        if (!access.permissionsLoaded) return
        if (!access.canView) {
            // Mất quyền: bỏ dữ liệu và cho phép tải lại khi có quyền trở lại.
            loadRequested = false
            loadJob?.cancel()
            _uiState.update { it.copy(isLoading = false, profile = null, draft = null) }
        } else if (!loadRequested) {
            load()
        }
    }

    private fun load() {
        loadRequested = true
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getProfile(year)) {
                is AppResult.Success -> {
                    val profile = result.data
                    // Bản nháp đã nhập (xoay màn hình, tiến trình bị thu hồi) được giữ nếu có.
                    val restored = savedStateHandle.get<ProfileDraft>(KEY_PROFILE_DRAFT)
                    _uiState.update {
                        it.copy(isLoading = false, profile = profile, draft = restored ?: TaxProfileRules.draftOf(profile))
                    }
                }
                is AppResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, loadError = result.error.toTaxLoadError())
                }
                AppResult.Loading -> Unit
            }
        }
    }

    fun onEvent(event: TaxProfileUiEvent) {
        when (event) {
            TaxProfileUiEvent.OnRetry -> if (_uiState.value.canView) load()
            is TaxProfileUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            is TaxProfileUiEvent.OnMethodSelected -> {
                edit { d, s -> if (s.methodFixed) d else d.copy(pitMethod = event.method) }
                _uiState.update { it.copy(methodErrorRes = null) }
            }
            is TaxProfileUiEvent.OnPriorRevenueChanged -> {
                val text = TaxProfileRules.sanitizeAmount(event.value)
                edit { d, _ -> d.copy(priorYearRevenue = text) }
                _uiState.update {
                    it.copy(priorErrorRes = if (TaxProfileRules.isOverMax(text)) R.string.m11_prof_err_amount_max else null)
                }
            }
            is TaxProfileUiEvent.OnStartDateChanged -> {
                edit { d, _ -> d.copy(businessStartDate = event.date) }
                _uiState.update { it.copy(startDateErrorRes = null) }
            }
            is TaxProfileUiEvent.OnLocationChanged -> {
                edit { d, _ -> d.copy(locationCode = TaxProfileRules.sanitizeLocation(event.value)) }
                _uiState.update { it.copy(locationErrorRes = null) }
            }
            is TaxProfileUiEvent.OnProvisionalModeSelected -> edit { d, _ -> d.copy(provisionalMode = event.mode) }
            is TaxProfileUiEvent.OnPitReductionChanged -> edit { d, _ -> d.copy(pitReductionEnabled = event.enabled) }
            TaxProfileUiEvent.OnSaveClick -> onSaveClick()
            TaxProfileUiEvent.OnConfirmSwitch -> {
                _uiState.update { it.copy(showSwitchConfirm = false) }
                save()
            }
            TaxProfileUiEvent.OnDismissSwitch -> _uiState.update { it.copy(showSwitchConfirm = false) }
            TaxProfileUiEvent.OnBackClick -> onBack()
            TaxProfileUiEvent.OnDiscardConfirm -> {
                savedStateHandle.remove<ProfileDraft>(KEY_PROFILE_DRAFT)
                _uiState.update { it.copy(showDiscardConfirm = false) }
                viewModelScope.launch { _uiEffect.send(TaxProfileUiEffect.Close) }
            }
            TaxProfileUiEvent.OnDiscardStay -> _uiState.update { it.copy(showDiscardConfirm = false) }
        }
    }

    private fun onBack() {
        val s = _uiState.value
        if (s.isDirty && s.editable && !s.isSaving) _uiState.update { it.copy(showDiscardConfirm = true) }
        else viewModelScope.launch { _uiEffect.send(TaxProfileUiEffect.Close) }
    }

    /** Sửa bản nháp (chỉ khi có quyền ghi) và lưu vào SavedStateHandle. */
    private fun edit(change: (ProfileDraft, TaxProfileUiState) -> ProfileDraft) {
        val s = _uiState.value
        val draft = s.draft ?: return
        if (!s.editable || s.isSaving) return
        val next = change(draft, s)
        savedStateHandle[KEY_PROFILE_DRAFT] = next
        _uiState.update { it.copy(draft = next) }
    }

    private fun onSaveClick() {
        val s = _uiState.value
        if (!s.canSave) return
        val original = s.profile ?: return
        val draft = s.draft ?: return
        if (TaxProfileRules.needsSwitchConfirm(original.pitMethod, draft.pitMethod)) {
            _uiState.update { it.copy(showSwitchConfirm = true) }
        } else {
            save()
        }
    }

    private fun save() {
        val s = _uiState.value
        val original = s.profile ?: return
        val draft = s.draft ?: return
        if (!s.canSave) return
        _uiState.update {
            it.copy(isSaving = true, methodErrorRes = null, priorErrorRes = null, locationErrorRes = null, startDateErrorRes = null)
        }
        viewModelScope.launch {
            val update = TaxProfileUpdate(
                pitMethod = draft.pitMethod,
                priorYearRevenue = TaxProfileRules.parseAmount(draft.priorYearRevenue),
                businessStartDate = draft.businessStartDate,
                locationCode = TaxProfileRules.locationForSubmit(draft.locationCode),
                provisionalMode = draft.provisionalMode,
                // Công tắc giảm VAT 20% không hiện cho người dùng: gửi lại đúng giá trị đã lưu.
                vatReductionEnabled = original.vatReductionEnabled,
                pitReductionEnabled = draft.pitReductionEnabled
            )
            when (val result = saveProfile(year, update)) {
                is AppResult.Success -> {
                    savedStateHandle.remove<ProfileDraft>(KEY_PROFILE_DRAFT)
                    _uiState.update {
                        it.copy(isSaving = false, profile = result.data, draft = TaxProfileRules.draftOf(result.data))
                    }
                    _uiEffect.send(TaxProfileUiEffect.Saved(year))
                }
                is AppResult.Failure -> onSaveFailure(result.error)
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onSaveFailure(error: AppError) {
        when ((error as? AppError.Api)?.code) {
            TaxErrorCode.TAX_METHOD_LOCKED -> _uiState.update {
                it.copy(isSaving = false, methodErrorRes = R.string.m11_prof_err_method_locked)
            }
            TaxErrorCode.VALIDATION_FAILED -> onValidationFailed(error)
            else -> {
                _uiState.update { it.copy(isSaving = false) }
                _uiEffect.send(TaxProfileUiEffect.ShowMessage(error.toTaxMessageRes()))
            }
        }
    }

    /** Gắn lỗi vào đúng ô theo tên trường rồi đưa con trỏ về ô lỗi đầu tiên; lỗi không gắn được thì báo chung. */
    private suspend fun onValidationFailed(error: AppError) {
        val fields = error.validationFields()
        _uiState.update {
            it.copy(
                isSaving = false,
                // Câu chung "Giá trị không hợp lệ": máy chủ không nói rõ lý do nên không đoán là "quá lớn".
                priorErrorRes = if (FIELD_PRIOR in fields) R.string.m11_prof_err_field else null,
                locationErrorRes = if (FIELD_LOCATION in fields) R.string.m11_prof_err_location else null,
                startDateErrorRes = if (FIELD_START_DATE in fields) R.string.m11_prof_err_field else null
            )
        }
        val first = when {
            FIELD_PRIOR in fields -> ProfileField.PRIOR_REVENUE
            FIELD_START_DATE in fields -> ProfileField.START_DATE
            FIELD_LOCATION in fields -> ProfileField.LOCATION
            else -> null
        }
        if (first != null) _uiEffect.send(TaxProfileUiEffect.FocusField(first))
        else _uiEffect.send(TaxProfileUiEffect.ShowMessage(R.string.m11_err_generic))
    }

    private companion object {
        const val FIELD_PRIOR = "prior_year_revenue"
        const val FIELD_LOCATION = "location_code"
        const val FIELD_START_DATE = "business_start_date"
    }
}
