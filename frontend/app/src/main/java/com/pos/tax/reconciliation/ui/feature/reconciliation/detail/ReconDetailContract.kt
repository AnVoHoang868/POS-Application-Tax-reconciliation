package com.pos.tax.reconciliation.ui.feature.reconciliation.detail

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.pos.tax.reconciliation.domain.model.reconciliation.PaymentSuggestion
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveAction
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconFailure
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue

/** Tên đối số của route `recon_todo/{reconciliationId}`: mã nội bộ, không đưa tên đối tác hay số tiền vào route. */
const val ARG_RECON_ID = "reconciliationId"

/** Giới hạn lý do xử lý (BR-M10-19): 5 đến 500 ký tự sau khi cắt hai đầu. */
const val NOTE_MIN_LENGTH = 5
const val NOTE_MAX_LENGTH = 500

enum class DetailLoad { LOADING, LOADED, ERROR, NOT_FOUND }

enum class CategoriesLoad { IDLE, LOADING, LOADED, ERROR }

/** Lý do đầu tiên khiến nút "Xử lý giao dịch" mờ (dòng gợi ý trên thanh đáy), theo thứ tự thiết kế 5.2. */
enum class ResolveHint { ACTION, SUGGESTION, CATEGORY, NOTE, OFFLINE, EXPIRED }

/** Danh mục thu khác (loại OTHER_INCOME, đang hoạt động) để chọn khi ghi nhận thu khác. */
@Immutable
data class IncomeCategoryOption(val id: String, val name: String)

/** Quy tắc nhập lý do, kiểm cả phía máy khách (thuần Kotlin để kiểm thử). */
object NoteRules {
    /** Chuỗi đã cắt hai đầu như máy chủ sẽ kiểm. */
    fun normalized(raw: String): String = raw.trim()

    fun isValid(raw: String): Boolean = normalized(raw).length in NOTE_MIN_LENGTH..NOTE_MAX_LENGTH

    /** Lọc ký tự điều khiển (giữ xuống dòng) và cắt còn [NOTE_MAX_LENGTH]. */
    fun sanitize(raw: String): String = com.pos.tax.reconciliation.core.util.TextInput.sanitizeMultiLine(raw, NOTE_MAX_LENGTH)
}

@Immutable
data class ReconDetailUiState(
    val permissionsLoaded: Boolean = false,
    val canUse: Boolean = false,
    val isReadOnly: Boolean = false,
    val isOnline: Boolean = true,
    val planUnsupported: Boolean = false,
    /** Được tạo danh mục thu khác ở M9 (nút "Tạo danh mục" khi chưa có danh mục nào). */
    val canCreateCategory: Boolean = false,

    val load: DetailLoad = DetailLoad.LOADING,
    val loadIssue: ReconIssue? = null,
    val detail: ReconDetail? = null,

    val selectedAction: ResolveAction? = null,
    val selectedPaymentId: String? = null,
    val selectedCategoryId: String? = null,
    val categories: List<IncomeCategoryOption> = emptyList(),
    val categoriesLoad: CategoriesLoad = CategoriesLoad.IDLE,
    val categorySheetOpen: Boolean = false,
    val note: String = "",
    val noteTouched: Boolean = false,

    val confirmOpen: Boolean = false,
    val submitting: Boolean = false,
    val discardPromptOpen: Boolean = false,

    /** Lỗi chặn đầu màn (RESOLUTION_NOT_ALLOWED, khóa bận, không tìm thấy khoản hoặc danh mục...). */
    val blockFailure: ReconFailure? = null,
    /** Lỗi ngay dưới danh sách gợi ý (khoản không còn chờ, thuộc tài khoản khác). */
    val suggestionIssue: ReconIssue? = null,
    /** Lỗi ngay dưới ô danh mục (danh mục ngừng dùng, không hợp lệ). */
    val categoryIssue: ReconIssue? = null,
    /** Máy chủ từ chối lý do (VALIDATION_FAILED trường note). */
    val noteServerError: Boolean = false,
    /** Mất mạng sau khi gửi: chưa rõ đã xử lý chưa, kiểm bằng GET, không tự gửi lại. */
    val unknownOutcome: Boolean = false,
    val rechecking: Boolean = false
) {
    val isHandled: Boolean get() = detail?.isHandled == true

    /** Hành động dựng được: CHỈ theo `allowed_actions` do máy chủ trả; đã xử lý thì rỗng. */
    val actions: List<ResolveAction> get() = if (isHandled) emptyList() else detail?.allowedActions.orEmpty()

    /** UNDERPAID mà máy chủ không cho COLLECT_REMAINDER (hóa đơn không còn chờ thanh toán): giải thích thay vì mời chọn. */
    val collectUnavailable: Boolean
        get() = detail?.let {
            !it.isHandled && it.result == ReconResult.UNDERPAID && ResolveAction.COLLECT_REMAINDER !in it.allowedActions
        } == true

    val noteValid: Boolean get() = NoteRules.isValid(note)
    val noteLength: Int get() = note.length

    /** Lỗi lý do: hiện khi đã chạm và chưa đạt, hoặc khi máy chủ từ chối. */
    val showNoteError: Boolean get() = (noteTouched && !noteValid) || noteServerError

    val selectedSuggestion: PaymentSuggestion?
        get() = detail?.suggestions?.firstOrNull { it.paymentId == selectedPaymentId }

    val selectedCategory: IncomeCategoryOption?
        get() = categories.firstOrNull { it.id == selectedCategoryId }

    /** Số tiền chuyển khác số cần thu của khoản đã chọn (cảnh báo vàng, G-8): (đã chuyển, cần thu). */
    val amountMismatch: Pair<Long, Long>?
        get() {
            if (selectedAction != ResolveAction.MATCH_TO_PAYMENT) return null
            val suggestion = selectedSuggestion ?: return null
            val amount = detail?.txn?.brief?.amount ?: return null
            return if (suggestion.paymentAmount != amount) amount to suggestion.paymentAmount else null
        }

    val resolveHint: ResolveHint?
        get() = when {
            selectedAction == null -> ResolveHint.ACTION
            selectedAction == ResolveAction.MATCH_TO_PAYMENT && selectedPaymentId == null -> ResolveHint.SUGGESTION
            selectedAction == ResolveAction.RECORD_OTHER_INCOME && selectedCategoryId == null -> ResolveHint.CATEGORY
            !noteValid -> ResolveHint.NOTE
            !isOnline -> ResolveHint.OFFLINE
            isReadOnly -> ResolveHint.EXPIRED
            else -> null
        }

    val canResolve: Boolean
        get() = load == DetailLoad.LOADED && canUse && !planUnsupported && !isHandled && !submitting &&
            !unknownOutcome && !rechecking && resolveHint == null

    /** Đã chọn hành động hoặc nhập lý do mà chưa xác nhận: Back phải hỏi "Bỏ thay đổi?". */
    val hasUnsavedChanges: Boolean get() = !isHandled && (selectedAction != null || note.isNotBlank())
}

