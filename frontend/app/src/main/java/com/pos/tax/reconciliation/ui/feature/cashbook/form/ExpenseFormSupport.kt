package com.pos.tax.reconciliation.ui.feature.cashbook.form

import android.os.Parcelable
import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookErrorCode
import com.pos.tax.reconciliation.domain.model.cashbook.CreateExpenseParams
import com.pos.tax.reconciliation.ui.feature.cashbook.isUnknownOutcome
import com.pos.tax.reconciliation.ui.feature.cashbook.validationFields
import kotlinx.parcelize.Parcelize

/** Giới hạn nhập của form lập phiếu (một nơi cho ViewModel và giao diện). */
object ExpenseFormLimits {
    const val MAX_RECIPIENT = 255
    const val MAX_NOTE = 1000
    /** Hiện bộ đếm ký tự ghi chú từ ngưỡng này. */
    const val NOTE_COUNTER_FROM = 800
}

/** Payload đã gửi (không gồm id) ở dạng Parcelable để sống sót khi tiến trình bị thu hồi. */
@Parcelize
data class DraftPayload(
    val categoryId: String,
    val accountId: String,
    val amount: Long,
    val expenseTime: String?,
    val recipientName: String?,
    val description: String?
) : Parcelable {
    fun toParams(id: String) = CreateExpenseParams(id, categoryId, accountId, amount, expenseTime, recipientName, description)

    companion object {
        fun from(p: CreateExpenseParams) =
            DraftPayload(p.categoryId, p.accountId, p.amount, p.expenseTime, p.recipientName, p.description)
    }
}

/**
 * Bản nháp form lưu trong SavedStateHandle (CR-M9-01): sống sót khi tiến trình bị hệ thống thu hồi.
 * [inFlight] = đang gửi lúc bị thu hồi: kết quả không xác định nên khi khôi phục coi như mất kết nối khi gửi.
 */
@Parcelize
data class ExpenseFormDraft(
    val amountInput: String = "",
    val categoryId: String? = null,
    val accountId: String? = null,
    val timeMillis: Long? = null,
    val recipient: String = "",
    val note: String = "",
    val netError: Boolean = false,
    val inputsLocked: Boolean = false,
    val inFlight: Boolean = false,
    /** Đã có lần gửi không rõ kết quả: đổi nội dung vẫn giữ id (chống tạo hai phiếu). */
    val uncertain: Boolean = false,
    val lastPayload: DraftPayload? = null
) : Parcelable

/** Kết quả phân loại một lỗi khi gửi phiếu (thuần Kotlin, không phụ thuộc ViewModel). */
sealed interface SubmitFailure {
    /** Mất mạng, hết giờ, 5xx: chưa biết máy chủ đã ghi chưa. */
    data object UnknownOutcome : SubmitFailure

    /** Lỗi theo một ô; thông báo cố định, tuyệt đối không dùng `details` hay `message` của máy chủ. */
    data class Field(
        val field: FormField,
        @StringRes val res: Int,
        val highlightAccount: Boolean = false,
        val clearCategory: Boolean = false,
        val clearAccount: Boolean = false,
        val reloadLists: Boolean = false
    ) : SubmitFailure

    data class Validation(val fields: Set<FormField>, val generic: Boolean) : SubmitFailure
    data object NotFound : SubmitFailure
    data object Duplicate : SubmitFailure
    data object PermissionDenied : SubmitFailure
    data object ReadOnly : SubmitFailure
    data object Generic : SubmitFailure
}

/** Ánh xạ mã lỗi M9 sang vị trí hiển thị (thiết kế mục 4.7). */
object ExpenseSubmitErrorMapper {
    private val fieldNames = mapOf(
        "amount" to FormField.AMOUNT, "category_id" to FormField.CATEGORY, "account_id" to FormField.ACCOUNT,
        "expense_time" to FormField.TIME, "recipient_name" to FormField.RECIPIENT, "description" to FormField.NOTE
    )

