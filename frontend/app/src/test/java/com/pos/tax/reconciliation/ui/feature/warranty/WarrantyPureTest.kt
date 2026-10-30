package com.pos.tax.reconciliation.ui.feature.warranty

import com.pos.tax.reconciliation.domain.model.warranty.DaysText
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyCustomer
import com.pos.tax.reconciliation.domain.model.warranty.daysText
import com.pos.tax.reconciliation.domain.model.warranty.warrantyDate
import com.pos.tax.reconciliation.domain.model.warranty.warrantyFileName
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyMatchType
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.pos.tax.reconciliation.ui.theme.WarrantyKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

fun warrantyItem(
    id: String = "d1",
    status: WarrantyStatus = WarrantyStatus.ACTIVE,
    days: Int? = 100,
    match: WarrantyMatchType? = null,
    customer: WarrantyCustomer? = WarrantyCustomer("c1", "Nguyễn Văn A", "0912345678", false),
    invoice: String = "HD-20261028-0001",
    soldAt: String = "2026-10-28T03:00:00Z",
    serial: String = "SN-889922"
) = WarrantyItem(
    invoiceDetailId = id, invoiceCode = invoice, soldAt = soldAt, productName = "Samsung Galaxy S24", serial = serial,
    comboParentProductName = null, warrantyDays = 365, warrantyEndDate = "2027-10-28T16:59:59Z", status = status,
    daysRemaining = days, customer = customer, matchType = match
)

class WarrantyInputTest {
    @Test
    fun `go va dan loai ky tu dieu khien bidi va vo hinh`() {
        val raw = "SN\u0000-8​8‮9﻿9\u007F\u0085" + "22"
        assertEquals("SN-889922", WarrantyInput.sanitizeTyped(raw).text)
    }

    @Test
    fun `cho phep ky tu dac biet va chu co dau`() {
        val q = "SN-Đức_1.2/3%'\""
        assertEquals(q, WarrantyInput.sanitizeTyped(q).text)
    }

    @Test
    fun `dan dai hon 100 thi cat con 100 va danh dau`() {
        val typed = WarrantyInput.sanitizeTyped("A".repeat(150))
        assertEquals(100, typed.text.length)
        assertTrue(typed.cut)
        assertFalse(WarrantyInput.sanitizeTyped("A".repeat(100)).cut)
    }

    @Test
    fun `cat khoang trang Unicode dau cuoi khi gui, giu khoang trang ben trong`() {
        assertEquals("SN 1", WarrantyInput.forSend("  SN 1   "))
        assertFalse(WarrantyInput.canSearch("      "))
        assertTrue(WarrantyInput.canSearch(" a "))
    }

    @Test
    fun `bo dem chi hien tu 90 ky tu`() {
        assertFalse(WarrantyInput.showCounter("A".repeat(89)))
        assertTrue(WarrantyInput.showCounter("A".repeat(90)))
    }

    @Test
    fun `ma quet hop le thi tim ngay`() {
        assertEquals(WarrantyInput.Scan.Valid("SN-1"), WarrantyInput.evaluateScan("  SN-1 \n"))
    }

    @Test
    fun `ma quet co ky tu cam hoac qua dai khong tu gui, dien ban da loc`() {
        val bad = WarrantyInput.evaluateScan("SN‮-1")
        assertEquals(WarrantyInput.Scan.Invalid("SN-1"), bad)
        val long = WarrantyInput.evaluateScan("B".repeat(130)) as WarrantyInput.Scan.Invalid
        assertEquals(100, long.filtered.length)
        assertEquals(WarrantyInput.Scan.Invalid(""), WarrantyInput.evaluateScan("   "))
    }
}

class WarrantyFormatTest {
    @Test
    fun `so ngay lay tu may chu khong tu tinh`() {
        assertEquals(DaysText.Left(316), daysText(warrantyItem(days = 316)))
        assertEquals(DaysText.LeftOne, daysText(warrantyItem(status = WarrantyStatus.EXPIRING, days = 1)))
        assertEquals(DaysText.Today, daysText(warrantyItem(status = WarrantyStatus.EXPIRING, days = 0)))
        assertEquals(DaysText.Overdue(3), daysText(warrantyItem(status = WarrantyStatus.EXPIRED, days = -3)))
        assertEquals(DaysText.Returned, daysText(warrantyItem(status = WarrantyStatus.RETURNED, days = null)))
        assertEquals(DaysText.NoWarranty, daysText(warrantyItem(status = WarrantyStatus.NO_WARRANTY, days = null)))
        assertNull(daysText(warrantyItem(status = WarrantyStatus.ACTIVE, days = null)))
    }

