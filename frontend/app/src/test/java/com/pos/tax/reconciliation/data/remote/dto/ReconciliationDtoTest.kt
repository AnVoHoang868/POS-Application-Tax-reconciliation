package com.pos.tax.reconciliation.data.remote.dto

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.DashboardDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ImportPreviewDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ReconDetailDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ReconItemDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ResolveRequestDto
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveAction
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hợp đồng JSON M10 pha 2 (m10-spec 7.3, 7.6.4, 7.6.5, 7.6.9), mẫu theo phản hồi thật của backend. */
class ReconciliationDtoTest {

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    @Test
    fun `phan hoi ghi co results va replayed, khong co expected_results`() {
        val json = """
            {"import_batch_id":"b-1","dry_run":false,"replayed":true,"account_id":"a-1","profile_code":"MB",
             "date_range":{"from":"2026-09-30","to":"2026-10-31"},"total_rows":42,"credit_rows":30,"debit_rows":11,
             "new_rows":38,"duplicate_rows":3,"invalid_rows":[{"row":7,"reason":"DATE_INVALID"}],"balance_check":"PASSED",
             "opening_balance":1,"closing_balance":2,"statement_end_balance":2,"warnings":[],
             "results":{"matched":27,"manual_confirmed":2,"underpaid":0,"overpaid":0,"unmatched":1}}
        """.trimIndent()
        val dto = moshi.adapter(ImportPreviewDto::class.java).fromJson(json)!!
        val p = dto.toDomain("x", "y")
        assertTrue(p.replayed)
        assertTrue(p.isWriteResult)
        assertEquals(27, p.results?.matched)
        assertEquals(2, p.results?.manualConfirmed)
        assertEquals(1, p.results?.unmatched)
        assertEquals(1, p.results?.needAction)
        assertNull(p.expectedResults)
    }

    @Test
    fun `phan hoi xem truoc co expected_results that va khong phai ket qua ghi`() {
        val json = """{"dry_run":true,"total_rows":28,"new_rows":28,"expected_results":{"matched":20,"manual_confirmed":1,"underpaid":2,"overpaid":0,"unmatched":5}}"""
        val p = moshi.adapter(ImportPreviewDto::class.java).fromJson(json)!!.toDomain("b", "a")
        assertFalse(p.isWriteResult)
        assertFalse(p.replayed)
        assertEquals(20, p.expectedResults?.matched)
        assertEquals(7, p.expectedResults?.needAction)
        assertNull(p.results)
    }

    private val listJson = """
        {"success":true,"data":{"items":[{"id":"r-1","result":"UNDERPAID","discrepancy_reason":null,"processing_status":"UNHANDLED",
         "resolution_action":null,"payment_id":"p-1","expected_amount":279000,"actual_amount":259000,"difference_amount":-20000,
         "bank_transaction":{"id":"t-1","account_id":"a-1","account_name":"MB Bank","transaction_time":"2026-10-05T09:12:33+07:00",
         "amount":259000,"description":"PTK7M2Q9XR","counterparty_name":"NGUYEN VAN A","counterparty_account":"******1234"}},
         {"id":"r-2","result":"RESULT_MOI","processing_status":"TRANG_THAI_MOI","resolution_action":"HANH_DONG_MOI","truong_la":1,
         "bank_transaction":{"id":"t-2"}}],
         "next_cursor":"abc","total":null},"message":null,"error":null,"request_id":"x"}
    """.trimIndent()

    @Test
    fun `danh sach doc theo snake_case, che so tai khoan doi tac giu nguyen, total null`() {
        val type = Types.newParameterizedType(ApiEnvelope::class.java, Types.newParameterizedType(Page::class.java, ReconItemDto::class.java))
        val env = moshi.adapter<ApiEnvelope<Page<ReconItemDto>>>(type).fromJson(listJson)!!
        val page = env.data!!
        assertEquals("abc", page.nextCursor)
        assertNull(page.total)
        val item = page.items[0].toDomain()
        assertEquals(ReconResult.UNDERPAID, item.result)
        assertEquals(ProcessingStatus.UNHANDLED, item.status)
        assertEquals(-20_000L, item.differenceAmount)
        assertEquals(279_000L, item.expectedAmount)
        assertEquals("******1234", item.txn.counterpartyAccountMasked)
        assertEquals("NGUYEN VAN A", item.txn.counterpartyName)
        assertTrue(item.isUnderOrOver)
    }

    @Test
    fun `gia tri la khong lam vo, thanh UNKNOWN va hanh dong la thanh null, thieu truong dung mac dinh`() {
        val type = Types.newParameterizedType(ApiEnvelope::class.java, Types.newParameterizedType(Page::class.java, ReconItemDto::class.java))
        val env = moshi.adapter<ApiEnvelope<Page<ReconItemDto>>>(type).fromJson(listJson)!!
        val item = env.data!!.items[1].toDomain()
        assertEquals(ReconResult.UNKNOWN, item.result)
        assertEquals(ProcessingStatus.UNKNOWN, item.status)
        assertNull(item.resolutionAction)
        assertEquals(0L, item.actualAmount)
        assertNull(item.txn.counterpartyName)
    }

