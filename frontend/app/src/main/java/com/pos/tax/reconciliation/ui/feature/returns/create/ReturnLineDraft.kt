package com.pos.tax.reconciliation.ui.feature.returns.create

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.toDecimal
import com.pos.tax.reconciliation.domain.model.returns.ReturnableLine
import java.math.BigDecimal
import java.math.RoundingMode

/** Bản nháp một dòng hàng người dùng đang chọn trả. Dòng combo kèm các thành phần để hiển thị. */
data class ReturnLineDraft(
    val line: ReturnableLine,
    val children: List<ReturnableLine>,
    val selected: Boolean,
    val quantityInput: String,
    val restock: Boolean = true,
    val reason: String = ""
) {
    val quantity: BigDecimal get() = quantityInput.toDecimal()

    /** Lỗi số lượng hiển thị dưới ô nhập; null nếu hợp lệ hoặc dòng chưa chọn. */
    @get:StringRes
    val quantityErrorRes: Int?
        get() = when {
            !selected -> null
            quantity.signum() <= 0 -> R.string.returns_err_qty_invalid
            quantity > line.returnableQuantity -> R.string.returns_err_qty_over
            else -> null
        }

    val isValid: Boolean get() = !selected || quantityErrorRes == null

    /** Tiền hoàn tạm tính theo tỷ lệ số lượng trên thành tiền của dòng; máy chủ mới là số chính thức. */
    val estimateAmount: Long
        get() = if (!selected || !isValid || line.quantity.signum() == 0) {
            0L
        } else {
            BigDecimal.valueOf(line.amount).multiply(quantity).divide(line.quantity, 0, RoundingMode.HALF_UP).toLong()
        }
}
