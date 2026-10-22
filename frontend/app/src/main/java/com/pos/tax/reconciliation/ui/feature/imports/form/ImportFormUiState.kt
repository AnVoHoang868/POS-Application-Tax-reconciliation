package com.pos.tax.reconciliation.ui.feature.imports.form

import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.supplier.Supplier
import com.pos.tax.reconciliation.ui.common.FieldError

data class ImportFormUiState(
    /** import.create: được lập phiếu. */
    val canWrite: Boolean = false,
    /** product.write: được tạo nhanh sản phẩm mới ngay trong phiếu. */
    val canQuickAdd: Boolean = false,
    val supplier: Supplier? = null,
    val lines: List<ImportFormLine> = emptyList(),
    val payMode: PayMode = PayMode.NONE,
    /** Chỉ chữ số; dùng khi [payMode] = CUSTOM. */
    val customPaid: String = "",
    val accounts: List<Account> = emptyList(),
    val accountId: String? = null,
    /** Mốc ngày của DatePicker. */
    val dueDateMillis: Long? = null,
    val importDateMillis: Long? = null,
    val note: String = "",
    val optionsExpanded: Boolean = false,
    val sheet: ImportFormSheet = ImportFormSheet.None,
    /** Khóa của dòng đang chờ xác nhận xóa. */
    val confirmRemoveKey: String? = null,
    val showReview: Boolean = false,
    val isSaving: Boolean = false,
    val supplierError: FieldError? = null,
    val accountError: FieldError? = null,
    val dueDateError: FieldError? = null,
    val importDateError: FieldError? = null,
    /** Dòng bị máy chủ từ chối khi lưu: tô đỏ dòng và nói rõ lý do. */
    val lineError: ImportLineError? = null
) {
    /** Đã nhập gì đó: thoát lúc này sẽ mất nội dung nên phải hỏi lại. */
    val hasUnsavedChanges: Boolean
        get() = supplier != null || lines.isNotEmpty() || note.isNotBlank() ||
            dueDateMillis != null || importDateMillis != null

    val totalAmount: Long get() = lines.sumOf { it.amount }

    val paidAmount: Long
        get() = when (payMode) {
            PayMode.NONE -> 0L
            PayMode.HALF -> totalAmount / 2
            PayMode.FULL -> totalAmount
            PayMode.CUSTOM -> customPaid.toLongOrNull() ?: 0L
        }

    val debtAmount: Long get() = (totalAmount - paidAmount).coerceAtLeast(0L)
    val paidExceedsTotal: Boolean get() = paidAmount > totalAmount
    val needsAccount: Boolean get() = paidAmount > 0
    val selectedAccount: Account? get() = accounts.firstOrNull { it.id == accountId }

    /** Số dư tài khoản chi không đủ (trừ tài khoản cho phép âm). Chặn trước khi gửi máy chủ. */
    val insufficientBalance: Boolean
        get() = needsAccount && selectedAccount?.let { !it.allowNegative && paidAmount > it.currentBalance } == true

    val totalQuantity: Double get() = lines.sumOf { it.quantity }

    val canReview: Boolean
        get() = canWrite && !isSaving && supplier != null && lines.isNotEmpty() &&
            !paidExceedsTotal && (!needsAccount || (accountId != null && !insufficientBalance)) &&
            dueDateError == null && importDateError == null
}

/** Lỗi gắn với một dòng hàng: [key] là khóa dòng, thông điệp dựng từ [resId] và [args]. */
data class ImportLineError(
    val key: String,
    @androidx.annotation.StringRes val resId: Int,
    val args: List<Any> = emptyList()
)