    @Test
    fun `chi tiet co goi y, khoan lien quan, allowed_actions va resolution`() {
        val json = """
            {"id":"r-1","result":"UNMATCHED","discrepancy_reason":"NO_CODE","processing_status":"RESOLVED",
             "reconciliation_time":"2026-11-03T08:00:00+07:00","expected_amount":0,"actual_amount":300000,"difference_amount":300000,
             "bank_transaction":{"id":"t-1","account_id":"a-1","account_name":"MB","provider":"MB","transaction_time":"2026-10-05T09:12:33+07:00",
              "imported_at":"2026-11-03T08:00:00+07:00","amount":300000,"balance_after_txn":2520696,"description":"noi dung","counterparty_name":"A",
              "counterparty_account":"******1234","transaction_type":"CREDIT","data_source":"MANUAL"},
             "related_payment":{"payment_id":"p-1","invoice_id":"i-1","invoice_code":"HD-1","invoice_status":"PENDING_PAYMENT",
              "transfer_code":"PTK7M2Q9XR","payment_amount":300000,"payment_status":"PENDING","confirmation_source":null,"confirmed_at":null,
              "account_id":"a-1","pending_expires_at":null},
             "suggestions":[{"payment_id":"p-1","invoice_id":"i-1","invoice_code":"HD-1","transfer_code":"PTK7M2Q9XR","payment_amount":300000,
              "created_at":"2026-10-05T07:00:00+07:00","same_amount":true,"difference_bp":0}],
             "allowed_actions":["MATCH_TO_PAYMENT","IGNORE","HANH_DONG_MOI"],
             "resolution":{"action":"IGNORE","note":"ly do","processed_at":"2026-11-03T09:00:00+07:00","processed_by":{"id":"u-1","display_name":"Admin"}}}
        """.trimIndent()
        val d = moshi.adapter(ReconDetailDto::class.java).fromJson(json)!!.toDomain()
        assertEquals(ReconResult.UNMATCHED, d.result)
        assertEquals("NO_CODE", d.discrepancyReason)
        assertTrue(d.isHandled)
        assertEquals(listOf(ResolveAction.MATCH_TO_PAYMENT, ResolveAction.IGNORE), d.allowedActions)
        assertEquals(1, d.suggestions.size)
        assertTrue(d.suggestions[0].sameAmount)
        assertEquals("HD-1", d.relatedPayment?.invoiceCode)
        assertEquals("PENDING_PAYMENT", d.relatedPayment?.invoiceStatus)
        assertEquals("Admin", d.resolution?.processedByName)
        assertEquals(ResolveAction.IGNORE, d.resolution?.action)
        assertTrue(d.txn.isManualEntry)
        assertEquals("MB", d.txn.provider)
        assertEquals(2_520_696L, d.txn.balanceAfter)
    }

    @Test
    fun `chi tiet chua xu ly khong co resolution va khoan lien quan`() {
        val d = moshi.adapter(ReconDetailDto::class.java).fromJson(
            """{"id":"r","result":"UNMATCHED","processing_status":"UNHANDLED","bank_transaction":{"id":"t","data_source":"STATEMENT_IMPORT"},"related_payment":null,"resolution":null}"""
        )!!.toDomain()
        assertNull(d.resolution)
        assertNull(d.relatedPayment)
        assertFalse(d.isHandled)
        assertFalse(d.txn.isManualEntry)
        assertTrue(d.allowedActions.isEmpty())
    }

    // ------------------------------------------------------------ M10 pha 3b: S4 và S5

