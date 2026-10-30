package com.pos.tax.reconciliation.ui.feature.account.components

import com.pos.tax.reconciliation.R
import org.junit.Assert.assertEquals
import org.junit.Test

/** Trình bày loại giao dịch sổ cái: nhãn theo loại, đối ứng hủy phiếu theo ref_type, tiền chi trung tính. */
class AccountStyleTest {

    @Test
    fun `phieu chi va phieu thu khac nhan ra theo ca ten so cai va ten DB`() {
        assertEquals(TxnPresentation(R.string.m1_acc_txn_expense_out, TxnTone.Out, TxnKind.EXPENSE_OUT), txnPresentation("EXPENSE_OUT", -100))
        assertEquals(TxnPresentation(R.string.m1_acc_txn_expense_out, TxnTone.Out, TxnKind.EXPENSE_OUT), txnPresentation("EXPENSE", -100))
        assertEquals(TxnPresentation(R.string.m1_acc_txn_income_in, TxnTone.In, TxnKind.INCOME_IN), txnPresentation("INCOME_IN", 100))
        assertEquals(TxnPresentation(R.string.m1_acc_txn_income_in, TxnTone.In, TxnKind.INCOME_IN), txnPresentation("OTHER_INCOME", 100))
    }

    @Test
    fun `dong doi ung huy phieu giu txn_type goc nhung ref_type EXPENSE_VOID`() {
        // Hủy phiếu chi: dòng đối ứng là tiền vào, vẫn txn_type EXPENSE_OUT.
        assertEquals(TxnPresentation(R.string.m9_txn_reversal, TxnTone.Reversal, TxnKind.REVERSAL), txnPresentation("EXPENSE_OUT", 1_500_000, "EXPENSE_VOID"))
        assertEquals(TxnPresentation(R.string.m9_txn_reversal, TxnTone.Reversal, TxnKind.REVERSAL), txnPresentation("INCOME_IN", -300_000, "EXPENSE_VOID"))
    }

    @Test
    fun `tien ra la sac thai trung tinh khong phai mau loi, tien vao la thanh cong`() {
        // Đỏ chỉ dành cho lỗi, xóa, hủy (C-7): không có tone Error cho tiền ra.
        assertEquals(TxnTone.Out, txnPresentation("PAYMENT_IN", -1).tone)
        assertEquals(TxnTone.Out, txnPresentation("SUPPLIER_PAYMENT_OUT", -5_000).tone)
        assertEquals(TxnTone.In, txnPresentation("PAYMENT_IN", 5_000).tone)
        assertEquals(TxnTone.In, txnPresentation("OPENING", 0).tone)
    }

    @Test
    fun `loai la dung nhan chung va chieu theo dau`() {
        assertEquals(TxnPresentation(R.string.acc_ui_ledger_unknown_type, TxnTone.In), txnPresentation("FUTURE_TYPE", 10))
        assertEquals(TxnPresentation(R.string.acc_ui_ledger_unknown_type, TxnTone.Out), txnPresentation("FUTURE_TYPE", -10))
    }

    @Test
    fun `chin loai giao dich cu van dung nhan`() {
        val expected = mapOf(
            "OPENING" to R.string.m1_acc_txn_opening, "ADJUSTMENT" to R.string.m1_acc_txn_adjustment,
            "TRANSFER_IN" to R.string.m1_acc_txn_transfer_in, "TRANSFER_OUT" to R.string.m1_acc_txn_transfer_out,
            "PAYMENT_IN" to R.string.m1_acc_txn_payment_in, "REFUND_OUT" to R.string.m1_acc_txn_refund_out,
            "SUPPLIER_PAYMENT_OUT" to R.string.m1_acc_txn_supplier_payment_out
        )
        expected.forEach { (type, res) -> assertEquals(type, res, txnPresentation(type, 1).labelRes) }
    }
}
