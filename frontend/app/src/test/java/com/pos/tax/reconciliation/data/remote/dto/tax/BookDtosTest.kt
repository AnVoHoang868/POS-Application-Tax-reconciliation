package com.pos.tax.reconciliation.data.remote.dto.tax

import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.BookCell
import com.pos.tax.reconciliation.domain.model.tax.BookColumnKind
import com.pos.tax.reconciliation.domain.model.tax.BookRowType
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Book DTO: exact big money, quantity as string, every row type, unknown values, nulls. Parsed with Moshi like Retrofit. */
class BookDtosTest {

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private fun parse(json: String) = moshi.adapter(BookDto::class.java).fromJson(json)!!.toDomain()

    private val s1a = """
        {"code":"S1A","title":"Sổ doanh thu bán hàng hóa, dịch vụ","form_ref":"S1a-HKD","column_source":"spec",
         "period_from":"2026-10-01","period_to":"2026-12-31",
         "store":{"name":"Cửa hàng A","tax_code":"0312345678","address":"1 Lê Lợi","location_code":null},
         "columns":[{"key":"date","label":"Ngày tháng","ref":"A","kind":"text","source":"spec"},
                    {"key":"description","label":"Diễn giải","ref":"B","kind":"text","source":"spec"},
                    {"key":"amount","label":"Số tiền","ref":"1","kind":"money","source":"spec"}],
         "rows":[{"row_type":"DATA","date":"2026-10-03","description":"Bán hàng","amount":10000000000000},
                 {"row_type":"DATA","date":"2026-10-04","description":"Trả hàng","amount":-500000},
                 {"row_type":"TOTAL","date":null,"description":"Cộng","amount":9999999500000}],
         "notes":["Dòng thuế chỉ để tham khảo."],"truncated":false}
    """.trimIndent()

    private val s2a = """
        {"code":"S2A","title":"S2a","form_ref":"S2a-HKD","column_source":"assumed","period_from":"2026-01-01","period_to":"2026-03-31",
         "store":{"name":"B","tax_code":null,"address":null,"location_code":null},
         "columns":[{"key":"name","label":"Ngành","ref":"A","kind":"text","source":"assumed"},
                    {"key":"qty","label":"Số lượng","ref":"B","kind":"qty","source":"spec"},
                    {"key":"revenue","label":"Doanh thu","ref":"1","kind":"money","source":"spec"}],
         "rows":[{"row_type":"SECTION","name":"Phân phối hàng hóa","qty":null,"revenue":null},
                 {"row_type":"DATA","name":"Gạo","qty":"1.500","revenue":3000000},
                 {"row_type":"SUBTOTAL","name":"Cộng nhóm","qty":null,"revenue":3000000},
                 {"row_type":"TOTAL","name":"Tổng","qty":null,"revenue":3000000}],
         "notes":[],"truncated":true,"campo_la":"bo qua"}
    """.trimIndent()

    @Test
    fun `S1A giu chinh xac tien 10^13 va so am, dong cuoi la TOTAL`() {
        val book = parse(s1a)
        assertEquals("S1A", book.code)
        assertEquals(VnDate(2026, 10, 1), book.periodFrom)
        assertEquals(10_000_000_000_000L, (book.rows[0].cell("amount") as BookCell.Money).value)
        assertEquals(-500_000L, (book.rows[1].cell("amount") as BookCell.Money).value)
        assertEquals(BookRowType.TOTAL, book.rows.last().type)
        assertEquals(9_999_999_500_000L, (book.rows.last().cell("amount") as BookCell.Money).value)
        assertEquals(BookCell.Text("Bán hàng"), book.rows[0].cell("description"))
        assertEquals(BookCell.Empty, book.rows.last().cell("date"))
        assertEquals(listOf("Dòng thuế chỉ để tham khảo."), book.notes)
        assertFalse(book.assumedLayout)
        assertFalse(book.truncated)
        assertFalse(book.isEmpty)
    }

    @Test
    fun `S2A co SECTION, SUBTOTAL, TOTAL, qty giu chuoi 3 chu so, cot assumed va truncated`() {
        val book = parse(s2a)
        assertEquals(listOf(BookRowType.SECTION, BookRowType.DATA, BookRowType.SUBTOTAL, BookRowType.TOTAL), book.rows.map { it.type })
        assertEquals(BookCell.Qty("1.500"), book.rows[1].cell("qty"))
        assertEquals(BookColumnKind.QTY, book.columns[1].kind)
        assertTrue(book.columns[0].assumed)
        assertTrue(book.assumedLayout)
        assertTrue(book.truncated)
        assertNull(book.store.taxCode)
    }

    @Test
    fun `row_type la khong vo, cot kind la hien nhu chu, tien khong nguyen roi ve chu`() {
        val json = s2a.replace("\"DATA\"", "\"MYSTERY\"").replace("\"kind\":\"qty\"", "\"kind\":\"weird\"")
            .replace("\"revenue\":3000000},\n", "\"revenue\":\"3.5\"},\n")
        val book = parse(json)
        assertEquals(BookRowType.UNKNOWN, book.rows[1].type)
        assertEquals(BookColumnKind.TEXT, book.columns[1].kind)
        assertEquals(BookCell.Text("1.500"), book.rows[1].cell("qty"))
        assertEquals(BookCell.Text("3.5"), book.rows[1].cell("revenue"))
        // UNKNOWN counts as a data row for the empty check.
        assertFalse(book.isEmpty)
    }

    @Test
    fun `chi co TOTAL bang 0 va SECTION thi la rong`() {
        val json = """
            {"code":"S1A","title":"t","form_ref":"f","column_source":"spec","period_from":"2026-10-01","period_to":"2026-10-02",
             "store":{"name":"s"},"columns":[{"key":"amount","label":"a","ref":"1","kind":"money","source":"spec"}],
             "rows":[{"row_type":"SECTION","amount":null},{"row_type":"TOTAL","amount":0}],"notes":[],"truncated":false}
        """.trimIndent()
        val book = parse(json)
        assertTrue(book.isEmpty)
        assertEquals(0L, (book.rows[1].cell("amount") as BookCell.Money).value)
        assertTrue(parse(json.replace("[{\"row_type\":\"SECTION\",\"amount\":null},{\"row_type\":\"TOTAL\",\"amount\":0}]", "[]")).isEmpty)
    }
}