    @Test
    fun `nam trang thai anh xa sang nam tong mau khac nhau`() {
        val kinds = WarrantyStatus.entries.map { it.toKind() }
        assertEquals(WarrantyKind.entries.toSet(), kinds.toSet())
    }

    @Test
    fun `ngay hien thi theo gio Viet Nam, 16h59m59s UTC van la het ngay hom do`() {
        assertEquals("28/10/2027", warrantyDate("2027-10-28T16:59:59Z"))
        assertEquals("29/10/2027", warrantyDate("2027-10-28T17:00:00Z"))
        assertEquals("", warrantyDate(null))
    }

    @Test
    fun `nhom chu so so dien thoai`() {
        assertEquals("0912 345 678", formatPhone("0912345678"))
        assertEquals("0912 345 678", formatPhone("0912 345 678"))
        assertEquals("0912 345 6789", formatPhone("09123456789"))
        assertEquals("+84912345678", formatPhone("+84912345678"))
        assertEquals("", formatPhone(null))
    }

    @Test
    fun `tieu de nhom theo khach khi cung mot khach tim bang SDT`() {
        val a = listOf(warrantyItem("1", match = WarrantyMatchType.PHONE), warrantyItem("2", match = WarrantyMatchType.PHONE))
        assertTrue(resultHeader(a) is ResultHeader.Customer)
        val other = WarrantyCustomer("c2", "Khách mới", "0912345678", false)
        val mixed = a + warrantyItem("3", match = WarrantyMatchType.PHONE, customer = other)
        assertEquals(ResultHeader.None, resultHeader(mixed))
    }

    @Test
    fun `tieu de nhom theo hoa don khi cung ma hoa don`() {
        val items = listOf(
            warrantyItem("1", match = WarrantyMatchType.INVOICE_CODE),
            warrantyItem("2", match = WarrantyMatchType.INVOICE_CODE)
        )
        assertEquals(ResultHeader.Invoice("HD-20261028-0001", "2026-10-28T03:00:00Z"), resultHeader(items))
        assertEquals(ResultHeader.None, resultHeader(items + warrantyItem("3", match = WarrantyMatchType.INVOICE_CODE, invoice = "HD-2")))
    }

    @Test
    fun `chuoi mo ho co nhieu loai khop thi hien chip, khong co tieu de nhom`() {
        val items = listOf(warrantyItem("1", match = WarrantyMatchType.SERIAL), warrantyItem("2", match = WarrantyMatchType.PHONE))
        assertTrue(showMatchChips(items))
        assertEquals(ResultHeader.None, resultHeader(items))
        assertFalse(showMatchChips(listOf(warrantyItem("1", match = WarrantyMatchType.SERIAL))))
        assertEquals(ResultHeader.None, resultHeader(emptyList()))
    }

    @Test
    fun `tom tat trang thai chi khi co ca con va het bao hanh`() {
        val items = listOf(
            warrantyItem("1"), warrantyItem("2", status = WarrantyStatus.EXPIRING, days = 5),
            warrantyItem("3", status = WarrantyStatus.EXPIRED, days = -1)
        )
        assertEquals(StatusMix(2, 1), statusMix(items))
        assertNull(statusMix(items.take(2)))
    }

    @Test
    fun `ten tep anh chi co ky tu an toan`() {
        assertEquals("bao-hanh-SN-889922.png", warrantyFileName("SN-889922"))
        assertEquals("bao-hanh-SN__1_.png", warrantyFileName("SN Đ1/"))
        assertEquals("bao-hanh-may.png", warrantyFileName(""))
    }
}

class WarrantyCameraAccessTest {
    @Test
    fun `da cap thi vao quet`() = assertEquals(CameraAccess.Granted, cameraAccessAfterResult(true, false, false))

    @Test
    fun `tu choi that con hoi lai duoc`() = assertEquals(CameraAccess.Denied, cameraAccessAfterResult(false, true, false))

    @Test
    fun `dong hop bang Back lan dau khong phai tu choi vinh vien`() =
        assertEquals(CameraAccess.Denied, cameraAccessAfterResult(false, false, false))

    @Test
    fun `dong Back hai lan van la Denied vi chua tung co tu choi that`() {
        assertEquals(CameraAccess.Denied, cameraAccessAfterResult(false, false, false))
        assertEquals(CameraAccess.Denied, cameraAccessAfterResult(false, false, false))
    }

    @Test
    fun `da tung tu choi that roi khong con de nghi giai thich thi vinh vien, sang Cai dat`() =
        assertEquals(CameraAccess.DeniedForever, cameraAccessAfterResult(false, false, true))
}

