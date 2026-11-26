package com.pos.tax.reconciliation.data.remote.dto.ai

import com.pos.tax.reconciliation.domain.model.ai.AiRole
import com.pos.tax.reconciliation.domain.model.ai.AiTurn
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** M13 JSON contract (snake_case) and the mapping to the domain. */
class AiChatDtoTest {

    private val moshi = Moshi.Builder().build()

    @Test
    fun `request body carries message and history with wire roles`() {
        val dto = ChatRequestDto(
            message = "Doanh thu?",
            history = listOf(AiTurn(AiRole.USER, "q").toDto(), AiTurn(AiRole.ASSISTANT, "a").toDto())
        )
        val json = moshi.adapter(ChatRequestDto::class.java).toJson(dto)
        assertTrue(json.contains("\"message\":\"Doanh thu?\""))
        assertTrue(json.contains("\"role\":\"user\""))
        assertTrue(json.contains("\"role\":\"assistant\""))
        assertTrue(json.contains("\"content\":\"a\""))
    }

    @Test
    fun `response with citations and usage maps to domain`() {
        val json = """
            {"answer":"Nop 1% [1].","tools_used":["get_revenue"],
             "citations":[
               {"n":1,"doc_number":"141/2026/NĐ-CP","doc_title":"Nghị định 141","article":"Điều 5","clause":"Khoản 2","amended_by":"Khoản 1, Điều 1, 141/2026/NĐ-CP"},
               {"n":2,"doc_number":"50/2026/TT-BTC","doc_title":"Thông tư 50","article":"Điều 3"}],
             "usage":{"period":"2026-10","used":4,"limit":100}}
        """.trimIndent()
        val answer = moshi.adapter(ChatResponseDto::class.java).fromJson(json)!!.toDomain()

        assertEquals("Nop 1% [1].", answer.answer)
        assertEquals(listOf("get_revenue"), answer.toolsUsed)
        assertEquals(2, answer.citations.size)
        val first = answer.citations[0]
        assertEquals(1, first.n)
        assertEquals("Điều 5", first.article)
        assertEquals("Khoản 2", first.clause)
        assertEquals("Khoản 1, Điều 1, 141/2026/NĐ-CP", first.amendedBy)
        // Missing clause and amended_by stay null.
        assertNull(answer.citations[1].clause)
        assertNull(answer.citations[1].amendedBy)
        assertEquals("2026-10", answer.usage.period)
        assertEquals(96, answer.usage.remaining)
        assertFalse(answer.usage.exhausted)
    }

    @Test
    fun `response without citations key gives an empty list`() {
        val json = """{"answer":"Khong tim thay","tools_used":[],"usage":{"period":"2026-10","used":100,"limit":100}}"""
        val answer = moshi.adapter(ChatResponseDto::class.java).fromJson(json)!!.toDomain()
        assertTrue(answer.citations.isEmpty())
        assertTrue(answer.usage.exhausted)
        assertEquals(0, answer.usage.remaining)
    }

    @Test
    fun `blank amended_by and clause become null`() {
        val c = CitationDto(n = 1, docNumber = "x", docTitle = "y", article = "Điều 1", clause = " ", amendedBy = "").toDomain()
        assertNull(c.clause)
        assertNull(c.amendedBy)
    }

    @Test
    fun `usage response parses`() {
        val usage = moshi.adapter(AiUsageDto::class.java).fromJson("""{"period":"2026-11","used":7,"limit":50}""")!!.toDomain()
        assertEquals(AiUsageSample.NOV, usage.period)
        assertEquals(43, usage.remaining)
    }

    private object AiUsageSample { const val NOV = "2026-11" }
}
