package com.pos.tax.reconciliation.ui.feature.tax.declarations

import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.tax.DeclarationSpecParams
import com.pos.tax.reconciliation.domain.model.tax.TaxErrorCode
import com.pos.tax.reconciliation.domain.model.tax.TaxNotApplicableReason
import com.pos.tax.reconciliation.domain.usecase.tax.CreateTaxDeclarationUseCase
import com.pos.tax.reconciliation.ui.feature.tax.detailString
import com.pos.tax.reconciliation.ui.feature.tax.toTaxMessageRes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Xử lý bảng "Lập tờ khai" (S3b): chọn kỳ, tạo bản nháp, xem thử và các lỗi theo mã. Tách khỏi
 * [TaxDeclarationListViewModel] để ViewModel chỉ lo danh sách. Dùng chung trạng thái và kênh hiệu ứng của ViewModel.
 */
internal class NewDeclarationSheetController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<TaxDeclarationListUiState>,
    private val effects: Channel<TaxDeclarationListUiEffect>,
    private val createDeclaration: CreateTaxDeclarationUseCase,
    /** Gọi khi đã lập được bản nháp: danh sách phải tải lại khi quay về. */
    private val onDraftSaved: () -> Unit,
    /** Cần biết phạm vi hỗ trợ của một năm (mở bảng, đổi năm); ViewModel tải tổng quan và ghi vào state. */
    private val onScopeNeeded: (Int) -> Unit
) {
    fun onEvent(event: SheetEvent) {
        when (event) {
            SheetEvent.Open -> open()
            SheetEvent.Dismiss -> dismiss()
            is SheetEvent.YearSelected -> {
                update { it.copy(year = event.year, error = null, type = null, quarter = null) }
                onScopeNeeded(event.year)
            }
            is SheetEvent.TypeSelected -> update { it.copy(type = event.type, error = null) }
            is SheetEvent.QuarterSelected -> update { it.copy(quarter = event.quarter, error = null) }
            SheetEvent.Create -> create()
            SheetEvent.Preview -> openPreview()
            is SheetEvent.OpenDeclaration -> closeThen(TaxDeclarationListUiEffect.NavigateToDeclaration(event.declarationId))
            is SheetEvent.OpenProfile -> closeThen(TaxDeclarationListUiEffect.NavigateToProfile(event.year))
        }
    }

    private fun open() {
        val s = state.value
        if (!s.bottomButtonEnabled) return
        state.update { it.copy(sheet = NewDeclarationSheetState(year = s.year)) }
        onScopeNeeded(s.year)
    }

    /** Đang gửi thì không đóng, tránh mất kết quả của lệnh đang chạy. */
    private fun dismiss() {
        if (state.value.sheet?.isBusy == true) return
        state.update { it.copy(sheet = null) }
    }

    private fun update(change: (NewDeclarationSheetState) -> NewDeclarationSheetState) {
        state.update { s -> s.sheet?.takeIf { !it.isBusy }?.let { s.copy(sheet = change(it)) } ?: s }
    }

    private fun closeThen(effect: TaxDeclarationListUiEffect) {
        state.update { it.copy(sheet = null) }
        scope.launch { effects.send(effect) }
    }

    /** Xem thử: không gọi API ở đây (màn S4 tự tính một lần); đóng bảng và mở màn xem thử. */
    private fun openPreview() {
        val s = state.value
        val sheet = s.sheet ?: return
        val type = sheet.type ?: return
        if (sheet.isBusy || !sheet.isComplete || !s.isOnline) return
        closeThen(TaxDeclarationListUiEffect.NavigateToPreview(sheet.year, type, sheet.periodNo))
    }

    /** Tạo (hoặc tính lại) bản nháp; cần quyền ghi, gói còn hạn và có mạng. */
    private fun create() {
        val s = state.value
        val sheet = s.sheet ?: return
        val type = sheet.type ?: return
        // Ngoài phạm vi hoặc loại không được phép (theo `available_types`) thì không có nút tạo.
        if (sheet.isBusy || !sheet.isComplete || !s.writeEnabled || !s.scopeOf(sheet.year).offers(type)) return
        val spec = DeclarationSpecParams(sheet.year, type, sheet.periodNo)
        state.update { it.copy(sheet = sheet.copy(action = NewDeclarationAction.Create, error = null)) }
        scope.launch {
            when (val result = createDeclaration(spec)) {
                is AppResult.Success -> {
                    onDraftSaved()
                    state.update { it.copy(sheet = null) }
                    // Thông báo "Đã tạo bản nháp" hiện ở S4 (qua tham số điều hướng), không phải ở danh sách.
                    val notice = if (result.data.created) DeclarationNotice.CREATED else DeclarationNotice.RECOMPUTED
                    result.data.declaration.id?.let { effects.send(TaxDeclarationListUiEffect.NavigateToDeclaration(it, notice)) }
                }
                is AppResult.Failure -> state.update { s2 ->
                    s2.copy(sheet = s2.sheet?.copy(action = NewDeclarationAction.None, error = errorOf(result.error, spec.taxYear)))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Mọi lỗi (kể cả 403 PERMISSION_DENIED) hiện trong bảng, không bằng Snackbar nằm sau bảng. */
    private fun errorOf(error: AppError, year: Int): NewDeclarationError = when ((error as? AppError.Api)?.code) {
        TaxErrorCode.TAX_DECLARATION_FINALIZED -> NewDeclarationError.Finalized(error.detailString("declaration_id"))
        TaxErrorCode.TAX_DRAFT_EXISTS -> NewDeclarationError.DraftExists(error.detailString("declaration_id"))
        TaxErrorCode.TAX_PROFILE_REQUIRED -> NewDeclarationError.ProfileRequired(year)
        TaxErrorCode.TAX_DECLARATION_NOT_APPLICABLE -> NewDeclarationError.NotApplicable(
            when (error.detailString("reason")) {
                TaxNotApplicableReason.NOT_PROFIT_BASED -> R.string.m11_new_err_not_profit
                TaxNotApplicableReason.REVENUE_ABOVE_EXEMPT -> R.string.m11_new_err_above_exempt
                else -> R.string.m11_new_err_not_applicable
            }
        )
        TaxErrorCode.TAX_OUT_OF_SCOPE -> NewDeclarationError.ScopeOut(error.detailString("reason"))
        TaxErrorCode.TAX_PROFIT_METHOD_UNSUPPORTED -> NewDeclarationError.ProfitUnsupported
        else -> NewDeclarationError.Message(error.toTaxMessageRes())
    }
}
