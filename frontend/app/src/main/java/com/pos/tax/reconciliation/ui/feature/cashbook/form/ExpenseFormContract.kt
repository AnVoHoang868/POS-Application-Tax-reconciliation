package com.pos.tax.reconciliation.ui.feature.cashbook.form

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookAccountOption
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategory
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.PostedNotice
import kotlin.math.abs

/** Quy tắc thời điểm của phiếu (BR-M9-15, D-2, C-8). Thuần Kotlin để kiểm thử. */
object ExpenseTimeRules {
    /** Lùi tối đa 30 ngày lịch giờ Việt Nam. */
    const val MAX_BACK_DAYS = 30L

    /** Dưới 5 phút coi như "Bây giờ": không gửi `expense_time` (tránh lệch đồng hồ máy). */
    const val NOW_TOLERANCE_MS = 5 * 60 * 1000L

    /** 00:00 giờ Việt Nam của (hôm nay − 30 ngày). */
    fun earliestMillis(now: Long): Long = VnDate.fromMillis(now).plusDays(-MAX_BACK_DAYS).startMillis()

    fun isInRange(selected: Long, now: Long): Boolean = selected in earliestMillis(now)..now

    /** "Hôm qua": cùng giờ-phút hiện tại của ngày hôm qua (giờ VN), cắt về phút; luôn trong 30 ngày và không ở tương lai. */
    fun yesterdayAtNow(now: Long): Long = (now - VnDate.DAY_MS) / 60_000L * 60_000L

    /** Giá trị `expense_time` để gửi; null nghĩa là không gửi. */
    fun payloadTime(selected: Long?, now: Long): String? {
        if (selected == null) return null
        if (abs(now - selected) < NOW_TOLERANCE_MS) return null
        return IsoDate.fromMillis(selected)
    }
}

enum class FormSheet { CATEGORY, ACCOUNT, DATE_TIME }

/** Ô nhập để đưa tiêu điểm tới sau khi báo lỗi (thứ tự trên màn). */
enum class FormField { AMOUNT, CATEGORY, ACCOUNT, TIME, RECIPIENT, NOTE }

data class ExpenseFormUiState(
    val type: ExpenseType = ExpenseType.EXPENSE,
    /** Chỉ chữ số, tối đa 14. */
    val amountInput: String = "",
    val category: ExpenseCategory? = null,
    val account: CashbookAccountOption? = null,
    /** null = "Bây giờ". */
    val timeMillis: Long? = null,
    val recipient: String = "",
    val note: String = "",

    val categories: List<ExpenseCategory> = emptyList(),
    val categoriesState: LoadState = LoadState.Loading,
    val accounts: List<CashbookAccountOption> = emptyList(),
    val accountsState: LoadState = LoadState.Loading,

    val sheet: FormSheet? = null,
    val showConfirm: Boolean = false,
    val showDiscard: Boolean = false,

    val isSubmitting: Boolean = false,
    /** Sau lỗi mạng khi gửi: ô nhập chỉ đọc cho tới khi người dùng chọn Thử lại hoặc Sửa nội dung. */
    val inputsLocked: Boolean = false,
    val netError: Boolean = false,
    val isChecking: Boolean = false,
    val checkOffline: Boolean = false,

    @StringRes val amountError: Int? = null,
    @StringRes val categoryError: Int? = null,
    @StringRes val accountError: Int? = null,
    /** Viền ô tài khoản cũng báo lỗi khi thiếu số dư (không thêm chữ, không có số). */
    val accountHighlight: Boolean = false,
    @StringRes val timeError: Int? = null,
    @StringRes val recipientError: Int? = null,
    @StringRes val noteError: Int? = null,
    @StringRes val formErrorRes: Int? = null,
    val showDuplicateAction: Boolean = false,

    val isReadOnly: Boolean = false,
    val isOnline: Boolean = true,
    /** Có account.manage (ADMIN): mới hiện gợi ý "Tạo tài khoản ở mục Tài khoản & Sổ quỹ" (CR-M9-02). */
    val canManageAccounts: Boolean = false,
    /** can_manage_expense_categories do máy chủ trả: không có thì thay nút "Tạo danh mục" bằng gợi ý nhờ quản lý. */
    val canManageCategories: Boolean = false,
    /** Mốc "bây giờ" dùng cho giới hạn Date Picker; cập nhật khi mở bảng chọn thời điểm. */
    val nowMillis: Long = 0L
) {
    val amount: Long? get() = MoneyInput.parseValid(amountInput)
    val amountOverMax: Boolean get() = MoneyInput.isOverMax(amountInput)
    val listsLoading: Boolean
        get() = categoriesState == LoadState.Loading || accountsState == LoadState.Loading

    /** Việc còn thiếu đầu tiên (dòng gợi ý trên nút Lưu); null nếu đủ. */
    @get:StringRes
    val missingHint: Int?
        get() = when {
            amount == null -> R.string.m9_form_need_amount
            category == null -> R.string.m9_form_need_category
            account == null -> R.string.m9_form_need_account
            else -> null
        }

    /** Lý do nút Lưu mờ ngoài việc thiếu dữ liệu: gói chỉ đọc hoặc mất mạng (đã có biểu ngữ). */
    @get:StringRes
    val blockHint: Int?
        get() = when {
            isReadOnly -> R.string.m9_banner_read_only
            !isOnline -> R.string.m9_banner_offline
            else -> null
        }

    val hasAnyInput: Boolean
        get() = amountInput.isNotEmpty() || category != null || timeMillis != null ||
            recipient.isNotBlank() || note.isNotBlank()

    val canSubmit: Boolean
        get() = missingHint == null && !amountOverMax && !listsLoading && !isSubmitting && !inputsLocked &&
            !isReadOnly && isOnline
}

