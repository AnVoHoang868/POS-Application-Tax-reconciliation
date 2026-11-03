package com.pos.tax.reconciliation.data.remote.dto

import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ImportPreviewDto
import com.pos.tax.reconciliation.domain.model.reconciliation.BalanceCheck
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hợp đồng JSON của POST /reconciliation/imports (m10-spec 7.3): snake_case, chịu trường lạ, không đọc expected_results. */
class ImportPreviewDtoTest {

    private val moshi = Moshi.Builder().build()
    private fun parse(json: String): ImportPreviewDto = moshi.adapter(ImportPreviewDto::class.java).fromJson(json)!!

    private val full = """
        {
          "import_batch_id": "b-1", "dry_run": true, "account_id": "a-1", "profile_code": "MB",
          "date_range": {"from": "2026-06-08", "to": "2026-09-08"},
          "total_rows": 143, "credit_rows": 60, "debit_rows": 83, "new_rows": 140, "duplicate_rows": 3,
          "invalid_rows": [{"row": 42, "reason": "DATE_INVALID"}],
          "balance_check": "PASSED", "opening_balance": 1409651, "closing_balance": 2520696,
          "statement_end_balance": 2520696, "warnings": ["ACCOUNT_NUMBER_NOT_IN_FILE"],
          "expected_results": {"matched": 0, "manual_confirmed": 0, "underpaid": 0, "overpaid": 0, "unmatched": 0}
        }
    """.trimIndent()

    @Test
    fun `doc day du truong theo snake_case`() {
        val p = parse(full).toDomain("x", "y")
        assertEquals("b-1", p.importBatchId)
        assertEquals("a-1", p.accountId)
        assertEquals("MB", p.profileCode)
        assertEquals("2026-06-08", p.dateFromIso)
        assertEquals("2026-09-08", p.dateToIso)
        assertEquals(143, p.totalRows)
        assertEquals(60, p.creditRows)
        assertEquals(83, p.debitRows)
        assertEquals(140, p.newRows)
        assertEquals(3, p.duplicateRows)
        assertEquals(1, p.invalidRows.size)
        assertEquals(42, p.invalidRows[0].row)
        assertEquals("DATE_INVALID", p.invalidRows[0].reason)
        assertEquals(BalanceCheck.PASSED, p.balanceCheck)
        assertEquals(1_409_651L, p.openingBalance)
        assertEquals(2_520_696L, p.statementEndBalance)
        assertEquals(listOf("ACCOUNT_NUMBER_NOT_IN_FILE"), p.warnings)
    }

    @Test
    fun `chiu duoc truong la ma backend them sau nay`() {
        val withExtra = full.replace("\"dry_run\": true", "\"dry_run\": true, \"new_field\": {\"a\": [1,2]}, \"another\": \"x\"")
        assertEquals(143, parse(withExtra).totalRows)
    }

    @Test
    fun `thieu truong thi dung gia tri mac dinh, khong nem loi`() {
        val p = parse("""{"total_rows": 5}""").toDomain("batch-sent", "acc-sent")
        assertEquals(5, p.totalRows)
        assertEquals("batch-sent", p.importBatchId)
        assertEquals("acc-sent", p.accountId)
        assertEquals(0, p.newRows)
        assertTrue(p.invalidRows.isEmpty())
        assertTrue(p.warnings.isEmpty())
        assertNull(p.dateFromIso)
        assertNull(p.openingBalance)
        assertEquals(BalanceCheck.SKIPPED, p.balanceCheck)
    }

    @Test
    fun `balance_check la hoac PARTIAL cu duoc coi nhu SKIPPED`() {
        assertEquals(BalanceCheck.SKIPPED, parse(full.replace("PASSED", "BRAND_NEW")).toDomain("b", "a").balanceCheck)
        assertEquals(BalanceCheck.SKIPPED, parse(full.replace("PASSED", "SKIPPED")).toDomain("b", "a").balanceCheck)
        assertEquals(BalanceCheck.SKIPPED, parse(full.replace("PASSED", "PARTIAL")).toDomain("b", "a").balanceCheck)
    }

    @Test
    fun `so du cuoi lay closing_balance neu thieu statement_end_balance`() {
        val json = full.replace("\"statement_end_balance\": 2520696,", "")
        assertEquals(2_520_696L, parse(json).toDomain("b", "a").statementEndBalance)
    }

    @Test
    fun `ngay khong co giao dich thi date_range null`() {
        val json = full.replace("{\"from\": \"2026-06-08\", \"to\": \"2026-09-08\"}", "{\"from\": null, \"to\": null}")
        val p = parse(json).toDomain("b", "a")
        assertNull(p.dateFromIso)
        assertNull(p.dateToIso)
    }

    @Test
    fun `ly do dong loi null thanh chuoi rong va duoc dich thanh chuoi chung`() {
        val p = parse("""{"invalid_rows": [{"row": 3}]}""").toDomain("b", "a")
        assertEquals("", p.invalidRows[0].reason)
    }
}
