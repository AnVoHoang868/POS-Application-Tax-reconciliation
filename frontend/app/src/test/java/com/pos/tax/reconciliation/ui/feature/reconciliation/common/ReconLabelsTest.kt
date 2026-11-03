package com.pos.tax.reconciliation.ui.feature.reconciliation.common

import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nhãn, kiểu hiển thị, định dạng tiền và ngày của M10 (thuần Kotlin). */
class ReconLabelsTest {

    @Test
    fun `UNMATCHED trung tinh dam khong do, da khop xanh, thieu thua vang`() {
        assertEquals(ResultStyle.STRONG_NEUTRAL, ReconLabels.resultStyle(ReconResult.UNMATCHED))
        assertEquals(ResultStyle.SUCCESS, ReconLabels.resultStyle(ReconResult.MATCHED))
        assertEquals(ResultStyle.SUCCESS, ReconLabels.resultStyle(ReconResult.MANUAL_CONFIRMED))
        assertEquals(ResultStyle.WARNING, ReconLabels.resultStyle(ReconResult.UNDERPAID))
        assertEquals(ResultStyle.WARNING, ReconLabels.resultStyle(ReconResult.OVERPAID))
        assertEquals(ResultStyle.NEUTRAL, ReconResult.DUPLICATE.let { ReconLabels.resultStyle(it) })
        assertEquals(ResultStyle.NEUTRAL, ReconLabels.resultStyle(ReconResult.UNKNOWN))
    }

    @Test
    fun `moi ket qua va hanh dong co nhan chu rieng`() {
        val results = ReconResult.entries.map { ReconLabels.resultRes(it) }
        assertEquals(results.size, results.toSet().size)
        assertEquals(R.string.recon_result_unmatched, ReconLabels.resultRes(ReconResult.UNMATCHED))
        val actions = ResolveAction.entries.map { ReconLabels.actionRes(it) }
        assertEquals(actions.size, actions.toSet().size)
        val descriptions = ResolveAction.entries.map { ReconLabels.actionDescRes(it) }
        assertEquals(descriptions.size, descriptions.toSet().size)
    }

    @Test
    fun `ly do chua khop theo ma, ma la thi khong hien ma tho`() {
        assertEquals(R.string.recon_reason_no_code, ReconLabels.reasonRes("NO_CODE"))
        assertEquals(R.string.recon_reason_expired_payment, ReconLabels.reasonRes("expired_payment"))
        assertEquals(R.string.recon_reason_multiple_codes, ReconLabels.reasonRes("MULTIPLE_CODES"))
        assertEquals(R.string.recon_reason_ambiguous_code, ReconLabels.reasonRes("AMBIGUOUS_CODE"))
        assertEquals(R.string.recon_reason_not_pending, ReconLabels.reasonRes("NOT_PENDING"))
        assertEquals(R.string.recon_reason_account_mismatch, ReconLabels.reasonRes("ACCOUNT_MISMATCH"))
        assertEquals(R.string.recon_reason_already_settled, ReconLabels.reasonRes("ALREADY_SETTLED"))
        assertNull(ReconLabels.reasonRes("MA_MOI"))
        assertNull(ReconLabels.reasonRes(null))
    }

    @Test
    fun `nhan phu chi cho het han, ma khong ro va nhieu ma`() {
        assertEquals(R.string.recon_badge_expired_payment, ReconLabels.reasonBadgeRes("EXPIRED_PAYMENT"))
        assertEquals(R.string.recon_badge_ambiguous_code, ReconLabels.reasonBadgeRes("AMBIGUOUS_CODE"))
        assertEquals(R.string.recon_badge_multiple_codes, ReconLabels.reasonBadgeRes("MULTIPLE_CODES"))
        assertNull(ReconLabels.reasonBadgeRes("NO_CODE"))
    }

