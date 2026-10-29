package com.pos.tax.reconciliation.data.remote.dto.cashbook

import com.pos.tax.reconciliation.data.remote.dto.auth.MeResponseDto
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hợp đồng JSON của M9 theo ADR-M9-0001 mục 6 (snake_case, tiền là số nguyên). */
class CashbookDtoTest {

    private val moshi = Moshi.Builder().build()
    private inline fun <reified T> toJson(value: T): String = moshi.adapter(T::class.java).toJson(value)
    private inline fun <reified T> fromJson(json: String): T = moshi.adapter(T::class.java).fromJson(json)!!

    @Test
    fun `lap phieu khong co expense_time thi khong gui truong do`() {
        val json = toJson(
            CreateExpenseRequestDto(
                id = "0192f0b3", categoryId = "c1", accountId = "a1", amount = 1_500_000,
                expenseTime = null, recipientName = "EVN Hà Nội", description = null
            )
        )
        assertTrue(json.contains("\"id\":\"0192f0b3\""))
        assertTrue(json.contains("\"category_id\":\"c1\""))
        assertTrue(json.contains("\"account_id\":\"a1\""))
        assertTrue(json.contains("\"amount\":1500000"))
        assertTrue(json.contains("\"recipient_name\":\"EVN Hà Nội\""))
        assertFalse(json.contains("expense_time"))
        assertFalse(json.contains("description"))
        // amount là số nguyên JSON, không phải chuỗi hay số thực (strict ở máy chủ).
        assertFalse(json.contains("\"amount\":\"") || json.contains("1500000.0"))
    }

    @Test
    fun `lap phieu co expense_time gui ISO co mui gio`() {
        val json = toJson(CreateExpenseRequestDto("i", "c", "a", 1, expenseTime = "2026-10-28T02:00:00Z"))
        assertTrue(json.contains("\"expense_time\":\"2026-10-28T02:00:00Z\""))
    }

    @Test
    fun `PATCH danh muc chi gui truong duoc dat va khong bao gio gui type`() {
        assertEquals("{\"status\":\"INACTIVE\"}", toJson(UpdateExpenseCategoryRequestDto(status = "INACTIVE")))
        val json = toJson(UpdateExpenseCategoryRequestDto(name = "Điện nước", isTaxDeductible = false))
        assertTrue(json.contains("\"name\":\"Điện nước\""))
        assertTrue(json.contains("\"is_tax_deductible\":false"))
        assertFalse(json.contains("type"))
    }

    @Test
    fun `tao danh muc va huy phieu dung ten truong`() {
        val create = toJson(CreateExpenseCategoryRequestDto("Tiền điện", "EXPENSE", true))
        assertTrue(create.contains("\"is_tax_deductible\":true"))
        assertTrue(create.contains("\"type\":\"EXPENSE\""))
        assertEquals("{\"reason\":\"Nhập nhầm\"}", toJson(VoidExpenseRequestDto("Nhập nhầm")))
    }

    @Test
    fun `doc phieu tu ADR gom ledger_entries khong co so du va co cu phap hai co thue`() {
        val dto = fromJson<ExpenseDto>(
            """
            {"id":"e1","expense_code":"PC000001","type":"EXPENSE","status":"ACTIVE",
             "category":{"id":"c1","name":"Tiền điện","is_tax_deductible":false},
             "account":{"id":"a1","name":"Tiền mặt","account_type":"CASH"},"is_tax_deductible":true,
             "amount":1500000,"expense_time":"2026-10-28T07:00:00.123456Z","recipient_name":"EVN Hà Nội",
             "description":"Tiền điện tháng 10","created_by":{"id":"u1","full_name":"Nguyễn Văn A"},
             "created_at":"2026-10-28T07:00:00.130000Z","voided_at":null,"voided_by":null,"void_reason":null,
             "ledger_entries":[{"id":"l1","txn_type":"EXPENSE_OUT","signed_amount":-1500000,
               "ref_type":"EXPENSE","occurred_at":"2026-10-28T07:00:00.128000Z"}]}
            """.trimIndent()
        )
        val e = dto.toDomain()
        assertEquals("PC000001", e.code)
        assertEquals(ExpenseType.EXPENSE, e.type)
        assertEquals(1_500_000L, e.amount)
        assertEquals(AccountType.CASH, e.account.accountType)
        // Cờ thuế của phiếu (tại thời điểm lập) khác cờ hiện hành của danh mục.
        assertEquals(true, e.isTaxDeductible)
        assertFalse(e.category.isTaxDeductible)
        assertEquals(-1_500_000L, e.ledgerEntries.single().signedAmount)
        assertFalse(e.ledgerEntries.single().isReversal)
        assertNull(e.voidedBy)
    }

