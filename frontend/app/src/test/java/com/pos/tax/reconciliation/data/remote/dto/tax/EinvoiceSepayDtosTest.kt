package com.pos.tax.reconciliation.data.remote.dto.tax

import com.pos.tax.reconciliation.domain.model.tax.AccountSelection
import com.pos.tax.reconciliation.domain.model.tax.MismatchReason
import com.pos.tax.reconciliation.domain.model.tax.MissingReason
import com.pos.tax.reconciliation.domain.model.tax.RetryAction
import com.pos.tax.reconciliation.domain.model.tax.SetupStatus
import com.pos.tax.reconciliation.domain.model.tax.SuspendedReason
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ánh xạ DTO của luồng SePay: trạng thái kết nối, khóa không lọt vào chuỗi, hóa đơn có trường mới, đối chiếu. */
class EinvoiceSepayDtosTest {

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()

    private val registrationJson = """
        {"provider_code":"SEPAY","registration_status":"ACCEPTED","registered_at":null,"registration_ref":null,"message":null,
         "tax_code_present":true,"einvoice_status":null,"einvoice_deadline":null,"overdue":false,
         "setup_status":"NEEDS_SELECTION","suspended_reason":null,"suspended_at":null,"credentials_saved":true,
         "client_id_masked":"ab***yz","provider_account_id":null,"template_code":null,"invoice_series":null,
         "seller_store_xid":null,"tax_authority_approved_date":null,"issuing_since":null,"setup_url":"https://sepay.vn/x",
         "accounts":[{"id":"acc-1","provider":"SEPAY","active":true,"tax_authority_approved_date":"2026-11-01",
           "templates":[{"template_code":"1","invoice_series":"C26TAA","invoice_label":"Hoa don GTGT"}]}]}
    """.trimIndent()

    @Test
    fun `dang ky doc trang thai ket noi, tai khoan va mau, chi co client id da che`() {
        val reg = moshi.adapter(RegistrationDto::class.java).fromJson(registrationJson)!!.toDomain()
        val setup = reg.setup
        assertEquals(SetupStatus.NEEDS_SELECTION, setup.status)
        assertTrue(setup.credentialsSaved)
        assertEquals("ab***yz", setup.clientIdMasked)
        assertEquals("https://sepay.vn/x", setup.setupUrl)
        assertEquals("acc-1", setup.accounts.single().id)
        assertEquals("1|C26TAA", setup.accounts.single().templates.single().key)
    }

    @Test
    fun `ban MOCK khong co setup_status thi coi nhu chua ket noi`() {
        val json = """{"provider_code":"MOCK","registration_status":"NONE","tax_code_present":true,"overdue":false}"""
        val setup = moshi.adapter(RegistrationDto::class.java).fromJson(json)!!.toDomain().setup
        assertEquals(SetupStatus.NOT_CONNECTED, setup.status)
        assertFalse(setup.credentialsSaved)
        assertTrue(setup.accounts.isEmpty())
    }

    @Test
    fun `tam ngung doc ly do, ma la khong lam vo`() {
        val suspended = registrationJson.replace("NEEDS_SELECTION", "SUSPENDED").replace("\"suspended_reason\":null", "\"suspended_reason\":\"QUOTA_EXHAUSTED\"")
        assertEquals(SuspendedReason.QUOTA_EXHAUSTED, moshi.adapter(RegistrationDto::class.java).fromJson(suspended)!!.toDomain().setup.suspendedReason)
        val odd = registrationJson.replace("NEEDS_SELECTION", "FUTURE_STATE")
        assertEquals(SetupStatus.UNKNOWN, moshi.adapter(RegistrationDto::class.java).fromJson(odd)!!.toDomain().setup.status)
        assertEquals(SuspendedReason.UNKNOWN, SuspendedReason.fromCode("NEW_REASON"))
        assertEquals(SuspendedReason.BILLING_UNPAID, SuspendedReason.fromCode("BILLING_UNPAID"))
        val legacy = registrationJson.replace("NEEDS_SELECTION", "SUSPENDED").replace("\"suspended_reason\":null", "\"suspended_reason\":\"QUOTA\"")
        assertEquals(SuspendedReason.UNKNOWN, moshi.adapter(RegistrationDto::class.java).fromJson(legacy)!!.toDomain().setup.suspendedReason)
    }