sealed interface ReconDetailUiEvent {
    data object OnRetry : ReconDetailUiEvent
    data class OnActionSelected(val action: ResolveAction) : ReconDetailUiEvent
    data class OnSuggestionSelected(val paymentId: String) : ReconDetailUiEvent
    data object OnCategoryFieldClicked : ReconDetailUiEvent
    data class OnCategorySelected(val categoryId: String) : ReconDetailUiEvent
    data object OnDismissCategorySheet : ReconDetailUiEvent
    data object OnRetryCategories : ReconDetailUiEvent

    /** Danh mục vừa tạo ở M9 (trả về qua savedStateHandle): nạp lại danh sách và chọn sẵn. */
    data class OnCategoryCreated(val categoryId: String) : ReconDetailUiEvent
    data object OnCreateCategoryClicked : ReconDetailUiEvent
    data class OnNoteChanged(val text: String) : ReconDetailUiEvent
    data object OnNoteFocusLost : ReconDetailUiEvent

    /** Bấm "Xử lý giao dịch": kiểm đủ điều kiện rồi mở hộp xác nhận (chưa gửi gì). */
    data object OnResolveClicked : ReconDetailUiEvent
    data object OnConfirmDismissed : ReconDetailUiEvent

    /** Bấm xác nhận trong hộp: gửi một lần. Bỏ qua khi đang gửi (chống bấm đúp). */
    data object OnConfirmed : ReconDetailUiEvent

    /** "Kiểm tra lại" sau lỗi mạng khi gửi: GET lại chi tiết, không gửi lại tự động (BR-M10-20). */
    data object OnRecheck : ReconDetailUiEvent
    data object OnBackClicked : ReconDetailUiEvent
    data object OnDiscardConfirmed : ReconDetailUiEvent
    data object OnDiscardDismissed : ReconDetailUiEvent
    data class OnOpenInvoice(val invoiceId: String) : ReconDetailUiEvent
    data class OnConnectivityChanged(val online: Boolean) : ReconDetailUiEvent
}

sealed interface ReconDetailUiEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : ReconDetailUiEffect
    data object NavigateBack : ReconDetailUiEffect
    data class OpenInvoice(val invoiceId: String) : ReconDetailUiEffect

    /** Mở màn danh mục M9 (loại OTHER_INCOME) để tạo danh mục; quay lại chọn sẵn danh mục vừa tạo. */
    data object OpenCreateCategory : ReconDetailUiEffect

    /** Đặt tiêu điểm vào ô lý do sau khi chọn hành động (không đặt ngay khi mở màn). */
    data object FocusNote : ReconDetailUiEffect
}