    @Test
    fun `doc phieu da huy co nguoi huy ly do va dong doi ung`() {
        val e = fromJson<ExpenseDto>(
            """
            {"id":"e1","expense_code":"PT000015","type":"OTHER_INCOME","status":"VOIDED",
             "category":{"id":"c2","name":"Thanh lý"},"account":{"id":"a1","name":"VCB","account_type":"BANK"},
             "amount":300000,"expense_time":"2026-10-28T07:00:00Z","voided_at":"2026-10-28T08:00:00Z",
             "voided_by":{"id":"u9","full_name":"Chủ cửa hàng"},"void_reason":"Nhập nhầm",
             "ledger_entries":[
               {"id":"l1","txn_type":"INCOME_IN","signed_amount":300000,"ref_type":"EXPENSE","occurred_at":"2026-10-28T07:00:00Z"},
               {"id":"l2","txn_type":"INCOME_IN","signed_amount":-300000,"ref_type":"EXPENSE_VOID","occurred_at":"2026-10-28T08:00:00Z"}]}
            """.trimIndent()
        ).toDomain()
        assertEquals(ExpenseStatus.VOIDED, e.status)
        assertEquals(ExpenseType.OTHER_INCOME, e.type)
        assertEquals("Chủ cửa hàng", e.voidedBy?.fullName)
        assertEquals("Nhập nhầm", e.voidReason)
        assertTrue(e.ledgerEntries[1].isReversal)
        assertNull(e.isTaxDeductible) // API chưa trả cờ của phiếu: không bịa
    }

    @Test
    fun `doc danh sach phieu co summary va next_cursor, thieu summary thi null`() {
        val withSummary = fromJson<ExpenseListDto>(
            """{"items":[],"summary":{"total_expense":1500000,"total_other_income":300000,"count":2},"next_cursor":"abc","total":3}"""
        ).toDomain()
        assertEquals(1_500_000L, withSummary.summary?.totalExpense)
        assertEquals(300_000L, withSummary.summary?.totalOtherIncome)
        assertEquals(2L, withSummary.summary?.count)
        assertEquals("abc", withSummary.nextCursor)
        assertEquals(3L, withSummary.total)
        val without = fromJson<ExpenseListDto>("""{"items":[],"next_cursor":null,"total":0}""").toDomain()
        assertNull(without.summary)
        assertNull(without.nextCursor)
    }

    @Test
    fun `doc tai khoan de chon khong co so du`() {
        val a = fromJson<AccountOptionDto>(
            """{"id":"a1","name":"VCB 0123","account_type":"BANK","bank_name":"Vietcombank","is_default":true,"status":"CLOSED"}"""
        ).toDomain()
        assertEquals(AccountType.BANK, a.accountType)
        assertEquals(AccountStatus.CLOSED, a.status)
        assertFalse(a.isActive)
        assertEquals("Vietcombank", a.bankName)
    }

    @Test
    fun `doc bao cao co as_of breakdown va balance_after co the null`() {
        val r = fromJson<CashbookReportDto>(
            """
            {"account_id":null,"from":"2026-10-01","to":"2026-10-31","as_of":"2026-10-28T07:05:00.000000Z",
             "opening_balance":5000000,"total_in":300000,"total_out":3500000,"closing_balance":1800000,
             "breakdown":[{"txn_type":"EXPENSE_OUT","total_in":0,"total_out":1500000,"count":1}],
             "items":[{"id":"r1","account_id":"a1","account_name":"Tiền mặt","txn_type":"EXPENSE_OUT","signed_amount":-1500000,
               "balance_after":3500000,"ref_type":"EXPENSE","ref_id":"e1","expense_code":"PC000001","note":"x","occurred_at":"2026-09-30T17:00:00Z"},
              {"id":"r2","account_id":"a1","txn_type":"TRANSFER_OUT","signed_amount":-1,"occurred_at":"2026-10-01T00:00:00Z"}],
             "next_cursor":"eyJ0Ijoi","total":3}
            """.trimIndent()
        ).toDomain()
        assertNull(r.accountId)
        assertEquals("2026-10-28T07:05:00.000000Z", r.asOf)
        assertEquals(5_000_000L, r.openingBalance)
        assertEquals(1_800_000L, r.closingBalance)
        assertEquals(1_500_000L, r.breakdown.single().totalOut)
        assertEquals("PC000001", r.items[0].expenseCode)
        assertEquals(3_500_000L, r.items[0].balanceAfter)
        assertNull(r.items[1].balanceAfter)
        assertNull(r.items[1].expenseCode)
        assertEquals("eyJ0Ijoi", r.nextCursor)
    }

    @Test
    fun `auth me doc can_view_balances va subscription read_only, thieu thi mac dinh an toan`() {
        val me = fromJson<MeResponseDto>(
            """
            {"user":{"id":"u","store_id":"s","full_name":"A","role":"MANAGER","status":"ACTIVE"},
             "permissions":["cashbook.write"],"can_view_balances":true,
             "subscription":{"status":"EXPIRED","read_only":true}}
            """.trimIndent()
        )
        assertTrue(me.canViewBalances)
        assertTrue(me.subscription!!.readOnly)
        val old = fromJson<MeResponseDto>(
            """{"user":{"id":"u","store_id":"s","full_name":"A","role":"STAFF","status":"ACTIVE"},"permissions":[]}"""
        )
        assertFalse(old.canViewBalances) // máy chủ chưa trả thì coi là không xem được số dư
        assertNull(old.subscription)
        assertNotNull(old.user)
    }
}