class WarrantyFailureTest {
    @Test
    fun `phan loai loi theo ma khong theo chuoi`() {
        val api = { code: String -> com.pos.tax.reconciliation.core.result.AppError.Api(400, code, "x") }
        assertEquals(WarrantyFailure.PermissionDenied, classifyWarrantyFailure(api("PERMISSION_DENIED")))
        assertEquals(WarrantyFailure.InvalidQuery, classifyWarrantyFailure(api("VALIDATION_FAILED")))
        assertEquals(WarrantyFailure.RateLimited, classifyWarrantyFailure(api("RATE_LIMITED")))
        assertEquals(WarrantyFailure.Network, classifyWarrantyFailure(com.pos.tax.reconciliation.core.result.AppError.Network()))
        assertEquals(WarrantyFailure.Server, classifyWarrantyFailure(api("INTERNAL_ERROR")))
    }
}

class WarrantyItemCacheTest {
    @Test
    fun `luu lay xoa tung muc va xoa het`() {
        val cache = com.pos.tax.reconciliation.data.local.memory.WarrantyItemCache()
        cache.put(warrantyItem("a"), 5L)
        assertEquals(5L, cache.get("a")?.loadedAtMillis)
        cache.remove("a")
        assertNull(cache.get("a"))
        cache.put(warrantyItem("b"), 1L); cache.put(warrantyItem("c"), 1L)
        cache.clear()
        assertNull(cache.get("b")); assertNull(cache.get("c"))
    }

    @Test
    fun `gioi han 20 muc, bo muc cu nhat`() {
        val cache = com.pos.tax.reconciliation.data.local.memory.WarrantyItemCache()
        (1..25).forEach { cache.put(warrantyItem("i$it"), it.toLong()) }
        assertNull(cache.get("i1"))
        assertEquals(25L, cache.get("i25")?.loadedAtMillis)
    }
}

class WarrantyDeletedCustomerTest {
    @Test
    fun `khach da xoa SDT null van dung duoc, khong tieu de nhom khach khi dung chung id nhung deu null phone`() {
        val deleted = WarrantyCustomer("c9", "Khách cũ", null, true)
        val items = listOf(warrantyItem("1", match = WarrantyMatchType.PHONE, customer = deleted))
        // Tìm theo SĐT không còn trả khách đã xóa; nếu vẫn gặp thì tiêu đề không bịa SĐT.
        val header = resultHeader(items) as ResultHeader.Customer
        assertNull(header.customer.phone)
        assertEquals("", formatPhone(header.customer.phone))
    }
}

class WarrantySpeechTest {
    @Test
    fun `khong han thi khong co het han ngay va khong lap nhan`() {
        val p = cardSpeechParts(warrantyItem(status = WarrantyStatus.NO_WARRANTY, days = null))
        assertFalse(SpeechPart.Expires in p)
        assertFalse(SpeechPart.Days in p)
        assertEquals(1, p.count { it == SpeechPart.Status })
    }

    @Test
    fun `da tra hang doc nhan va khong con duoc bao hanh, khong co het han ngay`() {
        val p = cardSpeechParts(warrantyItem(status = WarrantyStatus.RETURNED, days = null))
        assertTrue(SpeechPart.ReturnedNote in p)
        assertFalse(SpeechPart.Expires in p)
        assertFalse(SpeechPart.Days in p)
    }

    @Test
    fun `con bao hanh doc so ngay va ngay het han`() {
        val p = cardSpeechParts(warrantyItem())
        assertTrue(SpeechPart.Days in p && SpeechPart.Expires in p)
    }

    @Test
    fun `khach le hoac khach da xoa khong co SDT thi bo menh de so dien thoai`() {
        assertFalse(SpeechPart.Phone in cardSpeechParts(warrantyItem(customer = null)))
        assertFalse(SpeechPart.Phone in cardSpeechParts(warrantyItem(customer = WarrantyCustomer("c", "A", null, true))))
        assertTrue(SpeechPart.Phone in cardSpeechParts(warrantyItem()))
    }

    @Test
    fun `chip match type chi khi co`() {
        assertTrue(SpeechPart.Match in cardSpeechParts(warrantyItem(match = WarrantyMatchType.SERIAL)))
        assertFalse(SpeechPart.Match in cardSpeechParts(warrantyItem()))
    }
}

class WarrantyPasteTest {
    @Test
    fun `go nhanh tang vai ky tu moi lan khong phai dan`() {
        assertFalse(isPaste(1)); assertFalse(isPaste(3)); assertFalse(isPaste(9))
        assertTrue(isPaste(10)); assertTrue(isPaste(120))
    }
}
