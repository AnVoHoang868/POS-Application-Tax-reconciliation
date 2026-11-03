package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.api.ReconciliationApiService
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.DashboardDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ReconDetailDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ReconItemDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ResolveRequestDto
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconFilter
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveAction
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveParams
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/** Tham số truy vấn (nhiều giá trị phân cách bằng dấu phẩy), thân resolve và ánh xạ lỗi của kho M10. */
class ReconciliationRepositoryImplTest {

    private val api = mockk<ReconciliationApiService>()
    private val repo = ReconciliationRepositoryImpl(api)

    private fun <T> ok(data: T) = Response.success(ApiEnvelope(success = true, data = data))

    @Test
    fun `danh sach gui result va processing_status nhieu gia tri phan cach dau phay, theo thu tu on dinh`() = runTest {
        val calls = mutableListOf<List<Any?>>()
        coEvery { api.list(any(), any(), any(), any(), any(), any()) } answers {
            calls += args
            ok(Page<ReconItemDto>(items = listOf(ReconItemDto(id = "r-1", result = "UNDERPAID", processingStatus = "UNHANDLED")), nextCursor = "c2"))
        }

        val page = (repo.list(
            ReconFilter(
                results = setOf(ReconResult.OVERPAID, ReconResult.UNDERPAID),
                statuses = setOf(ProcessingStatus.IGNORED, ProcessingStatus.RESOLVED),
                fromIso = "2026-11-01", toIso = "2026-11-03"
            ),
            cursor = "c1"
        ) as AppResult.Success).data

        val a = calls.single()
        assertEquals("UNDERPAID,OVERPAID", a[0])
        assertEquals("RESOLVED,IGNORED", a[1])
        assertEquals("2026-11-01", a[2])
        assertEquals("2026-11-03", a[3])
        assertEquals("c1", a[5])
        assertEquals("c2", page.nextCursor)
        assertEquals(ReconResult.UNDERPAID, page.items.single().result)
    }

    @Test
    fun `khong loc thi khong gui tham so`() = runTest {
        val calls = mutableListOf<List<Any?>>()
        coEvery { api.list(any(), any(), any(), any(), any(), any()) } answers {
            calls += args
            ok(Page<ReconItemDto>())
        }
        repo.list(ReconFilter(), null)
        assertEquals(null, calls.single()[0])
        assertEquals(null, calls.single()[1])
        assertEquals(null, calls.single()[5])
    }

    @Test
    fun `tong quan gui from va to`() = runTest {
        coEvery { api.dashboard("2026-11-01", "2026-11-03") } returns ok(DashboardDto())
        val r = repo.dashboard("2026-11-01", "2026-11-03")
        assertTrue(r is AppResult.Success)
        coVerify { api.dashboard("2026-11-01", "2026-11-03") }
    }

    @Test
    fun `resolve gui dung than, khong kem truong cua hanh dong khac`() = runTest {
        val body = slot<ResolveRequestDto>()
        coEvery { api.resolve("r-1", capture(body)) } returns ok(ReconDetailDto(id = "r-1", result = "MATCHED", processingStatus = "RESOLVED"))

        val r = repo.resolve("r-1", ResolveParams(ResolveAction.MATCH_TO_PAYMENT, "p-1", null, "Khách chuyển nhầm"))

        assertEquals("MATCH_TO_PAYMENT", body.captured.action)
        assertEquals("p-1", body.captured.paymentId)
        assertEquals(null, body.captured.categoryId)
        assertEquals("Khách chuyển nhầm", body.captured.note)
        assertEquals(ProcessingStatus.RESOLVED, (r as AppResult.Success).data.status)
    }

    @Test
    fun `chi tiet goi dung id`() = runTest {
        coEvery { api.detail("r-9") } returns ok(ReconDetailDto(id = "r-9"))
        assertEquals("r-9", ((repo.detail("r-9")) as AppResult.Success).data.id)
    }

    @Test
    fun `409 RECONCILIATION_ALREADY_RESOLVED giu nguyen ma va details`() = runTest {
        val json = """{"success":false,"data":null,"message":"Đã xử lý","error":{"code":"RECONCILIATION_ALREADY_RESOLVED"}}"""
        coEvery { api.resolve(any(), any()) } returns Response.error(409, json.toResponseBody("application/json".toMediaType()))
        val error = (repo.resolve("r", ResolveParams(ResolveAction.IGNORE, null, null, "ly do")) as AppResult.Failure).error as AppError.Api
        assertEquals("RECONCILIATION_ALREADY_RESOLVED", error.code)
        assertEquals(409, error.httpStatus)
    }

    @Test
    fun `422 RESOLUTION_NOT_ALLOWED giu ly do va so tien`() = runTest {
        val json = """{"success":false,"data":null,"message":"x","error":{"code":"RESOLUTION_NOT_ALLOWED","details":{"reason":"AMOUNT_MISMATCH","expected":310000,"actual":300000}}}"""
        coEvery { api.resolve(any(), any()) } returns Response.error(422, json.toResponseBody("application/json".toMediaType()))
        val error = (repo.resolve("r", ResolveParams(ResolveAction.MATCH_TO_PAYMENT, "p", null, "ly do")) as AppResult.Failure).error as AppError.Api
        assertEquals("AMOUNT_MISMATCH", error.details?.get("reason"))
        assertEquals(310000, (error.details?.get("expected") as Number).toInt())
    }