    @Test
    fun `khoa bi mat khong lot vao toString va duoc gui dung ten truong`() {
        val dto = CredentialsRequestDto("my-client", "super-secret")
        assertFalse(dto.toString().contains("super-secret"))
        assertFalse(dto.toString().contains("my-client"))
        val json = moshi.adapter(CredentialsRequestDto::class.java).toJson(dto)
        assertTrue(json.contains("\"client_id\":\"my-client\""))
        assertTrue(json.contains("\"client_secret\":\"super-secret\""))
    }

    @Test
    fun `lua chon tai khoan gui dung ten truong va bo qua truong null`() {
        val body = AccountSelectionRequestDto.from(AccountSelection("acc-1", "1", "C26TAA"))
        val json = moshi.adapter(AccountSelectionRequestDto::class.java).toJson(body)
        assertEquals("""{"provider_account_id":"acc-1","template_code":"1","invoice_series":"C26TAA"}""", json)
    }

    @Test
    fun `hoa don doc truong moi, thieu thi mac dinh an toan`() {
        val json = """{"id":"e1","status":"ISSUED","provider_code":"SEPAY","is_simulated":false,"files_available":true,"outbox_state":"DONE"}"""
        val e = moshi.adapter(EinvoiceDto::class.java).fromJson(json)!!.toDomain()
        assertTrue(e.filesAvailable)
        assertFalse(e.isSimulated)
        assertEquals("SEPAY", e.providerCode)
        val old = moshi.adapter(EinvoiceDto::class.java).fromJson("""{"id":"e2","status":"PENDING"}""")!!.toDomain()
        assertFalse(old.filesAvailable)
        assertFalse(old.isSimulated)
    }

    @Test
    fun `chi tiet giu cac truong moi khi doi sang model`() {
        val json = """{"id":"e1","status":"PENDING","files_available":false,"is_simulated":true,"provider_code":"MOCK","outbox_state":"POLLING","outbox":[]}"""
        val d = moshi.adapter(EinvoiceDetailDto::class.java).fromJson(json)!!.toDomain().einvoice
        assertTrue(d.isSimulated)
        assertEquals("MOCK", d.providerCode)
        assertTrue(d.isPolling)
    }

    @Test
    fun `gui lai doc RECOVERED, ly do thieu OUTCOME_UNKNOWN`() {
        assertEquals(RetryAction.RECOVERED, RetryDto("e1", "RECOVERED").toAction())
        assertEquals(RetryAction.NONE, RetryDto("e1", "SOMETHING_NEW").toAction())
        val item = MissingItemDto(invoiceId = "i1", reason = "OUTCOME_UNKNOWN").toDomain()
        assertEquals(MissingReason.OUTCOME_UNKNOWN, item.reason)
    }

    @Test
    fun `han ngach doc so con lai`() {
        val u = moshi.adapter(UsageDto::class.java).fromJson("""{"quota_remaining":42,"checked_at":"2026-11-23T01:00:00Z"}""")!!.toDomain()
        assertEquals(42, u.quotaRemaining)
    }

    @Test
    fun `doi chieu giu null khi danh sach bi cat, khong tu tinh`() {
        val json = """{"tax_year":2026,"quarter":4,"pos_revenue":1000000,"einvoice_total":null,"difference":null,"truncated":true,
            "item_count":1,"items":[{"reason":"LATE_ISSUED","invoice_id":"i1","invoice_code":"HD-1","provider_ref":null,
            "pos_amount":500000,"provider_amount":null},{"reason":"BRAND_NEW","invoice_id":null}]}"""
        val r = moshi.adapter(ReconciliationDto::class.java).fromJson(json)!!.toDomain()
        assertNull(r.einvoiceTotal)
        assertNull(r.difference)
        assertTrue(r.truncated)
        assertEquals(1_000_000L, r.posRevenue)
        assertEquals(MismatchReason.LATE_ISSUED, r.items[0].reason)
        assertNull(r.items[0].providerAmount)
        assertEquals(MismatchReason.UNKNOWN, r.items[1].reason)
        assertEquals("BRAND_NEW", r.items[1].reasonCode)
    }

    @Test
    fun `doi chieu day du doc tong va chenh lech`() {
        val json = """{"tax_year":2026,"quarter":3,"pos_revenue":900,"einvoice_total":800,"difference":100,"truncated":false,"item_count":0,"items":[]}"""
        val r = moshi.adapter(ReconciliationDto::class.java).fromJson(json)!!.toDomain()
        assertEquals(800L, r.einvoiceTotal)
        assertEquals(100L, r.difference)
        assertFalse(r.truncated)
    }
}
