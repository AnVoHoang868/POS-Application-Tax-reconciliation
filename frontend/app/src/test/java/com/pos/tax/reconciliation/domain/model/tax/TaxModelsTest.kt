package com.pos.tax.reconciliation.domain.model.tax

import com.pos.tax.reconciliation.core.util.VnDate
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaxModelsTest {

    @Test
    fun `ngay cuoi ky theo ADR 7 4`() {
        assertEquals(VnDate(2026, 3, 31), TaxPeriodRules.periodEnd(2026, TaxPeriodType.QUARTER, 1))
        assertEquals(VnDate(2026, 6, 30), TaxPeriodRules.periodEnd(2026, TaxPeriodType.QUARTER, 2))
        assertEquals(VnDate(2026, 9, 30), TaxPeriodRules.periodEnd(2026, TaxPeriodType.QUARTER, 3))
        assertEquals(VnDate(2026, 12, 31), TaxPeriodRules.periodEnd(2026, TaxPeriodType.QUARTER, 4))
        assertEquals(VnDate(2026, 12, 31), TaxPeriodRules.periodEnd(2026, TaxPeriodType.ANNUAL_NOTICE, 0))
        assertEquals(VnDate(2026, 12, 31), TaxPeriodRules.periodEnd(2026, TaxPeriodType.ANNUAL_SETTLEMENT, 0))
    }

    @Test
    fun `ky ket thuc khi hom nay sau ngay cuoi ky`() {
        assertFalse(TaxPeriodRules.isEnded(2026, TaxPeriodType.QUARTER, 3, VnDate(2026, 9, 30)))
        assertTrue(TaxPeriodRules.isEnded(2026, TaxPeriodType.QUARTER, 3, VnDate(2026, 10, 1)))
    }

    @Test
    fun `nam chon duoc tu 2026 den nam hien tai, moi nhat truoc`() {
        assertEquals(listOf(2026), TaxPeriodRules.selectableYears(2026))
        assertEquals(listOf(2028, 2027, 2026), TaxPeriodRules.selectableYears(2028))
        // Đồng hồ máy sai về trước 2026 vẫn còn ít nhất một năm.
        assertEquals(listOf(2026), TaxPeriodRules.selectableYears(2020))
    }

    @Test
    fun `ty le thap phan doi sang phan tram`() {
        assertEquals("40%", BigDecimal("0.4").toPercentText())
        assertEquals("13,3%", BigDecimal("0.1333").toPercentText())
        assertEquals("0%", BigDecimal("0.0000").toPercentText())
        assertEquals("100%", BigDecimal("1").toPercentText())
        assertEquals("250%", BigDecimal("2.5").toPercentText())
    }

    @Test
    fun `thanh tien do han o 100 phan tram`() {
        assertEquals(1f, BigDecimal("2.5").toFillFraction(), 0f)
        assertEquals(0f, BigDecimal("-1").toFillFraction(), 0f)
        assertEquals(0.4f, BigDecimal("0.4").toFillFraction(), 0.0001f)
    }

    @Test
    fun `canh bao sap nang truoc roi theo quy roi theo ma`() {
        fun w(code: String, sev: WarningSeverity, q: Int? = null) = TaxWarning(code, sev, q, emptyMap())
        val sorted = listOf(
            w("B", WarningSeverity.INFO), w("A", WarningSeverity.WARNING, 2), w("C", WarningSeverity.BLOCKING),
            w("A", WarningSeverity.WARNING, 1), w("D", WarningSeverity.CRITICAL)
        ).sortedForDisplay()
        assertEquals(listOf("C", "D", "A", "A", "B"), sorted.map { it.code })
        assertEquals(listOf(1, 2), sorted.filter { it.code == "A" }.map { it.quarter })
    }

    @Test
    fun `ma la duoc coi la INFO, trang thai la thi null`() {
        assertEquals(WarningSeverity.INFO, WarningSeverity.fromCode("???"))
        assertNull(DeclarationStatus.fromCode("???"))
        assertNull(DeclarationStatus.fromCode(null))
        assertEquals(DeclarationStatus.SUBMITTED, DeclarationStatus.fromCode("SUBMITTED"))
    }

    private fun item(status: DeclarationStatus?, due: VnDate?, server: Boolean? = null) = DeclarationItem(
        "d", 2026, TaxPeriodType.QUARTER, 1, "01/CNKD", 0, null, status, due, 0, 0, 0, 0, null, null,
        serverOverdue = server, isLatest = null
    )

    @Test
    fun `qua han khi chua nop va han nho hon hom nay`() {
        val today = VnDate(2026, 11, 1)
        assertTrue(item(DeclarationStatus.DRAFT, VnDate(2026, 10, 30)).isOverdue(today))
        assertFalse(item(DeclarationStatus.DRAFT, VnDate(2026, 11, 1)).isOverdue(today))
        assertFalse(item(DeclarationStatus.SUBMITTED, VnDate(2026, 10, 30)).isOverdue(today))
        assertFalse(item(DeclarationStatus.FINALIZED, null).isOverdue(today))
    }

    @Test
    fun `co cua may chu duoc uu tien hon so ngay o may`() {
        val today = VnDate(2026, 11, 1)
        assertFalse(item(DeclarationStatus.DRAFT, VnDate(2026, 10, 30), server = false).isOverdue(today))
        assertTrue(item(DeclarationStatus.DRAFT, VnDate(2027, 1, 1), server = true).isOverdue(today))
        assertFalse(item(DeclarationStatus.SUBMITTED, VnDate(2026, 1, 1), server = true).isOverdue(today))
    }

    @Test
    fun `ma la cua may chu khong bi doi am tham thanh gia tri mac dinh`() {
        assertEquals(PitMethod.UNKNOWN, PitMethod.fromCode("NEW_METHOD"))
        assertEquals(PitMethod.UNKNOWN, PitMethod.fromCode(null))
        assertEquals(ProvisionalMode.UNKNOWN, ProvisionalMode.fromCode("X"))
        assertEquals(RevenueGroup.UNKNOWN, RevenueGroup.fromCode("X"))
        assertEquals(EinvoiceStatus.UNKNOWN, EinvoiceStatus.fromCode("X"))
        // Mã biết thì đọc đúng.
        assertEquals(PitMethod.PROFIT_BASED, PitMethod.fromCode("PROFIT_BASED"))
        assertEquals(RevenueGroup.ABOVE_EXEMPT, RevenueGroup.fromCode("ABOVE_EXEMPT"))
    }

    @Test
    fun `ngay som nhat chot duoc la ngay sau ngay cuoi ky`() {
        assertEquals(VnDate(2026, 10, 1), TaxPeriodRules.firstFinalizableDay(2026, TaxPeriodType.QUARTER, 3))
        assertEquals(VnDate(2027, 1, 1), TaxPeriodRules.firstFinalizableDay(2026, TaxPeriodType.ANNUAL_SETTLEMENT, 0))
    }
}