    @Test
    fun `khoan xac nhan thu cong qua han doc dung ten truong cua backend va grace_hours`() {
        val json = """
            {"success":true,"data":{"grace_hours":72,"items":[{"payment_id":"p-1","invoice_id":"i-1","invoice_code":"HD-0001",
             "transfer_code":"PTK7M2Q9XR","payment_amount":279000,"account_id":"a-1","account_name":"MB Bank",
             "confirmed_at":"2026-10-30T09:00:00+07:00","confirmed_by":{"id":"u-1","display_name":"Lan"},"overdue_hours":30},
             {"payment_id":"p-2","invoice_id":"i-2","invoice_code":"HD-0002","transfer_code":null,"payment_amount":50000,
              "account_id":"a-1","account_name":"MB Bank","confirmed_at":"2026-10-29T09:00:00+07:00","confirmed_by":null,"overdue_hours":-3}],
             "next_cursor":"c2","total":null}}
        """.trimIndent()
        val type = Types.newParameterizedType(ApiEnvelope::class.java, com.pos.tax.reconciliation.data.remote.dto.reconciliation.UnverifiedPageDto::class.java)
        val env = moshi.adapter<ApiEnvelope<com.pos.tax.reconciliation.data.remote.dto.reconciliation.UnverifiedPageDto>>(type).fromJson(json)!!
        val page = env.data!!.toDomain()
        assertEquals(72, page.graceHours)
        assertEquals("c2", page.nextCursor)
        val first = page.items[0]
        assertEquals("HD-0001", first.invoiceCode)
        assertEquals("i-1", first.invoiceId)
        assertEquals("PTK7M2Q9XR", first.transferCode)
        assertEquals(279_000L, first.paymentAmount)
        assertEquals("Lan", first.confirmedByName)
        assertEquals(30, first.overdueHours)
        val second = page.items[1]
        assertNull(second.transferCode)
        assertNull(second.confirmedByName)
        assertEquals(0, second.overdueHours)
    }

    @Test
    fun `trang qua han thieu truong thi mac dinh 48 gio, khong vo`() {
        val dto = moshi.adapter(com.pos.tax.reconciliation.data.remote.dto.reconciliation.UnverifiedPageDto::class.java)
            .fromJson("""{"items":[]}""")!!
        val page = dto.toDomain()
        assertEquals(48, page.graceHours)
        assertTrue(page.items.isEmpty())
        assertNull(page.nextCursor)
        val zero = moshi.adapter(com.pos.tax.reconciliation.data.remote.dto.reconciliation.UnverifiedPageDto::class.java)
            .fromJson("""{"grace_hours":0,"items":[]}""")!!.toDomain()
        assertEquals(48, zero.graceHours)
    }

    @Test
    fun `than nhap tay chi gui truong co gia tri, so tien la so nguyen`() {
        val adapter = moshi.adapter(com.pos.tax.reconciliation.data.remote.dto.reconciliation.ManualTxnRequestDto::class.java)
        val debit = adapter.toJson(
            com.pos.tax.reconciliation.data.remote.dto.reconciliation.ManualTxnRequestDto(
                id = "id-1", accountId = "a-1", transactionTime = "2026-11-03T05:00:00+07:00", amount = 50_000L, transactionType = "DEBIT"
            )
        )
        assertEquals(
            """{"id":"id-1","account_id":"a-1","transaction_time":"2026-11-03T05:00:00+07:00","amount":50000,"transaction_type":"DEBIT"}""",
            debit
        )
        val credit = adapter.toJson(
            com.pos.tax.reconciliation.data.remote.dto.reconciliation.ManualTxnRequestDto(
                id = "id-2", accountId = "a-1", transactionTime = "2026-11-03T05:00:00+07:00", amount = 279_000L,
                transactionType = "CREDIT", description = "PTK7M2Q9XR", sourceTransactionId = "FT1",
                counterpartyName = "Nguyen Van A", counterpartyAccount = "0123456789"
            )
        )
        assertTrue(credit.contains("\"amount\":279000"))
        assertTrue(credit.contains("\"description\":\"PTK7M2Q9XR\""))
        assertTrue(credit.contains("\"source_transaction_id\":\"FT1\""))
        assertTrue(credit.contains("\"counterparty_account\":\"0123456789\""))
        assertFalse(credit.contains("store_id"))
    }

    @Test
    fun `phan hoi nhap tay moi (tien vao da khop) va gui lai replayed`() {
        val json = """
            {"id":"t-1","account_id":"a-1","account_name":"MB Bank","transaction_time":"2026-11-03T05:00:00+07:00","amount":279000,
             "description":"PTK7M2Q9XR","counterparty_name":null,"counterparty_account":null,"provider":"MANUAL",
             "imported_at":"2026-11-03T05:00:01+07:00","balance_after_txn":null,"transaction_type":"CREDIT","data_source":"MANUAL",
             "source_transaction_id":"MANUAL-t-1","import_batch_id":null,
             "reconciliation":{"id":"r-1","result":"MATCHED","discrepancy_reason":null,"processing_status":"RESOLVED"},"replayed":false}
        """.trimIndent()
        val adapter = moshi.adapter(com.pos.tax.reconciliation.data.remote.dto.reconciliation.ManualTxnResponseDto::class.java)
        val fresh = adapter.fromJson(json)!!.toDomain()
        assertFalse(fresh.replayed)
        assertEquals(279_000L, fresh.amount)
        assertEquals("MB Bank", fresh.accountName)
        assertEquals(com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnType.CREDIT, fresh.type)
        assertEquals(ReconResult.MATCHED, fresh.reconciliation?.result)
        assertEquals(ProcessingStatus.RESOLVED, fresh.reconciliation?.status)
        assertFalse(fresh.reconciliation!!.needsAction)
        val replay = adapter.fromJson(json.replace("\"replayed\":false", "\"replayed\":true"))!!.toDomain()
        assertTrue(replay.replayed)
    }

