package com.pos.tax.reconciliation.ui.feature.reconciliation.manual

import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.VnDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Bộ kiểm hợp lệ của nhập tay (Q-M10-22): số tiền, thời điểm, chuỗi, định dạng thời điểm gửi lên. */
class ManualTxnRulesTest {

    // 2026-11-03 05:00:00 giờ Việt Nam
    private val now = IsoDate.toMillis("2026-11-02T22:00:00Z")!!

    @Test
    fun `so tien chi giu chu so, bo so 0 dau, toi da 14 chu so`() {
        assertEquals("1500000", ManualTxnRules.sanitizeAmount("1.500.000 đ"))
        // Không dấu trừ, không dấu thập phân: ký tự lạ bị bỏ, không biến thành số âm hay số lẻ.
        assertEquals("5", ManualTxnRules.sanitizeAmount("-5"))
        assertEquals("15", ManualTxnRules.sanitizeAmount("1,5"))
        assertEquals("15", ManualTxnRules.sanitizeAmount("1.5"))
        assertEquals("120", ManualTxnRules.sanitizeAmount("000120"))
        assertEquals("", ManualTxnRules.sanitizeAmount("abc"))
        assertEquals(14, ManualTxnRules.sanitizeAmount("9".repeat(30)).length)
    }

    @Test
    fun `thoi diem - truoc 2020 va qua now cong 5 phut bi chan, bien thi hop le`() {
        val min = VnDate(2020, 1, 1).startMillis()
        assertEquals(TimeCheck.OK, ManualTxnRules.checkTime(min, now))
        assertEquals(TimeCheck.TOO_OLD, ManualTxnRules.checkTime(min - 1, now))
        assertEquals(TimeCheck.OK, ManualTxnRules.checkTime(now, now))
        assertEquals(TimeCheck.OK, ManualTxnRules.checkTime(now + 5 * 60_000L, now))
        assertEquals(TimeCheck.FUTURE, ManualTxnRules.checkTime(now + 5 * 60_000L + 1, now))
    }

    @Test
    fun `ngay chon toi da la ngay cua now cong 5 phut theo gio Viet Nam`() {
        assertEquals(VnDate(2026, 11, 3), ManualTxnRules.maxPickableDate(now))
        // 23:57 giờ Việt Nam: now + 5 phút đã sang ngày hôm sau.
        val late = IsoDate.toMillis("2026-11-03T16:57:00Z")!!
        assertEquals(VnDate(2026, 11, 4), ManualTxnRules.maxPickableDate(late))
    }

    @Test
    fun `transaction_time gui len la ISO gio Viet Nam co offset, cung thoi diem cung chuoi`() {
        assertEquals("2026-11-03T05:00:00+07:00", ManualTxnRules.toIsoVn(now))
        assertEquals("2020-01-01T00:00:00+07:00", ManualTxnRules.toIsoVn(ManualTxnRules.MIN_TIME_MILLIS))
        assertEquals("2026-11-03T06:07:09+07:00", ManualTxnRules.toIsoVn(now + (1 * 3600 + 7 * 60 + 9) * 1000L))
        assertEquals(ManualTxnRules.toIsoVn(now), ManualTxnRules.toIsoVn(now))
        // Đọc lại bằng bộ đọc ISO của ứng dụng ra đúng thời điểm.
        assertEquals(now, IsoDate.toMillis(ManualTxnRules.toIsoVn(now)))
    }

    @Test
    fun `noi dung bo ky tu dieu khien va xuong dong, toi da 500`() {
        assertEquals("abc def", ManualTxnRules.sanitizeDescription("abc def"))
        assertEquals("ab", ManualTxnRules.sanitizeDescription("a\nb"))
        assertEquals("ab", ManualTxnRules.sanitizeDescription("a\u0000b"))
        assertEquals(500, ManualTxnRules.sanitizeDescription("x".repeat(900)).length)
    }

    @Test
    fun `ma giao dich bo moi khoang trang, giu nguyen chu hoa thuong, toi da 255`() {
        assertEquals("FT2603abc", ManualTxnRules.sanitizeSourceId(" FT26 03abc "))
        assertEquals(255, ManualTxnRules.sanitizeSourceId("A".repeat(400)).length)
        assertNull(ManualTxnRules.sourceIdForSubmit("   "))
        assertEquals("FT1", ManualTxnRules.sourceIdForSubmit(" FT1 "))
    }

    @Test
    fun `tai khoan doi tac chi chu so, toi da 30`() {
        assertEquals("0123456789", ManualTxnRules.sanitizeCounterpartyAccount("0123 456-789"))
        assertEquals(30, ManualTxnRules.sanitizeCounterpartyAccount("1".repeat(50)).length)
        assertNull(ManualTxnRules.counterpartyAccountForSubmit("abc"))
    }

    @Test
    fun `ten doi tac va noi dung khi gui - cat hai dau, rong thi null`() {
        assertEquals("Nguyen Van A", ManualTxnRules.nameForSubmit("  Nguyen   Van A "))
        assertNull(ManualTxnRules.nameForSubmit("   "))
        assertEquals("chuyen khoan", ManualTxnRules.descriptionForSubmit("  chuyen khoan "))
        assertNull(ManualTxnRules.descriptionForSubmit("  "))
    }
}
