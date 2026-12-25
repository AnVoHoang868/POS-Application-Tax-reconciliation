package com.pos.tax.reconciliation.ui.feature.tax

import com.pos.tax.reconciliation.core.network.parseContentDispositionFileName
import com.pos.tax.reconciliation.core.share.TaxExportSharer
import com.pos.tax.reconciliation.core.share.mimeOfTaxExport
import com.pos.tax.reconciliation.core.share.safeTaxExportFileName
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.TaxWarning
import com.pos.tax.reconciliation.domain.model.tax.WarningSeverity
import com.pos.tax.reconciliation.ui.feature.tax.components.TAX_WARNING_LABELS
import com.pos.tax.reconciliation.ui.feature.tax.components.taxWarningArgs
import com.pos.tax.reconciliation.ui.feature.tax.components.taxWarningHasForcedNextYear
import com.pos.tax.reconciliation.ui.feature.tax.components.taxWarningLabelRes
import com.pos.tax.reconciliation.ui.feature.tax.components.taxWarningNeedsQuarterPrefix
import com.pos.tax.reconciliation.ui.feature.tax.declaration.DeclarationRules
import com.pos.tax.reconciliation.ui.feature.tax.declaration.industryNameRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hàm thuần của M11 lát F2: quy tắc nhập, ngày nộp, bảng nhãn cảnh báo, tên tệp xuất. */
class TaxPureTest {

    // ---- Hai ô nhập của quyết toán ----

    @Test
    fun `o nhap chi nhan chu so, giu 0, toi da 14 chu so, bo 0 dau`() {
        assertEquals("", DeclarationRules.sanitizeAmount("abc"))
        assertEquals("0", DeclarationRules.sanitizeAmount("000"))
        assertEquals("150", DeclarationRules.sanitizeAmount("0.1,5-0"))
        assertEquals(14, DeclarationRules.sanitizeAmount("9".repeat(20)).length)
    }

    @Test
    fun `15 rong la chua nhap, 16 rong la 0, vuot tran la loi`() {
        assertNull(DeclarationRules.parsePaid(""))
        assertEquals(0L, DeclarationRules.parsePaid("0"))
        assertEquals(0L, DeclarationRules.parseDisaster(""))
        assertEquals(7L, DeclarationRules.parseDisaster("7"))
        assertTrue(DeclarationRules.isOverMax("99999999999999"))
        assertFalse(DeclarationRules.isOverMax("10000000000000"))
    }

    @Test
    fun `ma tiep nhan bo ky tu dieu khien va cat con 100 ky tu`() {
        assertEquals("AB1", DeclarationRules.sanitizeRef("A\nB\t1"))
        assertEquals(100, DeclarationRules.sanitizeRef("x".repeat(150)).length)
    }

    // ---- Ngày nộp ----

    private val today = VnDate(2026, 11, 17)

    @Test
    fun `ngay nop hom nay gui thoi diem hien tai, ngay truoc gui 23 59 59 gio Viet Nam`() {
        // 2026-11-17 10:00 giờ VN = 03:00 UTC.
        val now = IsoDate.toMillis("2026-11-17T03:00:00Z")!!
        assertEquals("2026-11-17T03:00:00Z", DeclarationRules.submittedAtIso(today, today, now))
        // 23:59:59 giờ VN ngày 15/11 = 16:59:59 UTC cùng ngày.
        assertEquals("2026-11-15T16:59:59Z", DeclarationRules.submittedAtIso(VnDate(2026, 11, 15), today, now))
    }

    @Test
    fun `gio nop khong som hon luc chot ke ca khi dong ho may cham`() {
        val now = IsoDate.toMillis("2026-11-17T03:00:00Z")!!
        val finalizedLater = IsoDate.toMillis("2026-11-17T03:04:00Z")!!
        assertEquals("2026-11-17T03:04:00Z", DeclarationRules.submittedAtIso(today, today, now, finalizedLater))
        assertEquals("2026-11-17T03:00:00Z", DeclarationRules.submittedAtIso(today, today, now, now - 60_000))
    }

