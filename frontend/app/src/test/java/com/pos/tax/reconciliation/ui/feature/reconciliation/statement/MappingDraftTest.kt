package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import com.pos.tax.reconciliation.domain.model.reconciliation.MappingRequiredInfo
import com.pos.tax.reconciliation.domain.model.reconciliation.SavedColumnMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementAmountMode
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementColumnField
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementDateFormat
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementThousandSeparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kiểm hợp lệ phía máy khách của bản nháp chọn cột và việc dựng JSON `mapping` từ bản nháp. Thuần Kotlin. */
class MappingDraftTest {

    private val headers = listOf("Ngày GD", "Diễn giải", "Số tiền", "Có", "Nợ", "Thu/Chi", "Số dư")

    private fun draft(mode: StatementAmountMode = StatementAmountMode.DEBIT_CREDIT_COLUMNS) =
        MappingDraft(headers = headers, profileCode = "GENERIC", amountMode = mode)

    private fun MappingDraft.pick(field: StatementColumnField, label: String?) = withColumn(field, label)

    private fun complete() = draft()
        .pick(StatementColumnField.DATE, "Ngày GD").pick(StatementColumnField.CONTENT, "Diễn giải")
        .pick(StatementColumnField.CREDIT, "Có").pick(StatementColumnField.DEBIT, "Nợ")
        .copy(dateFormat = StatementDateFormat.DMY_SLASH_TIME)

    @Test
    fun `ban nhap trong thieu moi truong bat buoc va chua gui duoc`() {
        val d = draft()
        assertEquals(
            listOf(StatementColumnField.DATE, StatementColumnField.CREDIT, StatementColumnField.DEBIT, StatementColumnField.CONTENT),
            d.missingRequired
        )
        assertEquals(MappingHint.MISSING_REQUIRED, d.hint)
        assertFalse(d.isValid)
        assertNull(d.toJson())
    }

    @Test
    fun `thu tu o hien ra theo thiet ke cho tung cach ghi tien`() {
        assertEquals(
            listOf(
                StatementColumnField.DATE, StatementColumnField.CREDIT, StatementColumnField.DEBIT, StatementColumnField.CONTENT,
                StatementColumnField.BALANCE, StatementColumnField.SOURCE_ID,
                StatementColumnField.COUNTERPARTY_NAME, StatementColumnField.COUNTERPARTY_ACCOUNT
            ),
            draft().visibleFields
        )
        assertEquals(
            listOf(StatementColumnField.DATE, StatementColumnField.AMOUNT, StatementColumnField.CONTENT),
            draft(StatementAmountMode.SIGNED).visibleFields.take(3)
        )
        assertEquals(
            listOf(StatementColumnField.DATE, StatementColumnField.AMOUNT, StatementColumnField.DIRECTION, StatementColumnField.CONTENT),
            draft(StatementAmountMode.AMOUNT_WITH_DIRECTION).visibleFields.take(4)
        )
    }

    @Test
    fun `thieu dinh dang ngay thi hint DATE_FORMAT, du thi gui duoc`() {
        val noFormat = complete().copy(dateFormat = null)
        assertEquals(MappingHint.DATE_FORMAT, noFormat.hint)
        assertNull(noFormat.toJson())
        val ok = complete()
        assertNull(ok.hint)
        assertTrue(ok.isValid)
        assertNotNull(ok.toJson())
    }

    @Test
    fun `o thu hai tro di cung mot cot bi danh dau trung, o dau giu nguyen`() {
        val d = complete().pick(StatementColumnField.DEBIT, "Có")
        assertEquals(mapOf(StatementColumnField.DEBIT to MappingFieldError.DUPLICATE), d.fieldErrors)
        assertEquals(MappingHint.DUPLICATE, d.hint)
        assertNull(d.toJson())
        // Cột Số tiền trùng cột Ngày cũng là trùng.
        val amountAsDate = draft(StatementAmountMode.SIGNED)
            .pick(StatementColumnField.DATE, "Ngày GD").pick(StatementColumnField.AMOUNT, "Ngày GD")
        assertEquals(MappingFieldError.DUPLICATE, amountAsDate.fieldErrors[StatementColumnField.AMOUNT])
    }

    @Test
    fun `cung cot cho o tuy chon va o bat buoc cung la trung`() {
        val d = complete().pick(StatementColumnField.BALANCE, "Diễn giải")
        assertEquals(MappingFieldError.DUPLICATE, d.fieldErrors[StatementColumnField.BALANCE])
    }

    @Test
    fun `doi cach ghi tien bo cot khong thuoc cach moi va giu cot chung`() {
        val d = complete().pick(StatementColumnField.BALANCE, "Số dư").withAmountMode(StatementAmountMode.AMOUNT_WITH_DIRECTION)
        assertNull(d.labelOf(StatementColumnField.CREDIT))
        assertNull(d.labelOf(StatementColumnField.DEBIT))
        assertEquals("Ngày GD", d.labelOf(StatementColumnField.DATE))
        assertEquals("Số dư", d.labelOf(StatementColumnField.BALANCE))
        assertEquals(
            listOf(StatementColumnField.AMOUNT, StatementColumnField.DIRECTION),
            d.missingRequired.filter { it != StatementColumnField.CONTENT }
        )
        // Cùng cách ghi: không đổi gì.
        assertEquals(d, d.withAmountMode(StatementAmountMode.AMOUNT_WITH_DIRECTION))
    }

