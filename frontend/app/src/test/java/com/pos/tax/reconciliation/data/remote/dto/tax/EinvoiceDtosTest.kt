package com.pos.tax.reconciliation.data.remote.dto.tax

import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceStatus
import com.pos.tax.reconciliation.domain.model.tax.MissingReason
import com.pos.tax.reconciliation.domain.model.tax.RegistrationStatus
import com.pos.tax.reconciliation.domain.model.tax.RetryAction
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ánh xạ DTO hóa đơn điện tử: null ở các trường tùy chọn, mã lạ, tiền âm, thứ tự lịch sử gửi. Đọc bằng Moshi như Retrofit. */
class EinvoiceDtosTest {

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()

    private val pendingJson = """
        {"id":"e1","invoice_id":"i1","invoice_code":"HD-001","kind":"ORIGINAL","return_order_id":null,"original_id":null,
         "status":"PENDING","amount_total":150000,"vat_reduction_noted":true,"series":null,"number":null,
         "tax_authority_code":null,"provider_ref":null,"issued_at":null,"error_code":null,"error_message":null,
         "first_failed_at":null,"created_at":"2026-10-27T03:00:00.123456+00:00","attempt":2,"next_attempt_at":null,
         "outbox_state":null,"last_error":null,"needs_adjustment":false,"warning":null,"campo_la":"bo qua"}
    """.trimIndent()

    @Test
    fun `hoa don cho doc null o so, ky hieu, lan thu tiep, luot gui, phieu tra`() {
        val e = moshi.adapter(EinvoiceDto::class.java).fromJson(pendingJson)!!.toDomain()
        assertEquals(EinvoiceDocStatus.PENDING, e.status)
        assertEquals(EinvoiceKind.ORIGINAL, e.kind)
        assertNull(e.number)
        assertNull(e.series)
        assertNull(e.nextAttemptAt)
        assertNull(e.outboxState)
        assertNull(e.returnOrderId)
        assertEquals(150_000L, e.amountTotal)
        assertTrue(e.vatReductionNoted)
        assertEquals(2, e.attempt)
    }

    @Test
    fun `ma status va kind la khong lam vo, giu nguyen ma goc de hien thi`() {
        val json = pendingJson.replace("\"PENDING\"", "\"ARCHIVED\"").replace("\"ORIGINAL\"", "\"SUPPLEMENT\"")
        val e = moshi.adapter(EinvoiceDto::class.java).fromJson(json)!!.toDomain()
        assertEquals(EinvoiceDocStatus.UNKNOWN, e.status)
        assertEquals("ARCHIVED", e.statusCode)
        assertEquals(EinvoiceKind.UNKNOWN, e.kind)
        assertEquals("SUPPLEMENT", e.kindCode)
        assertFalse(e.status.canRetry)
    }

    @Test
    fun `hoa don dieu chinh co so tien am giu dung la Long`() {
        val json = pendingJson.replace("\"ORIGINAL\"", "\"ADJUSTMENT\"").replace("150000", "-9000000000000")
            .replace("\"original_id\":null", "\"original_id\":\"o1\"").replace("\"return_order_id\":null", "\"return_order_id\":\"r1\"")
        val e = moshi.adapter(EinvoiceDto::class.java).fromJson(json)!!.toDomain()
        assertEquals(-9_000_000_000_000L, e.amountTotal)
        assertEquals("o1", e.originalId)
        assertEquals("r1", e.returnOrderId)
        assertEquals(EinvoiceKind.ADJUSTMENT, e.kind)
    }

