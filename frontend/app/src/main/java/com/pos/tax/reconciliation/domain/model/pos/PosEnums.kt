package com.pos.tax.reconciliation.domain.model.pos

/** Phương thức thanh toán. Không có phương thức ghi nợ (BR-POS-03). */
enum class PaymentMethod(val code: String) {
    CASH("CASH"),
    VIETQR("VIETQR"),
    BANK_TRANSFER("BANK_TRANSFER"),
    CARD("CARD"),
    E_WALLET("E_WALLET");

    /** Xác nhận tức thì (hóa đơn hoàn tất ngay); ngược lại phải chờ xác nhận chuyển khoản. */
    val isInstant: Boolean get() = this == CASH || this == CARD || this == E_WALLET

    /** Khoản chuyển khoản có mã `transfer_code` và QR. */
    val isTransfer: Boolean get() = this == VIETQR || this == BANK_TRANSFER

    companion object {
        fun fromCode(code: String?): PaymentMethod =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: CASH
    }
}

enum class InvoiceStatus(val code: String) {
    PENDING_PAYMENT("PENDING_PAYMENT"),
    COMPLETED("COMPLETED"),
    CANCELLED("CANCELLED");

    companion object {
        fun fromCode(code: String?): InvoiceStatus =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: PENDING_PAYMENT
    }
}

enum class PaymentStatus(val code: String) {
    PENDING("PENDING"),
    CONFIRMED("CONFIRMED"),
    CANCELLED("CANCELLED"),
    EXPIRED("EXPIRED"),
    REFUNDED("REFUNDED");

    companion object {
        fun fromCode(code: String?): PaymentStatus =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: PENDING
    }
}

enum class InvoiceLineType(val code: String) {
    NORMAL("NORMAL"),
    COMBO_PARENT("COMBO_PARENT"),
    COMBO_CHILD("COMBO_CHILD");

    companion object {
        fun fromCode(code: String?): InvoiceLineType =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: NORMAL
    }
}

/** Tiền khách chuyển thừa so với khoản thanh toán (M10): chủ cửa hàng chưa xử lý / đã xử lý. */
enum class OverpaidStatus(val code: String) {
    UNHANDLED("UNHANDLED"),
    RESOLVED("RESOLVED");

    companion object {
        fun fromCode(code: String?): OverpaidStatus? = entries.firstOrNull { it.code.equals(code, ignoreCase = true) }
    }
}