    @Test
    fun `moi loi co chuoi rieng, khong dung chung thong bao may chu`() {
        val ids = ReconIssue.entries.map { ReconLabels.issueRes(it) }
        // ENTITLEMENT, SUBSCRIPTION, PERMISSION có chuỗi dùng chung với khối trạng thái; các mã resolve phải khác nhau.
        val resolveIssues = listOf(
            ReconIssue.ALREADY_RESOLVED, ReconIssue.NOT_ALLOWED, ReconIssue.AMOUNT_MISMATCH, ReconIssue.PAYMENT_ACCOUNT_MISMATCH,
            ReconIssue.INVOICE_NOT_PENDING, ReconIssue.PAYMENT_NOT_PENDING, ReconIssue.CATEGORY_INACTIVE, ReconIssue.LOCK_TIMEOUT
        ).map { ReconLabels.issueRes(it) }
        assertEquals(resolveIssues.size, resolveIssues.toSet().size)
        assertTrue(ids.all { it != 0 })
    }

    @Test
    fun `trang thai hoa don`() {
        assertEquals(R.string.recon_invoice_pending_payment, ReconLabels.invoiceStatusRes("PENDING_PAYMENT"))
        assertEquals(R.string.recon_invoice_completed, ReconLabels.invoiceStatusRes("completed"))
        assertNull(ReconLabels.invoiceStatusRes("LA"))
        assertNull(ReconLabels.invoiceStatusRes(null))
    }

    @Test
    fun `tien co dau cong khi la tien vao va cham ngan cach nghin`() {
        assertEquals("+279.000 đ", ReconFormat.signedMoney(279_000))
        assertEquals("-20.000 đ", ReconFormat.signedMoney(-20_000))
        assertEquals("0 đ", ReconFormat.signedMoney(0))
        assertEquals("1.409.651 đ", ReconFormat.money(1_409_651))
    }

    @Test
    fun `gio hien thi theo gio Viet Nam khong theo mui gio may`() {
        assertEquals("05/10/2026 09:12", ReconFormat.dateTime("2026-10-05T09:12:33+07:00"))
        assertEquals("05/10/2026 09:12", ReconFormat.dateTime("2026-10-05T02:12:33Z"))
        assertEquals("09:12", ReconFormat.time("2026-10-05T02:12:33Z"))
        assertEquals("", ReconFormat.dateTime("khong phai ngay"))
        assertEquals("", ReconFormat.dateTime(null))
    }

    @Test
    fun `so ngay truoc tinh theo ngay lich gio Viet Nam, khong am`() {
        // Hiện tại: 2026-11-03T05:00 giờ VN (= 2026-11-02T22:00Z).
        val now = com.pos.tax.reconciliation.core.util.IsoDate.toMillis("2026-11-02T22:00:00Z")!!
        assertEquals(0, ReconFormat.daysSince("2026-11-03T00:30:00+07:00", now))
        assertEquals(1, ReconFormat.daysSince("2026-11-02T23:59:00+07:00", now))
        assertEquals(7, ReconFormat.daysSince("2026-10-27T10:00:00+07:00", now))
        // Thời điểm ở tương lai thì không âm.
        assertEquals(0, ReconFormat.daysSince("2026-11-10T10:00:00+07:00", now))
        assertNull(ReconFormat.daysSince(null, now))
        assertNull(ReconFormat.daysSince("abc", now))
    }

    @Test
    fun `chenh lech goi y theo diem co ban thanh phan tram`() {
        assertEquals("0", BasisPoints.percentText(0))
        assertEquals("1", BasisPoints.percentText(100))
        assertEquals("0,5", BasisPoints.percentText(50))
        assertEquals("0,99", BasisPoints.percentText(99))
        assertEquals("1,5", BasisPoints.percentText(150))
        assertEquals("0,05", BasisPoints.percentText(5))
        assertEquals("0", BasisPoints.percentText(-3))
        assertNotEquals("1", BasisPoints.percentText(101))
    }

    @Test
    fun `ngay trong thang tinh theo gio Viet Nam`() {
        val now = com.pos.tax.reconciliation.core.util.IsoDate.toMillis("2026-11-02T22:00:00Z")!!
        assertEquals(VnDate(2026, 11, 3), VnDate.fromMillis(now))
    }
}
