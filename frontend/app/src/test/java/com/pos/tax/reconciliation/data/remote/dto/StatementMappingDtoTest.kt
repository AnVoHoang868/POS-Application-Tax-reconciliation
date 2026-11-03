package com.pos.tax.reconciliation.data.remote.dto

import com.pos.tax.reconciliation.data.remote.dto.reconciliation.SaveMappingRequestDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.SavedMappingDto
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementAmountMode
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementColumnField
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementDateFormat
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementThousandSeparator
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** GET/PUT /reconciliation/import-mapping (m10-spec 7.6.6; backend schemas.py::SavedMapping): snake_case, chịu trường lạ. */
class StatementMappingDtoTest {

    private val moshi = Moshi.Builder().build()
    private fun parse(json: String) = moshi.adapter(SavedMappingDto::class.java).fromJson(json)!!

    @Test
    fun `doc cau hinh da luu day du`() {
        val saved = parse(
            """{"account_id":"a-1","profile":"GENERIC","columns":{"date":"Ngày GD","content":"Diễn giải","amount":"Số tiền"},
               "date_formats":["dd/MM/yyyy HH:mm:ss"],"amount_mode":"SIGNED","thousand_separator":",",
               "confirmed_at":"2026-11-03T10:00:00+07:00","confirmed_by":"u-1","truong_la":1}"""
        ).toDomain()
        assertEquals("a-1", saved.accountId)
        assertEquals("GENERIC", saved.profile)
        assertEquals("Ngày GD", saved.columns[StatementColumnField.DATE])
        assertEquals("Số tiền", saved.columns[StatementColumnField.AMOUNT])
        assertEquals(StatementAmountMode.SIGNED, saved.amountMode)
        assertEquals(StatementDateFormat.DMY_SLASH_TIME, saved.dateFormat)
        assertEquals(StatementThousandSeparator.COMMA, saved.thousandSeparator)
    }

    @Test
    fun `profile ngan hang chi luu ma, cac phan khac null`() {
        val saved = parse(
            """{"account_id":"a-1","profile":"MB","columns":null,"date_formats":null,"amount_mode":null,"thousand_separator":null}"""
        ).toDomain()
        assertEquals("MB", saved.profile)
        assertTrue(saved.columns.isEmpty())
        assertNull(saved.amountMode)
        assertNull(saved.dateFormat)
        assertNull(saved.thousandSeparator)
    }

    @Test
    fun `khoa cot la va gia tri la bi bo qua, khong lam hong goi y`() {
        val saved = parse(
            """{"account_id":"a-1","columns":{"foo":"X","date":"Ngày"},"date_formats":["MM/dd/yyyy","dd-MM-yyyy"],
               "amount_mode":"KHAC","thousand_separator":";"}"""
        ).toDomain()
        assertEquals(mapOf(StatementColumnField.DATE to "Ngày"), saved.columns)
        assertNull(saved.amountMode)
        assertEquals(StatementDateFormat.DMY_DASH, saved.dateFormat)
        assertNull(saved.thousandSeparator)
    }

    @Test
    fun `phan hoi thieu moi truong van doc duoc`() {
        val saved = parse("{}").toDomain()
        assertEquals("", saved.accountId)
        assertTrue(saved.columns.isEmpty())
    }

    @Test
    fun `than PUT co account_id va mapping la doi tuong JSON, khong phai chuoi`() {
        val body = SaveMappingRequestDto(
            accountId = "a-1",
            mapping = mapOf("profile" to "GENERIC", "columns" to mapOf("date" to "Ngày"), "amount_mode" to "SIGNED")
        )
        val json = moshi.adapter(SaveMappingRequestDto::class.java).toJson(body)
        assertTrue(json, json.contains("\"account_id\":\"a-1\""))
        assertTrue(json, json.contains("\"mapping\":{"))
        assertTrue(json, json.contains("\"columns\":{\"date\":\"Ngày\"}"))
    }
}