    @Test
    fun `trang va chi tiet doc outbox va sap xep tang dan theo thoi gian tao`() {
        val detail = pendingJson.dropLast(1) + ""","outbox":[
            {"id":"b","operation":"ISSUE","state":"DONE","attempt":2,"next_attempt_at":"2026-10-27T05:00:00Z","last_error":"loi","created_at":"2026-10-27T05:00:00Z"},
            {"id":"a","operation":"ISSUE","state":"FAILED","attempt":1,"next_attempt_at":"2026-10-27T04:00:00Z","last_error":null,"created_at":"2026-10-27T04:00:00Z"}]}"""
        val d = moshi.adapter(EinvoiceDetailDto::class.java).fromJson(detail)!!.toDomain()
        assertEquals(listOf("a", "b"), d.outbox.map { it.id })
        assertEquals("e1", d.einvoice.id)
        val page = """{"items":[$pendingJson],"next_cursor":"abc"}"""
        val p = moshi.adapter(EinvoicePageDto::class.java).fromJson(page)!!.toDomain()
        assertEquals("abc", p.nextCursor)
        assertEquals(1, p.items.size)
        val last = moshi.adapter(EinvoicePageDto::class.java).fromJson("""{"items":[],"next_cursor":null}""")!!.toDomain()
        assertNull(last.nextCursor)
    }

    @Test
    fun `phan hoi thu lai ma la coi nhu NONE`() {
        assertEquals(RetryAction.REQUEUED, moshi.adapter(RetryDto::class.java).fromJson("""{"id":"e1","action":"REQUEUED"}""")!!.toAction())
        assertEquals(RetryAction.DUE_NOW, moshi.adapter(RetryDto::class.java).fromJson("""{"id":"e1","action":"DUE_NOW"}""")!!.toAction())
        assertEquals(RetryAction.NONE, moshi.adapter(RetryDto::class.java).fromJson("""{"id":"e1","action":"NEW_THING"}""")!!.toAction())
    }

    @Test
    fun `dang ky doc han, overdue va khong dua ma tham chieu vao model`() {
        val json = """{"provider_code":"MOCK","registration_status":"REJECTED","registered_at":null,"registration_ref":"SECRET-REF",
            "message":"Sai MST","tax_code_present":false,"einvoice_status":"REQUIRED_PENDING_REGISTRATION",
            "einvoice_deadline":"2027-01-30","overdue":true}"""
        val r = moshi.adapter(RegistrationDto::class.java).fromJson(json)!!.toDomain()
        assertEquals(RegistrationStatus.REJECTED, r.status)
        assertEquals(EinvoiceStatus.REQUIRED_PENDING_REGISTRATION, r.obligation)
        assertEquals(VnDate(2027, 1, 30), r.deadline)
        assertTrue(r.overdue)
        assertFalse(r.taxCodePresent)
        assertEquals("Sai MST", r.message)
        assertFalse(r.toString().contains("SECRET-REF"))
        val unknown = moshi.adapter(RegistrationDto::class.java).fromJson("""{"registration_status":"WEIRD","einvoice_status":null}""")!!.toDomain()
        assertEquals(RegistrationStatus.UNKNOWN, unknown.status)
        assertNull(unknown.obligation)
        assertNull(unknown.deadline)
        assertFalse(unknown.overdue)
    }

    @Test
    fun `bao cao thieu doc ly do, hang chua co hoa don khong co id mo duoc`() {
        val json = """{"einvoice_status":"REGISTERED","count":2,"truncated":true,"items":[
            {"invoice_id":"i1","invoice_code":"HD-1","completed_at":"2026-10-20T03:00:00Z","payment_amount":200000,"einvoice_id":null,"reason":"NO_EINVOICE","error_message":null,"attempt":0,"warning":"EINVOICE_MISSING"},
            {"invoice_id":"i2","invoice_code":"HD-2","completed_at":"2026-10-21T03:00:00Z","payment_amount":300000,"einvoice_id":"e2","reason":"MOI_LA","error_message":"x","attempt":3,"warning":"EINVOICE_MISSING"}]}"""
        val m = moshi.adapter(MissingDto::class.java).fromJson(json)!!.toDomain()
        assertEquals(EinvoiceStatus.REGISTERED, m.obligation)
        assertTrue(m.truncated)
        assertEquals(MissingReason.NO_EINVOICE, m.items[0].reason)
        assertFalse(m.items[0].canOpen)
        assertEquals(MissingReason.UNKNOWN, m.items[1].reason)
        assertEquals("MOI_LA", m.items[1].reasonCode)
        assertTrue(m.items[1].canOpen)
        assertEquals(300_000L, m.items[1].paymentAmount)
    }
}
