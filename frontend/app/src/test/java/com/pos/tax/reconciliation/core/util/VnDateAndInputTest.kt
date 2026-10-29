package com.pos.tax.reconciliation.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ngày giờ Việt Nam, nhập tiền và lọc ký tự của M9 (thuần Kotlin). */
class VnDateAndInputTest {

    @Test
    fun `ngay Viet Nam qua nua dem UTC la ngay hom sau`() {
        // 2026-10-27T17:00:00Z = 2026-10-28 00:00 +07
        assertEquals(VnDate(2026, 10, 28), VnDate.fromMillis(IsoDate.toMillis("2026-10-27T17:00:00Z")!!))
        assertEquals(VnDate(2026, 10, 27), VnDate.fromMillis(IsoDate.toMillis("2026-10-27T16:59:59Z")!!))
    }

    @Test
    fun `startMillis la 0 gio Viet Nam`() {
        assertEquals(IsoDate.toMillis("2026-10-27T17:00:00Z"), VnDate(2026, 10, 28).startMillis())
    }

    @Test
    fun `cong tru ngay qua thang va nam va nam nhuan`() {
        assertEquals(VnDate(2026, 9, 28), VnDate(2026, 10, 28).plusDays(-30))
        assertEquals(VnDate(2025, 12, 31), VnDate(2026, 1, 1).plusDays(-1))
        assertEquals(VnDate(2024, 2, 29), VnDate(2024, 2, 28).plusDays(1))
        assertEquals(VnDate(2024, 3, 1), VnDate(2024, 2, 29).plusDays(1))
        assertEquals(VnDate(2026, 3, 1), VnDate(2026, 2, 28).plusDays(1))
        assertEquals(VnDate(1970, 1, 1).epochDay, 0L)
    }

    @Test
    fun `dau thang va thang truoc`() {
        val d = VnDate(2026, 10, 28)
        assertEquals(VnDate(2026, 10, 1), d.firstOfMonth())
        assertEquals(VnDate(2026, 9, 1), d.firstOfPreviousMonth())
        assertEquals(VnDate(2026, 9, 30), d.lastOfPreviousMonth())
        assertEquals(VnDate(2025, 12, 1), VnDate(2026, 1, 9).firstOfPreviousMonth())
        assertEquals(VnDate(2026, 2, 28), VnDate(2026, 3, 5).lastOfPreviousMonth())
    }

    @Test
    fun `dinh dang va doc yyyy-MM-dd`() {
        assertEquals("2026-01-05", VnDate(2026, 1, 5).toIso())
        assertEquals("05/01/2026", VnDate(2026, 1, 5).toDisplay())
        assertEquals(VnDate(2026, 1, 5), VnDate.parse("2026-01-05"))
        assertNull(VnDate.parse("2026-02-30"))
        assertNull(VnDate.parse("26-1-5"))
        assertNull(VnDate.parse(null))
    }

    @Test
    fun `moc ngay cua Date Picker 0 gio UTC doi qua lai`() {
        val d = VnDate(2026, 10, 28)
        assertEquals(d, VnDate.fromPickerMillis(d.toPickerMillis()))
        assertEquals(IsoDate.toMillis("2026-10-28T00:00:00Z"), d.toPickerMillis())
    }

    @Test
    fun `so ngay bao gom hai dau`() {
        assertEquals(1L, VnDate.inclusiveDays(VnDate(2026, 5, 1), VnDate(2026, 5, 1)))
        assertEquals(366L, VnDate.inclusiveDays(VnDate(2024, 1, 1), VnDate(2024, 12, 31)))
    }

    @Test
    fun `hien thi gio theo gio Viet Nam`() {
        assertEquals("10:00", VnTime.formatTime("2026-10-28T03:00:00Z"))
        assertEquals("00:30", VnTime.formatTime("2026-10-27T17:30:00Z"))
        assertEquals("28/10/2026 10:00", VnTime.formatDateTime("2026-10-28T03:00:00.123456Z"))
        assertEquals("", VnTime.formatTime("khong phai ngay"))
    }

    @Test
    fun `nhap tien chi giu chu so bo so 0 dau va toi da 14 chu so`() {
        assertEquals("1500000", MoneyInput.sanitize("1.500.000 đ"))
        assertEquals("", MoneyInput.sanitize("abc"))
        assertEquals("", MoneyInput.sanitize("0"))
        assertEquals("5", MoneyInput.sanitize("-5"))
        assertEquals("12345678901234", MoneyInput.sanitize("1234567890123456"))
    }

    @Test
    fun `so tien hop le tu 1 den 10 nghin ty`() {
        assertNull(MoneyInput.parseValid(""))
        assertNull(MoneyInput.parseValid("0"))
        assertEquals(1L, MoneyInput.parseValid("1"))
        assertEquals(10_000_000_000_000L, MoneyInput.parseValid("10000000000000"))
        assertNull(MoneyInput.parseValid("10000000000001"))
        assertTrue(MoneyInput.isOverMax("99999999999999"))
        assertFalse(MoneyInput.isOverMax("10000000000000"))
    }

    @Test
    fun `dinh dang tien co dau cham ngan nghin`() {
        assertEquals("1.500.000 đ", MoneyInput.format(1_500_000))
        assertEquals("0 đ", MoneyInput.format(0))
        assertEquals("-12.345 đ", MoneyInput.format(-12_345))
        assertEquals("10.000.000.000.000 đ", MoneyInput.format(MoneyInput.MAX_AMOUNT))
    }

    @Test
    fun `loc ky tu ten chi giu chu so khoang trang va dau cau cho phep`() {
        assertEquals("Công ty ABC (Hà Nội) & Co. - A/B, C+D 'x'", TextInput.sanitizeSingleLine("Công ty ABC (Hà Nội) & Co. - A/B, C+D 'x'", 255))
        assertEquals("abc", TextInput.sanitizeSingleLine("a<b>{c}|^~\"`;", 255))
        assertEquals("ab", TextInput.sanitizeSingleLine("a\nb\t\u0007", 255))
        assertEquals("ab", TextInput.sanitizeSingleLine("a😀b", 255)) // emoji bị loại
        assertEquals("abc", TextInput.sanitizeSingleLine("abcdef", 3))
        // Chữ có dấu dạng tổ hợp (NFD) vẫn được giữ.
        assertEquals("é", TextInput.sanitizeSingleLine("é", 10))
    }

    @Test
    fun `chuan hoa khi gui cat hai dau va gop khoang trang`() {
        assertEquals("EVN Hà Nội", TextInput.normalizeForSubmit("  EVN    Hà   Nội "))
        assertNull(TextInput.normalizeForSubmit("   "))
        assertNull(TextInput.trimmedOrNull(" \n "))
        assertEquals("a\nb", TextInput.trimmedOrNull(" a\nb "))
    }

    @Test
    fun `ghi chu nhieu dong giu xuong dong bo ky tu dieu khien va gioi han`() {
        assertEquals("a\nb", TextInput.sanitizeMultiLine("a\nb\u0007", 100))
        assertEquals("abc", TextInput.sanitizeMultiLine("abcdef", 3))
    }
}