    // ------------------------------------------------------------ M10 pha 3b: S4 và S5

    @Test
    fun `khoan qua han gui cursor va tra grace_hours, items, next_cursor`() = runTest {
        var cursorSent: String? = "chua-goi"
        coEvery { api.unverifiedPayments(any(), any()) } answers {
            cursorSent = secondArg()
            ok(
                com.pos.tax.reconciliation.data.remote.dto.reconciliation.UnverifiedPageDto(
                    graceHours = 72,
                    items = listOf(com.pos.tax.reconciliation.data.remote.dto.reconciliation.UnverifiedItemDto(paymentId = "p-1", invoiceCode = "HD-1", overdueHours = 5)),
                    nextCursor = "c2"
                )
            )
        }
        val page = (repo.unverifiedPayments("c1") as AppResult.Success).data
        assertEquals("c1", cursorSent)
        assertEquals(72, page.graceHours)
        assertEquals("c2", page.nextCursor)
        assertEquals("HD-1", page.items.single().invoiceCode)
        assertNull((repo.unverifiedPayments(null) as AppResult.Success).let { cursorSent })
    }

    @Test
    fun `nhap tay gui dung than, 201 va 200 replayed deu la thanh cong`() = runTest {
        val body = slot<com.pos.tax.reconciliation.data.remote.dto.reconciliation.ManualTxnRequestDto>()
        coEvery { api.createBankTransaction(capture(body)) } returns Response.success(
            201,
            ApiEnvelope(
                success = true,
                data = com.pos.tax.reconciliation.data.remote.dto.reconciliation.ManualTxnResponseDto(
                    id = "t-1", accountName = "MB", amount = 279_000L, transactionType = "CREDIT",
                    reconciliation = com.pos.tax.reconciliation.data.remote.dto.reconciliation.ReconBriefDto("r-1", "UNMATCHED", "NO_CODE", "UNHANDLED")
                )
            )
        )
        val params = com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnParams(
            id = "t-1", accountId = "a-1", transactionTimeIso = "2026-11-03T05:00:00+07:00", amount = 279_000L,
            type = com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnType.CREDIT, description = "ck",
            sourceTransactionId = null, counterpartyName = null, counterpartyAccount = "0123456789"
        )
        val result = (repo.createManualTransaction(params) as AppResult.Success).data
        assertEquals("t-1", body.captured.id)
        assertEquals("CREDIT", body.captured.transactionType)
        assertEquals(279_000L, body.captured.amount)
        assertEquals("0123456789", body.captured.counterpartyAccount)
        assertNull(body.captured.sourceTransactionId)
        assertEquals(ReconResult.UNMATCHED, result.reconciliation?.result)
        assertTrue(result.reconciliation!!.needsAction)
        assertFalse(result.replayed)

        coEvery { api.createBankTransaction(any()) } returns Response.success(
            200,
            ApiEnvelope(
                success = true,
                data = com.pos.tax.reconciliation.data.remote.dto.reconciliation.ManualTxnResponseDto(id = "t-1", amount = 279_000L, replayed = true)
            )
        )
        assertTrue((repo.createManualTransaction(params) as AppResult.Success).data.replayed)
    }

    @Test
    fun `nhap tay - giu nguyen ma loi 409 SOURCE_ID_EXISTS va details, mat mang la loi mang`() = runTest {
        val json = """{"success":false,"data":null,"message":"x","error":{"code":"DUPLICATE_REQUEST","details":{"id":"t-1","reason":"SOURCE_ID_EXISTS"}}}"""
        coEvery { api.createBankTransaction(any()) } returns Response.error(409, json.toResponseBody("application/json".toMediaType()))
        val params = com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnParams(
            "t-1", "a-1", "2026-11-03T05:00:00+07:00", 1L,
            com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnType.DEBIT, null, "FT1", null, null
        )
        val error = (repo.createManualTransaction(params) as AppResult.Failure).error as AppError.Api
        assertEquals("DUPLICATE_REQUEST", error.code)
        assertEquals(409, error.httpStatus)
        assertEquals("SOURCE_ID_EXISTS", error.details?.get("reason"))

        coEvery { api.createBankTransaction(any()) } throws java.io.IOException()
        assertTrue((repo.createManualTransaction(params) as AppResult.Failure).error is AppError.Network)
    }

    @Test
    fun `mat mang khi doc hoac ghi tra ve loi mang`() = runTest {
        coEvery { api.detail(any()) } throws java.io.IOException()
        coEvery { api.resolve(any(), any()) } throws java.io.IOException()
        assertTrue((repo.detail("r") as AppResult.Failure).error is AppError.Network)
        assertTrue((repo.resolve("r", ResolveParams(ResolveAction.IGNORE, null, null, "ly do")) as AppResult.Failure).error is AppError.Network)
    }
}
