package com.pos.tax.reconciliation.ui.feature.warranty

import android.content.Context
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.share.WarrantyCardRenderer
import com.pos.tax.reconciliation.core.share.WarrantyShareOptions
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import io.mockk.every
import io.mockk.mockk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nội dung chữ của ảnh chia sẻ (BR-M6-22, AC-M6-67, AC-M6-75), kiểm bằng ShareContent, không cần Canvas. */
class WarrantyShareContentTest {
    // Chuỗi giả: "s<id>" cộng các đối số, để biết chuỗi nào được dùng mà không cần tài nguyên Android.
    private val context = mockk<Context>().also { ctx ->
        every { ctx.getString(any()) } answers { "s${firstArg<Int>()}" }
        every { ctx.getString(any(), *anyVararg()) } answers {
            val args = (invocation.args[1] as Array<*>).joinToString("|")
            "s${firstArg<Int>()}:$args"
        }
    }
    private val renderer = WarrantyCardRenderer(context)
    private val options = WarrantyShareOptions(colors = warrantyShareColors(), asOfMillis = 1_793_000_000_000L)

    private fun noWarranty() = warrantyItem(status = WarrantyStatus.NO_WARRANTY, days = null)
        .copy(warrantyDays = 0, warrantyEndDate = null)

    @Test
    fun `anh chia se khong chua SDT khach`() {
        val item = warrantyItem()
        assertEquals("0912345678", item.customer?.phone)
        val texts = renderer.content(item, options).allTexts()
        assertTrue(texts.isNotEmpty())
        texts.forEach {
            assertFalse(it, it.contains("0912345678"))
            assertFalse(it, it.contains("912345678"))
            assertFalse(it, it.contains("0912 345 678"))
        }
        assertTrue(texts.contains("Nguyễn Văn A"))
    }

    @Test
    fun `chuoi anh chia se khong nhac gia SDT hay hoa don dien tu`() {
        // Đọc thẳng strings_m6.xml: các khóa m6_share_* (chữ cố định của ảnh) không có từ cấm.
        val xml = File("src/main/res/values/strings_m6.xml").readText()
        val shareStrings = Regex("""<string name="m6_share_[a-z_]+"[^>]*>([^<]*)</string>""").findAll(xml).map { it.groupValues[1] }.toList()
        assertTrue(shareStrings.isNotEmpty())
        shareStrings.forEach { s ->
            listOf("điện tử", "giá", "SĐT", "điện thoại", "tồn", "thanh toán").forEach { bad ->
                assertFalse("$s chứa $bad", s.lowercase().contains(bad.lowercase()))
            }
        }
    }

    @Test
    fun `NO_WARRANTY du lieu moi bo dong tai ngay lap lai`() {
        val content = renderer.content(noWarranty(), options)
        assertNull(content.asOfLine)
        // Pill và ô "Ngày hết hạn" vẫn nói "Không có hạn bảo hành".
        assertEquals("s${R.string.m6_status_no_warranty}", content.statusText)
        assertEquals("s${R.string.m6_status_no_warranty}", content.cells[1].value)
    }

    @Test
    fun `NO_WARRANTY lam moi that bai van giu dong luc xem theo AC-M6-75`() {
        assertNotNull(renderer.content(noWarranty(), options.copy(viewedOnly = true)).asOfLine)
    }

    @Test
    fun `trang thai con bao hanh van co dong tai ngay`() {
        assertNotNull(renderer.content(warrantyItem(), options).asOfLine)
    }

    @Test
    fun `ten cua hang chi hien khi co`() {
        assertNull(renderer.content(warrantyItem(), options).store)
        assertNull(renderer.content(warrantyItem(), options.copy(storeName = "  ")).store)
        assertEquals("Cửa hàng A", renderer.content(warrantyItem(), options.copy(storeName = "Cửa hàng A")).store)
    }
}
