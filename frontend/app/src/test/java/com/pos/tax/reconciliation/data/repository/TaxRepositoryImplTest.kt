package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.data.remote.api.TaxApiService
import com.pos.tax.reconciliation.data.remote.dto.tax.DeclarationItemDto
import com.pos.tax.reconciliation.data.remote.dto.tax.DeclarationPageDto
import com.pos.tax.reconciliation.data.remote.dto.tax.DeclarationRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.FinalizeRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.ManualInputsDto
import com.pos.tax.reconciliation.data.remote.dto.tax.SubmittedRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.TaxDeclarationDto
import com.pos.tax.reconciliation.data.remote.dto.tax.TaxProfileDto
import com.pos.tax.reconciliation.data.remote.dto.tax.TaxProfileUpdateRequestDto
import com.pos.tax.reconciliation.domain.model.tax.DeclarationFilter
import com.pos.tax.reconciliation.domain.model.tax.DeclarationSpecParams
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.ManualInputs
import com.pos.tax.reconciliation.domain.model.tax.PitMethod
import com.pos.tax.reconciliation.domain.model.tax.ProvisionalMode
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.TaxProfileUpdate
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class TaxRepositoryImplTest {

    private val api = mockk<TaxApiService>()
    private val repo = TaxRepositoryImpl(api)

    private fun <T> ok(data: T, code: Int = 200): Response<ApiEnvelope<T>> =
        Response.success(ApiEnvelope(success = true, data = data), okhttp3.Response.Builder()
            .code(code).message("OK").protocol(okhttp3.Protocol.HTTP_1_1)
            .request(okhttp3.Request.Builder().url("http://localhost/").build()).build())

    private fun item(id: String = "d1") = DeclarationItemDto(id = id, taxYear = 2026, periodType = "QUARTER", periodNo = 3)

    private fun detailDto(id: String? = "d1") = TaxDeclarationDto(id = id, taxYear = 2026, periodType = "QUARTER", periodNo = 3)

    @Test
    fun `tao ban nhap 201 la created, 200 la tinh lai ban nhap co san`() = runTest {
        val spec = DeclarationSpecParams(2026, TaxPeriodType.QUARTER, 3)
        coEvery { api.createDeclaration(any()) } returns ok(detailDto(), 201)
        assertTrue(((repo.createDeclaration(spec, null)) as AppResult.Success).data.created)

        coEvery { api.createDeclaration(any()) } returns ok(detailDto(), 200)
        val again = repo.createDeclaration(spec, null) as AppResult.Success
        assertFalse(again.data.created)
        assertEquals("d1", again.data.declaration.id)
    }

    @Test
    fun `tao ban nhap gui dung ky, quy 3 la period_no 3, loai nam la 0`() = runTest {
        val body = slot<DeclarationRequestDto>()
        coEvery { api.createDeclaration(capture(body)) } returns ok(detailDto(), 201)
        repo.createDeclaration(DeclarationSpecParams(2026, TaxPeriodType.QUARTER, 3), null)
        assertEquals(DeclarationRequestDto(2026, "QUARTER", 3), body.captured)

        coEvery { api.preview(capture(body)) } returns ok(detailDto())
        repo.previewDeclaration(DeclarationSpecParams(2026, TaxPeriodType.ANNUAL_SETTLEMENT, 0), null)
        assertEquals(DeclarationRequestDto(2026, "ANNUAL_SETTLEMENT", 0), body.captured)
    }

    @Test
    fun `loi 409 giu nguyen ma loi va details declaration_id`() = runTest {
        val json = """{"success":false,"data":null,"message":"Kỳ đã chốt","error":{"code":"TAX_DECLARATION_FINALIZED","details":{"declaration_id":"abc","status":"FINALIZED"}}}"""
        coEvery { api.createDeclaration(any()) } returns Response.error(409, json.toResponseBody("application/json".toMediaType()))
        val error = (repo.createDeclaration(DeclarationSpecParams(2026, TaxPeriodType.QUARTER, 1), null) as AppResult.Failure).error as AppError.Api
        assertEquals("TAX_DECLARATION_FINALIZED", error.code)
        assertEquals(409, error.httpStatus)
        assertEquals("abc", error.details?.get("declaration_id"))
    }

    @Test
    fun `luu ho so gui du bay truong, ngay doi sang ISO`() = runTest {
        val body = slot<TaxProfileUpdateRequestDto>()
        coEvery { api.saveProfile(2026, capture(body)) } returns ok(TaxProfileDto(taxYear = 2026, exists = true))
        val res = repo.saveProfile(
            2026,
            TaxProfileUpdate(PitMethod.PROFIT_BASED, 2_000_000_000, VnDate(2021, 3, 4), "HN-01", ProvisionalMode.NONE, vatReductionEnabled = false, pitReductionEnabled = true)
        )
        assertTrue(res is AppResult.Success)
        assertEquals(
            TaxProfileUpdateRequestDto("PROFIT_BASED", 2_000_000_000, "2021-03-04", "HN-01", "NONE", false, true),
            body.captured
        )
    }

    @Test
    fun `danh sach gui bo loc va cursor, chuyen ket qua sang domain`() = runTest {
        coEvery { api.declarations(2026, "QUARTER", "DRAFT", any(), "cur") } returns
            ok(DeclarationPageDto(listOf(item("a"), item("b")), "next"))
        val res = repo.declarations(DeclarationFilter(2026, TaxPeriodType.QUARTER, DeclarationStatus.DRAFT), "cur") as AppResult.Success
        assertEquals(listOf("a", "b"), res.data.items.map { it.id })
        assertEquals("next", res.data.nextCursor)
        coVerify { api.declarations(2026, "QUARTER", "DRAFT", any(), "cur") }
    }

    @Test
    fun `khong co loc thi khong gui period_type va status`() = runTest {
        coEvery { api.declarations(2026, null, null, any(), null) } returns ok(DeclarationPageDto())
        val res = repo.declarations(DeclarationFilter(2026), null) as AppResult.Success
        assertTrue(res.data.items.isEmpty())
        assertNull(res.data.nextCursor)
    }

    @Test
    fun `mat mang tra ve loi Network khong nem ngoai le`() = runTest {
        coEvery { api.summary(2026) } throws IOException("offline")
        assertTrue((repo.summary(2026) as AppResult.Failure).error is AppError.Network)
    }

    @Test
    fun `quyet toan gui manual_inputs, loai khac khong gui`() = runTest {
        val body = slot<DeclarationRequestDto>()
        coEvery { api.createDeclaration(capture(body)) } returns ok(detailDto(), 200)
        repo.createDeclaration(DeclarationSpecParams(2026, TaxPeriodType.ANNUAL_SETTLEMENT, 0), ManualInputs(1_000_000, 5))
        assertEquals(ManualInputsDto(1_000_000, 5), body.captured.manualInputs)
        repo.createDeclaration(DeclarationSpecParams(2026, TaxPeriodType.QUARTER, 1), null)
        assertNull(body.captured.manualInputs)
    }

    @Test
    fun `chot gui inputs_hash cua ban dang xem va tra chi tiet moi`() = runTest {
        val body = slot<FinalizeRequestDto>()
        coEvery { api.finalizeDeclaration("d1", capture(body)) } returns ok(TaxDeclarationDto(id = "d1", taxYear = 2026, periodType = "QUARTER", status = "FINALIZED"))
        val res = repo.finalizeDeclaration("d1", "h".repeat(64)) as AppResult.Success
        assertEquals("h".repeat(64), body.captured.inputsHash)
        assertEquals(DeclarationStatus.FINALIZED, res.data.status)
    }

    @Test
    fun `loi chot TAX_DRAFT_STALE giu details current_inputs_hash`() = runTest {
        val json = """{"success":false,"data":null,"message":"x","error":{"code":"TAX_DRAFT_STALE","details":{"current_inputs_hash":"abc"}}}"""
        coEvery { api.finalizeDeclaration(any(), any()) } returns Response.error(409, json.toResponseBody("application/json".toMediaType()))
        val error = (repo.finalizeDeclaration("d1", "h") as AppResult.Failure).error as AppError.Api
        assertEquals("TAX_DRAFT_STALE", error.code)
        assertEquals("abc", error.details?.get("current_inputs_hash"))
    }

    @Test
    fun `ghi nhan da nop gui submitted_at va ma tiep nhan, bo sung goi dung id`() = runTest {
        val body = slot<SubmittedRequestDto>()
        coEvery { api.markSubmitted("d1", capture(body)) } returns ok(detailDto())
        repo.markSubmitted("d1", "2026-11-17T03:00:00Z", "REF-1")
        assertEquals(SubmittedRequestDto("2026-11-17T03:00:00Z", "REF-1"), body.captured)
        coEvery { api.amendDeclaration("d1") } returns ok(detailDto("d2"), 201)
        assertEquals("d2", (repo.amendDeclaration("d1") as AppResult.Success).data.id)
    }

    @Test
    fun `xuat Excel tra byte va ten tep tu Content-Disposition, loi 429 giu ma RATE_LIMITED`() = runTest {
        val xlsx = okhttp3.Response.Builder().code(200).message("OK").protocol(okhttp3.Protocol.HTTP_1_1)
            .request(okhttp3.Request.Builder().url("http://localhost/").build()).build()
        val raw = Response.success(
            byteArrayOf(1, 2, 3).toResponseBody("application/octet-stream".toMediaType()),
            okhttp3.Headers.headersOf("Content-Disposition", "attachment; filename=\"tokhai-2026-quarter-3-abc.xlsx\"")
        )
        coEvery { api.exportDeclaration("d1", any()) } returns raw
        val ok = repo.exportDeclaration("d1", false) as AppResult.Success
        assertEquals("tokhai-2026-quarter-3-abc.xlsx", ok.data.fileName)
        assertEquals(listOf<Byte>(1, 2, 3), ok.data.bytes.toList())

        val json = """{"success":false,"data":null,"message":"x","error":{"code":"RATE_LIMITED"}}"""
        coEvery { api.exportDeclaration("d1", any()) } returns Response.error(429, json.toResponseBody("application/json".toMediaType()))
        val failure = (repo.exportDeclaration("d1", false) as AppResult.Failure).error as AppError.Api
        assertEquals(429, failure.httpStatus)
        assertEquals("RATE_LIMITED", failure.code)
        assertTrue(xlsx.code == 200)
    }
}
