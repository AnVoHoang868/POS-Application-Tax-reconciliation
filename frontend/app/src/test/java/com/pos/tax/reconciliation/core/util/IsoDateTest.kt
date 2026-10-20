package com.pos.tax.reconciliation.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IsoDateTest {

    @Test
    fun `chuoi UTC ket thuc bang Z`() {
        assertEquals(1_700_000_000_000L, IsoDate.toMillis("2023-11-14T22:13:20Z"))
    }

    @Test
    fun `khong co mui gio thi coi la UTC`() {
        assertEquals(IsoDate.toMillis("2023-11-14T22:13:20Z"), IsoDate.toMillis("2023-11-14T22:13:20"))
    }

    @Test
    fun `mui gio +07 00 tru dung so gio`() {
        assertEquals(IsoDate.toMillis("2023-11-14T22:13:20Z"), IsoDate.toMillis("2023-11-15T05:13:20+07:00"))
    }

    @Test
    fun `bo qua phan giay le`() {
        assertEquals(IsoDate.toMillis("2023-11-14T22:13:20Z"), IsoDate.toMillis("2023-11-14T22:13:20.123456+00:00"))
    }

    @Test
    fun `chuoi khong hop le tra ve null`() {
        assertNull(IsoDate.toMillis("khong phai ngay"))
        assertNull(IsoDate.toMillis(null))
        assertEquals("", IsoDate.formatDate(null))
    }

    @Test
    fun `fromMillis va toMillis di nguoc nhau`() {
        val millis = 1_700_000_000_000L
        assertEquals("2023-11-14T22:13:20Z", IsoDate.fromMillis(millis))
        assertEquals(millis, IsoDate.toMillis(IsoDate.fromMillis(millis)))
    }

    @Test
    fun `ngay bat dau la 00h00 va ngay ket thuc la 23h59 gio may cua ngay da chon`() {
        val picked = IsoDate.toPickerMillis("2026-10-15T05:00:00Z")!!
        val start = IsoDate.toMillis(IsoDate.startOfPickedDay(picked))!!
        val end = IsoDate.toMillis(IsoDate.endOfPickedDay(picked))!!
        assertEquals(24 * 3_600_000L - 1_000L, end - start)
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = start }
        assertEquals(0, cal.get(java.util.Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(java.util.Calendar.MINUTE))
    }

    @Test
    fun `chon ngay roi doc lai cho ra cung ngay`() {
        val picked = 1_790_812_800_000L // 2026-10-01 00:00 UTC, mốc ngày của DatePicker
        val iso = IsoDate.startOfPickedDay(picked)
        assertEquals(picked, IsoDate.toPickerMillis(iso))
        assertEquals(picked, IsoDate.toPickerMillis(IsoDate.endOfPickedDay(picked)))
    }

    @Test
    fun `hien thi ngay cua DatePicker khong lech mui gio`() {
        assertEquals("01/10/2026", IsoDate.formatPickerDate(1_790_812_800_000L))
        assertEquals("", IsoDate.formatPickerDate(null))
    }
}