    @Test
    fun `may cham hon may chu thi van chon duoc dung ngay chot`() {
        val finalized = VnDate(2026, 11, 18)   // today is 2026-11-17 on the phone
        assertTrue(DeclarationRules.isSubmitDateValid(VnDate(2026, 11, 18), finalized, today))
        assertFalse(DeclarationRules.isSubmitDateValid(VnDate(2026, 11, 19), finalized, today))
    }

    @Test
    fun `ngay nop hop le trong khoang tu ngay chot den hom nay`() {
        val finalized = VnDate(2026, 11, 10)
        assertTrue(DeclarationRules.isSubmitDateValid(VnDate(2026, 11, 10), finalized, today))
        assertTrue(DeclarationRules.isSubmitDateValid(today, finalized, today))
        assertFalse(DeclarationRules.isSubmitDateValid(VnDate(2026, 11, 9), finalized, today))
        assertFalse(DeclarationRules.isSubmitDateValid(VnDate(2026, 11, 18), finalized, today))
        assertTrue(DeclarationRules.isSubmitDateValid(VnDate(2026, 1, 1), null, today))
    }

    // ---- Nhãn cảnh báo ----

    /** Mọi mã cảnh báo của máy chủ (engine `WarningCode` và service `ServiceWarningCode`) phải có chuỗi. */
    private val backendWarningCodes = listOf(
        "NEAR_EXEMPT_THRESHOLD", "EXEMPT_THRESHOLD_EXCEEDED", "NEAR_PCT_MAX", "OVER_PCT_MAX", "PIT_REDUCTION_NEAR_LIMIT",
        "PIT_REDUCTION_LOST", "NEGATIVE_QUARTER_VAT",
        "NEGATIVE_QUARTER_PIT", "NEGATIVE_QUARTER_PROVISIONAL", "NEGATIVE_NET_REVENUE", "NEGATIVE_NET_COGS",
        "UNSUPPORTED_INDUSTRY", "VAT_RATE_UNVERIFIED", "VAT_REDUCTION_NOT_APPLIED", "PROVISIONAL_IS_SUGGESTION",
        "PROVISIONAL_PAID_REQUIRED", "SETTLEMENT_NOT_REQUIRED", "PROFILE_MISSING", "PRIOR_YEAR_REVENUE_MISSING",
        "EINVOICE_REGISTRATION_REQUIRED", "EINVOICE_REGISTRATION_OVERDUE", "EINVOICE_MISSING", "SNAPSHOT_RATE_MISMATCH",
        "EXPENSES_EXCLUDED", "DUPLICATE_DOCUMENT_REF", "METHOD_CONFLICT", "SOURCE_CHANGED_AFTER_FINALIZE",
        "EXPENSE_EXCEEDS_REVENUE", "DEDUCTION_OVERLAP_COGS", "YEAR_WITHIN_EXEMPT", "REVENUE_BACK_UNDER_EXEMPT",
        "BANK_LINES_UNRESOLVED", "MANUAL_PAYMENTS_UNVERIFIED", "OTHER_INCOME_UNCLASSIFIED"
    )

    @Test
    fun `moi ma canh bao cua may chu co chuoi, ma la khong co`() {
        backendWarningCodes.forEach { assertNotNull("thiếu chuỗi cho $it", taxWarningLabelRes(it)) }
        assertEquals(backendWarningCodes.toSet(), TAX_WARNING_LABELS.keys)
        assertNull(taxWarningLabelRes("SOMETHING_NEW"))
    }

    private fun w(code: String, params: Map<String, String> = emptyMap(), quarter: Int? = null) =
        TaxWarning(code, WarningSeverity.WARNING, quarter, params)