    fun map(error: AppError): SubmitFailure {
        if (error.isUnknownOutcome()) return SubmitFailure.UnknownOutcome
        return when (error.apiCode) {
            CashbookErrorCode.AMOUNT_INVALID -> SubmitFailure.Field(FormField.AMOUNT, R.string.m9_form_err_amount_invalid)
            CashbookErrorCode.VALIDATION_FAILED -> {
                val names = error.validationFields()
                SubmitFailure.Validation(
                    fields = names.mapNotNull { fieldNames[it] }.toSet(),
                    generic = names.isEmpty() || names.any { it !in fieldNames }
                )
            }
            CashbookErrorCode.TIME_OUT_OF_RANGE -> SubmitFailure.Field(FormField.TIME, R.string.m9_form_err_time_range)
            CashbookErrorCode.CATEGORY_INACTIVE -> SubmitFailure.Field(
                FormField.CATEGORY, R.string.m9_form_err_category_inactive, clearCategory = true, reloadLists = true
            )
            CashbookErrorCode.ACCOUNT_CLOSED -> SubmitFailure.Field(
                FormField.ACCOUNT, R.string.m9_form_err_account_closed, clearAccount = true, reloadLists = true
            )
            // Không đọc details: thông báo cố định, không có số dư hay phần thiếu (BR-M9-14).
            CashbookErrorCode.BALANCE_INSUFFICIENT ->
                SubmitFailure.Field(FormField.AMOUNT, R.string.m9_form_err_balance, highlightAccount = true)
            CashbookErrorCode.NOT_FOUND -> SubmitFailure.NotFound
            CashbookErrorCode.DUPLICATE_REQUEST -> SubmitFailure.Duplicate
            CashbookErrorCode.PERMISSION_DENIED -> SubmitFailure.PermissionDenied
            CashbookErrorCode.SUBSCRIPTION_READ_ONLY -> SubmitFailure.ReadOnly
            else -> SubmitFailure.Generic
        }
    }
}

/** Payload gửi lên máy chủ từ nội dung form; null nếu còn thiếu. `expense_time` theo quy tắc "dưới 5 phút = Bây giờ". */
internal fun ExpenseFormUiState.toPayload(id: String, now: Long): CreateExpenseParams? {
    val amount = amount ?: return null
    val category = category ?: return null
    val account = account ?: return null
    return CreateExpenseParams(
        id = id,
        categoryId = category.id,
        accountId = account.id,
        amount = amount,
        expenseTime = ExpenseTimeRules.payloadTime(timeMillis, now),
        recipientName = com.pos.tax.reconciliation.core.util.TextInput.normalizeForSubmit(recipient),
        description = com.pos.tax.reconciliation.core.util.TextInput.trimmedOrNull(note)
    )
}

/** Gắn lỗi vào đúng ô theo [SubmitFailure.Field]. */
internal fun ExpenseFormUiState.withFieldError(f: SubmitFailure.Field): ExpenseFormUiState = when (f.field) {
    FormField.AMOUNT -> copy(amountError = f.res, accountHighlight = f.highlightAccount)
    FormField.CATEGORY -> copy(categoryError = f.res, category = if (f.clearCategory) null else category)
    FormField.ACCOUNT -> copy(accountError = f.res, account = if (f.clearAccount) null else account)
    FormField.TIME -> copy(timeError = f.res)
    FormField.RECIPIENT -> copy(recipientError = f.res)
    FormField.NOTE -> copy(noteError = f.res)
}

/** Áp bản nháp đã lưu lên trạng thái ban đầu. Đang gửi lúc bị thu hồi = kết quả không xác định, như mất mạng khi gửi. */
internal fun ExpenseFormUiState.restoreFrom(d: ExpenseFormDraft?): ExpenseFormUiState = if (d == null) this else copy(
    amountInput = d.amountInput,
    timeMillis = d.timeMillis,
    recipient = d.recipient,
    note = d.note,
    netError = d.netError || d.inFlight,
    inputsLocked = d.inputsLocked || d.inFlight
)

/** Chụp trạng thái form thành bản nháp; id danh mục/tài khoản chờ khôi phục được giữ cho tới khi danh sách tải xong. */
internal fun ExpenseFormUiState.toDraft(
    pendingCategoryId: String?,
    pendingAccountId: String?,
    uncertain: Boolean,
    lastPayload: CreateExpenseParams?
) = ExpenseFormDraft(
    amountInput = amountInput,
    categoryId = category?.id ?: pendingCategoryId,
    accountId = account?.id ?: pendingAccountId,
    timeMillis = timeMillis,
    recipient = recipient,
    note = note,
    netError = netError,
    inputsLocked = inputsLocked,
    inFlight = isSubmitting,
    uncertain = uncertain,
    lastPayload = lastPayload?.let { DraftPayload.from(it) }
)

/** Gắn lỗi VALIDATION_FAILED vào đúng các ô; trường lạ hoặc không nêu trường thì hiện khối lỗi chung. */
internal fun ExpenseFormUiState.withValidation(v: SubmitFailure.Validation): ExpenseFormUiState {
    var s = this
    v.fields.forEach { s = s.withFieldError(SubmitFailure.Field(it, R.string.m9_form_err_field_invalid)) }
    return if (v.fields.isEmpty() || v.generic) s.copy(formErrorRes = R.string.m9_form_err_validation_generic) else s
}
