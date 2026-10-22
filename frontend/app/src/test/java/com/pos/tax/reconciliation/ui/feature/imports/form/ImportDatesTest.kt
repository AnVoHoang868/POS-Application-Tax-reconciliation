package com.pos.tax.reconciliation.ui.feature.imports.form

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportDatesTest {

    private val now = 1_790_000_000_000L
    private val today = ImportDates.todayPickerMillis(now)
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun `doi qua lai giua moc ngay va chuoi ISO`() {
        val millis = ImportDates.fromIsoDate("2026-10-30")!!
        assertEquals("2026-10-30", ImportDates.toIsoDate(millis))
    }

    @Test
    fun `fromIsoDate tra null khi sai dang`() {
        assertNull(ImportDates.fromIsoDate(null))
        assertNull(ImportDates.fromIsoDate("abc"))
        assertNull(ImportDates.fromIsoDate("abcdefghij"))
    }

    @Test
    fun `fromIsoDate chap nhan chuoi co gio phia sau`() {
        assertEquals(ImportDates.fromIsoDate("2026-10-30"), ImportDates.fromIsoDate("2026-10-30T12:00:00+07:00"))
    }

    @Test
    fun `isBeforeToday va isAfterToday`() {
        assertTrue(ImportDates.isBeforeToday(today - day, now))
        assertFalse(ImportDates.isBeforeToday(today, now))
        assertTrue(ImportDates.isAfterToday(today + day, now))
        assertFalse(ImportDates.isAfterToday(today, now))
    }

    @Test
    fun `isTooOld chi dung khi lui qua 30 ngay`() {
        assertFalse(ImportDates.isTooOld(today - 30 * day, now))
        assertTrue(ImportDates.isTooOld(today - 31 * day, now))
        assertFalse(ImportDates.isTooOld(today, now))
    }
}
