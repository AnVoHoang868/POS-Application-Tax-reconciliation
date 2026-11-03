package com.pos.tax.reconciliation.domain.model.reconciliation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kiểm đuôi tệp, dung lượng, nguồn Uri và định dạng hiển thị của luồng nhập sao kê (thiết kế M10 mục 3.3, 3.5). */
class StatementFileRulesTest {

    @Test
    fun `dinh dang theo duoi tep khong phan biet hoa thuong`() {
        assertEquals(StatementFormat.XLSX, StatementFileRules.formatOf("saoke.xlsx"))
        assertEquals(StatementFormat.XLSX, StatementFileRules.formatOf("SAOKE.XLSX"))
        assertEquals(StatementFormat.CSV, StatementFileRules.formatOf("sao ke.thang 9.CSV"))
        assertEquals(StatementFormat.CSV, StatementFileRules.formatOf("  mb.csv  "))
    }

    @Test
    fun `duoi khac hoac khong co duoi bi tu choi`() {
        listOf("saoke.xls", "saoke.pdf", "anh.jpg", "saoke.xlsx.exe", "saoke", "saoke.", ".csvx", "", "   ").forEach {
            assertNull("tên '$it' phải bị từ chối", StatementFileRules.formatOf(it))
        }
        assertNull(StatementFileRules.formatOf(null))
    }

    @Test
    fun `chi dua vao duoi khong dua vao mime hay noi dung ten`() {
        // Ví dụ tên có chữ csv ở giữa nhưng đuôi là pdf.
        assertNull(StatementFileRules.formatOf("csv.pdf"))
        assertEquals(StatementFormat.CSV, StatementFileRules.formatOf("pdf.csv"))
    }

    @Test
    fun `kiem tra hop le tra null`() {
        assertNull(StatementFileRules.check("a.xlsx", 1L))
        assertNull(StatementFileRules.check("a.csv", StatementFileRules.MAX_BYTES))
    }

    @Test
    fun `sai duoi la loi TYPE ke ca khi dung luong sai`() {
        assertEquals(FileCheckError.TYPE, StatementFileRules.check("a.xls", 100L))
        assertEquals(FileCheckError.TYPE, StatementFileRules.check("a.xls", 0L))
        assertEquals(FileCheckError.TYPE, StatementFileRules.check(null, 100L))
    }

    @Test
    fun `gioi han 5 MB tinh theo byte`() {
        assertEquals(5L * 1024 * 1024, StatementFileRules.MAX_BYTES)
        assertNull(StatementFileRules.check("a.xlsx", StatementFileRules.MAX_BYTES))
        assertEquals(FileCheckError.SIZE, StatementFileRules.check("a.xlsx", StatementFileRules.MAX_BYTES + 1))
    }

    @Test
    fun `tep rong la loi EMPTY`() {
        assertEquals(FileCheckError.EMPTY, StatementFileRules.check("a.csv", 0L))
        assertEquals(FileCheckError.EMPTY, StatementFileRules.check("a.csv", -1L))
    }

    @Test
    fun `khong biet dung luong thi chi kiem duoi`() {
        assertNull(StatementFileRules.check("a.csv", null))
        assertEquals(FileCheckError.TYPE, StatementFileRules.check("a.txt", null))
    }

    @Test
    fun `chi nhan nguon content cua ung dung khac`() {
        val own = "com.pos.tax.reconciliation.fileprovider"
        assertTrue(StatementFileRules.isAcceptableSource("content", "com.zing.zalo.provider", own))
        assertTrue(StatementFileRules.isAcceptableSource("CONTENT", "com.android.providers.downloads.documents", own))
        // file:// đọc được cả thư mục riêng của ứng dụng nên bị chặn.
        assertFalse(StatementFileRules.isAcceptableSource("file", null, own))
        assertFalse(StatementFileRules.isAcceptableSource("http", "example.com", own))
        assertFalse(StatementFileRules.isAcceptableSource(null, null, own))
        // chính FileProvider của ứng dụng.
        assertFalse(StatementFileRules.isAcceptableSource("content", own, own))
        assertFalse(StatementFileRules.isAcceptableSource("content", own.uppercase(), own))
        assertFalse(StatementFileRules.isAcceptableSource("content", "", own))
        assertFalse(StatementFileRules.isAcceptableSource("content", null, own))
    }

    @Test
    fun `hien thi dung luong kieu Viet Nam`() {
        assertEquals("0 B", StatementFileRules.formatSize(0))
        assertEquals("1023 B", StatementFileRules.formatSize(1023))
        assertEquals("1 KB", StatementFileRules.formatSize(1024))
        assertEquals("320 KB", StatementFileRules.formatSize(320L * 1024))
        // Dưới 1 MB luôn hiển thị theo KB (không có "0,8 MB").
        assertEquals("820 KB", StatementFileRules.formatSize((0.8 * 1024 * 1024).toLong() + 1024))
        assertEquals("1023 KB", StatementFileRules.formatSize(1024L * 1024 - 1))
        assertEquals("1,5 MB", StatementFileRules.formatSize((1.5 * 1024 * 1024).toLong()))
        assertEquals("1,0 MB", StatementFileRules.formatSize(1024L * 1024))
        assertEquals("5,0 MB", StatementFileRules.formatSize(StatementFileRules.MAX_BYTES))
    }

    @Test
    fun `doi ngay ISO sang dd MM yyyy`() {
        assertEquals("08/06/2026", StatementFileRules.formatIsoDate("2026-06-08"))
        assertEquals("31/12/2025", StatementFileRules.formatIsoDate(" 2025-12-31 "))
        assertNull(StatementFileRules.formatIsoDate(null))
        assertNull(StatementFileRules.formatIsoDate(""))
        assertNull(StatementFileRules.formatIsoDate("2026/06/08"))
        assertNull(StatementFileRules.formatIsoDate("2026-13-01"))
        assertNull(StatementFileRules.formatIsoDate("2026-06-32"))
        assertNull(StatementFileRules.formatIsoDate("abc-de-fg"))
    }
}