    @Test
    fun `nhan ngoai danh sach hoac qua dai hoac o khong hien bi bo qua`() {
        val d = draft()
        assertEquals(d, d.pick(StatementColumnField.DATE, "Không có trong tệp"))
        assertEquals(d, d.pick(StatementColumnField.AMOUNT, "Số tiền"))
        val longHeader = "x".repeat(101)
        val withLong = MappingDraft(headers = headers + longHeader, profileCode = null, amountMode = StatementAmountMode.SIGNED)
        assertEquals(withLong, withLong.pick(StatementColumnField.AMOUNT, longHeader))
    }

    @Test
    fun `xoa lua chon bang null`() {
        val d = complete().pick(StatementColumnField.CONTENT, null)
        assertNull(d.labelOf(StatementColumnField.CONTENT))
        assertEquals(listOf(StatementColumnField.CONTENT), d.missingRequired)
    }

    @Test
    fun `toJson dung chuoi backend va chi gom cot dang hien`() {
        val json = complete().pick(StatementColumnField.BALANCE, "Số dư")
            .copy(thousandSeparator = StatementThousandSeparator.DOT).toJson()
        assertEquals(
            """{"profile":"GENERIC","columns":{"date":"Ngày GD","debit":"Nợ","credit":"Có","balance":"Số dư","content":"Diễn giải"},""" +
                """"date_formats":["dd/MM/yyyy HH:mm:ss"],"amount_mode":"DEBIT_CREDIT_COLUMNS","thousand_separator":"."}""",
            json
        )
    }

    @Test
    fun `lua chon dai nhat co the co van duoi 8 KB`() {
        // 8 ô x nhãn 100 ký tự có dấu (3 byte mỗi ký tự): thực tế máy chủ chỉ trả nhãn <= 60 ký tự, 30 nhãn.
        val labels = (1..8).map { "ạ".repeat(99) + it }
        val d0 = MappingDraft(headers = labels, profileCode = null, amountMode = StatementAmountMode.AMOUNT_WITH_DIRECTION)
        val d = d0.visibleFields.withIndex().fold(d0) { acc, (i, f) -> acc.withColumn(f, labels[i]) }
            .copy(dateFormat = StatementDateFormat.DMY_SLASH)
        val bytes = d.toJson()?.toByteArray(Charsets.UTF_8)?.size
        assertNotNull(bytes)
        assertTrue("size=$bytes", bytes!! < 8192)
    }

    @Test
    fun `goi y da luu chi nhan cot co trong tep, giu cach ghi tien va dinh dang`() {
        val saved = SavedColumnMapping(
            accountId = "a", profile = "GENERIC",
            columns = mapOf(
                StatementColumnField.DATE to "Ngày GD",
                StatementColumnField.AMOUNT to "Số tiền",
                StatementColumnField.CONTENT to "Nhãn đã đổi",
                StatementColumnField.CREDIT to "Có"
            ),
            amountMode = StatementAmountMode.SIGNED,
            dateFormat = StatementDateFormat.YMD_DASH_TIME,
            thousandSeparator = StatementThousandSeparator.DOT
        )
        val d = draft().withSaved(saved)
        assertEquals(StatementAmountMode.SIGNED, d.amountMode)
        assertEquals("Ngày GD", d.labelOf(StatementColumnField.DATE))
        assertEquals("Số tiền", d.labelOf(StatementColumnField.AMOUNT))
        assertNull(d.labelOf(StatementColumnField.CONTENT))
        assertNull("ô không hiện ở cách ghi một cột", d.labelOf(StatementColumnField.CREDIT))
        assertEquals(StatementDateFormat.YMD_DASH_TIME, d.dateFormat)
        assertEquals(StatementThousandSeparator.DOT, d.thousandSeparator)
    }

    @Test
    fun `cau hinh da luu cua profile ngan hang khong co cot thi khong doi gi`() {
        val saved = SavedColumnMapping("a", "MB", emptyMap(), null, null, null)
        val before = draft()
        assertEquals(before, before.withSaved(saved))
    }

    @Test
    fun `ban nhap ban dau lay cach ghi tien tu required_fields`() {
        val info = MappingRequiredInfo(headers, listOf("date", "content", "amount"), "GENERIC")
        val d = MappingDraft.initial(info)
        assertEquals(StatementAmountMode.SIGNED, d.amountMode)
        assertEquals(headers, d.headers)
        assertTrue(d.saveForAccount)
        assertEquals(StatementThousandSeparator.COMMA, d.thousandSeparator)
        assertNull(d.dateFormat)
    }
}
