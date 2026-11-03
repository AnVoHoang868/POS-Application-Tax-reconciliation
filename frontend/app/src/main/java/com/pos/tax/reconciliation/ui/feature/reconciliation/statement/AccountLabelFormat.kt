package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

/** Định dạng thuần cho nhãn tài khoản: tên xuất hiện đúng một lần, chỉ 4 số cuối. */
object AccountLabelFormat {

    /** "Tên tài khoản · ******1234". [template] là `recon_common_account_masked` (`%1$s · ******%2$s`). */
    fun label(name: String, last4: String?, template: String): String =
        if (last4.isNullOrBlank()) name else String.format(template, name, last4)

    /**
     * Dòng phụ đặt dưới tên tài khoản (tên đã hiện ở dòng trên): "Ngân hàng · ******1234" khi có ngân hàng khác tên,
     * ngược lại chỉ "******1234"; không có 4 số cuối thì chỉ tên ngân hàng (nếu khác tên), không thì null.
     * [bankTemplate] là `recon_common_account_masked`, [last4Template] là `recon_common_account_last4` (`******%1$s`).
     */
    fun secondary(name: String, bankName: String?, last4: String?, bankTemplate: String, last4Template: String): String? {
        val bank = bankName?.takeIf { it.isNotBlank() && it.trim() != name.trim() }
        val digits = last4?.takeIf { it.isNotBlank() }
        return when {
            digits != null && bank != null -> String.format(bankTemplate, bank, digits)
            digits != null -> String.format(last4Template, digits)
            else -> bank
        }
    }
}
