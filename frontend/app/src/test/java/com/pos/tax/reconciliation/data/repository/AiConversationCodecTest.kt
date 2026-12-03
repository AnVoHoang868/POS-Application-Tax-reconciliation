package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.domain.model.ai.AiCitation
import com.pos.tax.reconciliation.domain.model.ai.AiConversationLimits
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiConversationCodecTest {

    private val codec = AiCitationCodec(Moshi.Builder().build())

    @Test
    fun `citations round trip with every field`() {
        val list = listOf(
            AiCitation(1, "141/2026/NĐ-CP", "Nghị định", "Điều 5", "Khoản 2", "Khoản 1, Điều 1, 141/2026/NĐ-CP"),
            AiCitation(2, "50/2026/TT-BTC", "Thông tư", "Điều 3", null, null)
        )
        assertEquals(list, codec.decode(codec.encode(list)))
    }

    @Test
    fun `no citations is stored as null and reads back empty`() {
        assertNull(codec.encode(emptyList()))
        assertTrue(codec.decode(null).isEmpty())
        assertTrue(codec.decode("").isEmpty())
    }

    @Test
    fun `damaged json reads back as no citations instead of crashing`() {
        assertTrue(codec.decode("{not json").isEmpty())
    }

    @Test
    fun `title is the question on one line`() {
        assertEquals("Doanh thu hôm nay là bao nhiêu?", titleFromQuestion("  Doanh thu\n hôm   nay là bao nhiêu? "))
    }

    @Test
    fun `long question is cut to the title limit with an ellipsis`() {
        val title = titleFromQuestion("a ".repeat(100))
        assertEquals(AiConversationLimits.TITLE_MAX_CHARS, title.length)
        assertTrue(title.endsWith("…"))
    }
}