sealed interface ExpenseFormUiEvent {
    data class OnAmountChanged(val raw: String) : ExpenseFormUiEvent
    data object OnOpenCategorySheet : ExpenseFormUiEvent
    data class OnCategorySelected(val categoryId: String) : ExpenseFormUiEvent
    data object OnOpenAccountSheet : ExpenseFormUiEvent
    data class OnAccountSelected(val accountId: String) : ExpenseFormUiEvent
    data object OnOpenTimePicker : ExpenseFormUiEvent
    data class OnTimePicked(val millis: Long) : ExpenseFormUiEvent
    data object OnResetTime : ExpenseFormUiEvent
    /** Chip "Hôm qua": thời điểm = hôm qua, giờ-phút hiện tại. */
    data object OnPickYesterday : ExpenseFormUiEvent
    data object OnDismissSheet : ExpenseFormUiEvent
    data class OnRecipientChanged(val raw: String) : ExpenseFormUiEvent
    data class OnNoteChanged(val raw: String) : ExpenseFormUiEvent
    data object OnSubmitClicked : ExpenseFormUiEvent
    data object OnConfirmDismiss : ExpenseFormUiEvent
    data object OnConfirmSubmit : ExpenseFormUiEvent
    data object OnRetrySend : ExpenseFormUiEvent
    data object OnEditAfterNetError : ExpenseFormUiEvent
    data object OnBackPressed : ExpenseFormUiEvent
    data object OnDiscardConfirm : ExpenseFormUiEvent
    data object OnDiscardDismiss : ExpenseFormUiEvent
    data object OnRetryLoad : ExpenseFormUiEvent
    data object OnCreateCategoryClicked : ExpenseFormUiEvent
    data class OnCategoryCreated(val categoryId: String) : ExpenseFormUiEvent
    data object OnDuplicateAction : ExpenseFormUiEvent
    data class OnConnectivityChanged(val online: Boolean) : ExpenseFormUiEvent
}

sealed interface ExpenseFormUiEffect {
    /** Ghi thành công (201 hoặc 200 gửi lại): về danh sách và hiện Snackbar kèm "Xem". */
    data class Created(val notice: PostedNotice) : ExpenseFormUiEffect

    data object Close : ExpenseFormUiEffect
    data object NavigateToList : ExpenseFormUiEffect
    data class NavigateToCreateCategory(val type: ExpenseType) : ExpenseFormUiEffect
    data class FocusField(val field: FormField) : ExpenseFormUiEffect
}