    @Test
    fun `phan hoi nhap tay tien ra khong co ket qua doi soat, ket qua la thi khong vo`() {
        val adapter = moshi.adapter(com.pos.tax.reconciliation.data.remote.dto.reconciliation.ManualTxnResponseDto::class.java)
        val debit = adapter.fromJson(
            """{"id":"t-2","amount":1000,"transaction_type":"DEBIT","reconciliation":null,"replayed":false,"truong_moi":1}"""
        )!!.toDomain()
        assertEquals(com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnType.DEBIT, debit.type)
        assertNull(debit.reconciliation)
        val odd = adapter.fromJson(
            """{"id":"t-3","amount":1,"transaction_type":"CREDIT","reconciliation":{"id":"r","result":"MOI_LA","processing_status":"MOI_LA"}}"""
        )!!.toDomain()
        assertEquals(ReconResult.UNKNOWN, odd.reconciliation?.result)
        assertEquals(ProcessingStatus.UNKNOWN, odd.reconciliation?.status)
        assertFalse(odd.reconciliation!!.needsAction)
    }

    @Test
    fun `than resolve khong gui truong thua (null bi bo)`() {
        val adapter = moshi.adapter(ResolveRequestDto::class.java)
        val ignore = adapter.toJson(ResolveRequestDto(action = "IGNORE", note = "ly do"))
        assertEquals("""{"action":"IGNORE","note":"ly do"}""", ignore)
        assertFalse(ignore.contains("payment_id"))
        assertFalse(ignore.contains("category_id"))
        val match = adapter.toJson(ResolveRequestDto(action = "MATCH_TO_PAYMENT", paymentId = "p-1", note = "n"))
        assertTrue(match.contains("\"payment_id\":\"p-1\""))
        assertFalse(match.contains("category_id"))
        val income = adapter.toJson(ResolveRequestDto(action = "RECORD_OTHER_INCOME", categoryId = "c-1", note = "n"))
        assertTrue(income.contains("\"category_id\":\"c-1\""))
        assertFalse(income.contains("payment_id"))
    }

    @Test
    fun `tong quan doc dung ten truong cua backend`() {
        val json = """
            {"period":{"from":null,"to":null},
             "counts_by_result":{"matched":27,"manual_confirmed":2,"underpaid":1,"overpaid":0,"unmatched":3},
             "counts_by_status":{"unhandled":4,"resolved":29,"ignored":0},
             "pending":{"count":4,"amount":859000},"unverified_payments":{"count":2,"grace_hours":48},"import_warning_days":7,
             "accounts":[{"account_id":"a-1","account_name":"MB","account_status":"ACTIVE","last_import_at":"2026-11-01T08:00:00+07:00",
              "import_overdue":false,"book_balance":2520696,"statement_balance":2520696,"statement_balance_at":"2026-11-01T07:00:00+07:00","difference":0},
              {"account_id":"a-2","account_name":"VTB","account_status":"ACTIVE","last_import_at":null,"import_overdue":true,
               "book_balance":100,"statement_balance":null,"statement_balance_at":null,"difference":null}]}
        """.trimIndent()
        val d = moshi.adapter(DashboardDto::class.java).fromJson(json)!!.toDomain()
        assertEquals(27, d.counts.matched)
        assertEquals(2, d.counts.manualConfirmed)
        assertEquals(1, d.counts.underpaid)
        assertEquals(3, d.counts.unmatched)
        assertEquals(4, d.pendingCount)
        assertEquals(859_000L, d.pendingAmount)
        assertEquals(2, d.unverifiedCount)
        assertEquals(48, d.graceHours)
        assertEquals(7, d.importWarningDays)
        assertEquals(4, d.unhandledCount)
        assertEquals(2, d.accounts.size)
        assertEquals(0L, d.accounts[0].difference)
        assertNull(d.accounts[1].statementBalance)
        assertNull(d.accounts[1].lastImportAtIso)
        assertTrue(d.accounts[1].importOverdue)
        assertFalse(d.isEmpty)
    }

    @Test
    fun `tong quan rong khi chua co ket qua va chua nhap sao ke`() {
        val d = moshi.adapter(DashboardDto::class.java).fromJson(
            """{"counts_by_result":{},"counts_by_status":{},"pending":{"count":0,"amount":0},"accounts":[{"account_id":"a","account_name":"MB","import_overdue":true,"book_balance":0}]}"""
        )!!.toDomain()
        assertTrue(d.isEmpty)
        assertEquals(7, d.importWarningDays)
        assertEquals(48, d.graceHours)
    }
}
