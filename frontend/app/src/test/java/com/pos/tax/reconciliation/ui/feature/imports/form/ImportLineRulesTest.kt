package com.pos.tax.reconciliation.ui.feature.imports.form

import com.pos.tax.reconciliation.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportLineRulesTest {

    private val now = 1_790_000_000_000L
    private val today = ImportDates.todayPickerMillis(now)
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun `sanitizeMoney chi giu chu so va bo so 0 dau`() {
        assertEquals("1500", ImportLineRules.sanitizeMoney("0001.500"))
        assertEquals("", ImportLineRules.sanitizeMoney(""))
        assertEquals("", ImportLineRules.sanitizeMoney("abc"))
    }

    @Test
    fun `sanitizeMoney giu lai mot so 0 khi chi toan so 0`() {
        assertEquals("0", ImportLineRules.sanitizeMoney("0"))
        assertEquals("0", ImportLineRules.sanitizeMoney("000"))
    }

    @Test
    fun `sanitizeMoney cat toi da 12 chu so`() {
        assertEquals("123456789012", ImportLineRules.sanitizeMoney("1234567890123456"))
    }

    @Test
    fun `sanitizeQuantity chap nhan dau phay va dau cham`() {
        assertEquals("1.5", ImportLineRules.sanitizeQuantity("1,5"))
        assertEquals("1.5", ImportLineRules.sanitizeQuantity("1.5"))
    }

    @Test
    fun `sanitizeQuantity toi da 3 so le va mot dau thap phan`() {
        assertEquals("1.234", ImportLineRules.sanitizeQuantity("1.23456"))
        assertEquals("1.23", ImportLineRules.sanitizeQuantity("1.2.3"))
    }

    @Test
    fun `sanitizeQuantity bat dau bang dau thap phan thi them so 0`() {
        assertEquals("0.5", ImportLineRules.sanitizeQuantity(",5"))
    }

    @Test
    fun `sanitizeQuantity cat phan nguyen toi da 10 chu so`() {
        assertEquals("1234567890", ImportLineRules.sanitizeQuantity("12345678901234"))
    }

    @Test
    fun `parseQuantity tra null khi bang 0 hoac rong`() {
        assertNull(ImportLineRules.parseQuantity(""))
        assertNull(ImportLineRules.parseQuantity("0"))
        assertNull(ImportLineRules.parseQuantity("0,000"))
        assertEquals(2.5, ImportLineRules.parseQuantity("2,5")!!, 0.0)
        assertEquals(3.0, ImportLineRules.parseQuantity("3.")!!, 0.0)
    }

    @Test
    fun `parsePrice cho phep 0 va tra null khi rong`() {
        assertEquals(0L, ImportLineRules.parsePrice("0"))
        assertEquals(45_000L, ImportLineRules.parsePrice("45000"))
        assertNull(ImportLineRules.parsePrice(""))
    }

    @Test
    fun `validate dong hop le khong co loi`() {
        val e = ImportLineRules.validate("2", "50000", false, "", null, now)
        assertFalse(e.hasError)
    }

    @Test
    fun `validate bao thieu so luong va don gia`() {
        val e = ImportLineRules.validate("", "", false, "", null, now)
        assertEquals(R.string.m3i_err_qty_required, e.quantity)
        assertEquals(R.string.m3i_err_price_required, e.price)
        assertTrue(e.hasError)
    }

    @Test
    fun `validate so luong bang 0 la loi`() {
        assertEquals(R.string.m3i_err_qty_required, ImportLineRules.validate("0", "1", false, "", null, now).quantity)
    }

    @Test
    fun `validate so luong vuot 1 ty la loi`() {
        // 10 chu so toi da nen 9999999999 > 1e9
        assertEquals(R.string.m3i_err_qty_max, ImportLineRules.validate("9999999999", "1", false, "", null, now).quantity)
        assertNull(ImportLineRules.validate("1000000000", "1", false, "", null, now).quantity)
    }

    @Test
    fun `validate hang theo doi han dung bat buoc so lo va han dung`() {
        val e = ImportLineRules.validate("1", "1", true, "  ", null, now)
        assertEquals(R.string.m3i_err_batch_required, e.batch)
        assertEquals(R.string.m3i_err_expiry_required, e.expiry)
    }

    @Test
    fun `validate han dung o qua khu la loi con hom nay va tuong lai thi hop le`() {
        assertEquals(
            R.string.m3i_err_expiry_past,
            ImportLineRules.validate("1", "1", true, "L1", today - day, now).expiry
        )
        assertNull(ImportLineRules.validate("1", "1", true, "L1", today, now).expiry)
        assertNull(ImportLineRules.validate("1", "1", true, "L1", today + 30 * day, now).expiry)
    }

    @Test
    fun `validate hang khong theo doi han dung bo qua so lo va han dung`() {
        val e = ImportLineRules.validate("1", "1", false, "", today - day, now)
        assertNull(e.batch)
        assertNull(e.expiry)
    }

    @Test
    fun `cung lo khac han dung la xung dot`() {
        val a = ImportFormLine("k1", "p1", "Sữa", "SP", true, 1.0, 10, "L1", "2027-01-01")
        assertEquals(a, ImportLineRules.batchConflict(listOf(a), "p1", " L1 ", "2027-02-02"))
    }

    @Test
    fun `cung lo cung han hoac khac san pham khac lo thi khong xung dot`() {
        val a = ImportFormLine("k1", "p1", "Sữa", "SP", true, 1.0, 10, "L1", "2027-01-01")
        assertNull(ImportLineRules.batchConflict(listOf(a), "p1", "L1", "2027-01-01"))
        assertNull(ImportLineRules.batchConflict(listOf(a), "p2", "L1", "2027-02-02"))
        assertNull(ImportLineRules.batchConflict(listOf(a), "p1", "L2", "2027-02-02"))
        assertNull(ImportLineRules.batchConflict(listOf(a), "p1", "", "2027-02-02"))
    }

    @Test
    fun `gia nhap khong thap hon gia ban bi canh bao`() {
        assertTrue(ImportLineRules.isPriceNotBelowSelling(100, 100))
        assertTrue(ImportLineRules.isPriceNotBelowSelling(120, 100))
        assertFalse(ImportLineRules.isPriceNotBelowSelling(99, 100))
        assertFalse(ImportLineRules.isPriceNotBelowSelling(0, 100))
        assertFalse(ImportLineRules.isPriceNotBelowSelling(100, null))
    }
}