    @Test
    fun `tham so canh bao dung thu tu, tien va ngay doi dang hien thi`() {
        assertEquals(listOf("3"), taxWarningArgs(w("EXEMPT_THRESHOLD_EXCEEDED", mapOf("quarter" to "3"))))
        assertEquals(listOf("2"), taxWarningArgs(w("EXEMPT_THRESHOLD_EXCEEDED", quarter = 2)))
        assertEquals(listOf("OTHER", "1.500.000 đ"), taxWarningArgs(w("UNSUPPORTED_INDUSTRY", mapOf("industry_code" to "OTHER", "revenue" to "1500000"))))
        assertEquals(listOf("30/01/2027"), taxWarningArgs(w("EINVOICE_REGISTRATION_REQUIRED", mapOf("deadline" to "2027-01-30"))))
        assertEquals(listOf("4"), taxWarningArgs(w("EINVOICE_MISSING", mapOf("count" to "4"))))
        assertEquals(listOf("REF", "2"), taxWarningArgs(w("DUPLICATE_DOCUMENT_REF", mapOf("document_ref" to "REF", "count" to "2"))))
        assertTrue(taxWarningArgs(w("NEAR_EXEMPT_THRESHOLD")).isEmpty())
    }

    @Test
    fun `OVER_PCT_MAX them cau nam sau khi co co, tien to quy tru ma da noi ro quy`() {
        assertTrue(taxWarningHasForcedNextYear(w("OVER_PCT_MAX", mapOf("method_forced_next_year" to "true"))))
        assertFalse(taxWarningHasForcedNextYear(w("OVER_PCT_MAX", mapOf("method_forced_next_year" to "false"))))
        assertFalse(taxWarningHasForcedNextYear(w("NEAR_PCT_MAX", mapOf("method_forced_next_year" to "true"))))
        assertTrue(taxWarningNeedsQuarterPrefix(w("NEGATIVE_QUARTER_VAT", quarter = 2)))
        assertFalse(taxWarningNeedsQuarterPrefix(w("EXEMPT_THRESHOLD_EXCEEDED", quarter = 2)))
        assertFalse(taxWarningNeedsQuarterPrefix(w("NEGATIVE_QUARTER_VAT")))
    }

    // ---- Tệp xuất ----

    @Test
    fun `ten tep Content-Disposition doc duoc co hoac khong co dau ngoac kep`() {
        assertEquals("a.xlsx", parseContentDispositionFileName("attachment; filename=\"a.xlsx\""))
        assertEquals("b.xlsx", parseContentDispositionFileName("attachment; filename=b.xlsx"))
        assertNull(parseContentDispositionFileName("attachment"))
        assertNull(parseContentDispositionFileName(null))
    }

    @Test
    fun `ten tep an toan, khong duong dan, khong cham cham, dat duoi xlsx`() {
        assertEquals("tokhai-2026-quarter-3-abc.xlsx", safeTaxExportFileName("tokhai-2026-quarter-3-abc.xlsx"))
        assertEquals("passwd.xlsx", safeTaxExportFileName("../../etc/passwd"))
        assertEquals("tokhai.xlsx", safeTaxExportFileName("..."))
        assertEquals("a_b.xlsx", safeTaxExportFileName("a b"))
        assertTrue(safeTaxExportFileName("x".repeat(300)).length <= 90)
    }

    @Test
    fun `tep Word giu duoi docx va co MIME Word, tep khac la Excel`() {
        assertEquals("tokhai-2026-quarter-3-abc.docx", safeTaxExportFileName("tokhai-2026-quarter-3-abc.docx"))
        assertEquals("passwd.xlsx", safeTaxExportFileName("../../etc/passwd"))
        assertEquals(TaxExportSharer.DOCX_MIME, mimeOfTaxExport("tokhai.DOCX"))
        assertEquals(TaxExportSharer.XLSX_MIME, mimeOfTaxExport("so-s1a.xlsx"))
    }

    @Test
    fun `ten nganh theo ma engine va ma nhom san pham`() {
        assertNotNull(industryNameRes("DISTRIBUTION"))
        assertEquals(industryNameRes("DISTRIBUTION"), industryNameRes("DISTRIBUTION_GOODS"))
        assertNotNull(industryNameRes("SERVICES_CONSTRUCTION"))
        assertNull(industryNameRes("BRAND_NEW"))
    }
}
