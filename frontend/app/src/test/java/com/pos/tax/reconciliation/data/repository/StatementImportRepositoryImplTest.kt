package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.data.remote.api.ReconciliationApiService
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ImportPreviewDto
import com.pos.tax.reconciliation.domain.model.reconciliation.PreviewImportParams
import com.pos.tax.reconciliation.domain.model.reconciliation.StagedStatementFile
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementFormat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.Response

/** Thân multipart gửi lên: dry_run true khi xem trước, false khi ghi (cùng import_batch_id); tên tệp thật không đi lên máy chủ. */
class StatementImportRepositoryImplTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val api = mockk<ReconciliationApiService>()
    private val repo = StatementImportRepositoryImpl(api)

    private fun params(path: String, name: String, format: StatementFormat) = PreviewImportParams(
        accountId = "acc-1",
        importBatchId = "batch-1",
        file = StagedStatementFile(path, name, 10L, format)
    )

    private fun bodyText(body: RequestBody): String {
        val buffer = Buffer()
        body.writeTo(buffer)
        return buffer.readUtf8()
    }

    @Test
    fun `gui multipart voi dry_run true, account_id, import_batch_id va noi dung tep`() = runTest {
        val file = tmp.newFile("f1.csv").apply { writeText("ngay,so tien\n01/06/2026,1000\n") }
        val body = slot<RequestBody>()
        coEvery { api.importStatement(capture(body), any()) } returns
            Response.success(ApiEnvelope(success = true, data = ImportPreviewDto(totalRows = 1, newRows = 1)))

        val result = repo.preview(params(file.absolutePath, "saoke.csv", StatementFormat.CSV))

        assertTrue(result is AppResult.Success)
        val preview = (result as AppResult.Success).data
        assertEquals(1, preview.totalRows)
        assertEquals("batch-1", preview.importBatchId)
        assertEquals("acc-1", preview.accountId)
        val text = bodyText(body.captured)
        assertTrue(text.contains("name=\"dry_run\""))
        assertTrue(text.contains("name=\"account_id\""))
        assertTrue(text.contains("name=\"import_batch_id\""))
        assertTrue(text.contains("name=\"file\""))
        assertTrue(text.contains("acc-1"))
        assertTrue(text.contains("batch-1"))
        assertTrue(text.contains("01/06/2026,1000"))
        // dry_run chỉ mang giá trị true ở pha này.
        val dryRunValue = text.substringAfter("name=\"dry_run\"").substringAfter("\r\n\r\n").substringBefore("\r\n")
        assertEquals("true", dryRunValue)
        assertFalse(text.contains("false"))
    }

    @Test
    fun `ten tep that khong duoc gui len, dung ten trung tinh theo duoi`() = runTest {
        val file = tmp.newFile("f2.xlsx").apply { writeText("x") }
        val body = slot<RequestBody>()
        coEvery { api.importStatement(capture(body), any()) } returns
            Response.success(ApiEnvelope(success = true, data = ImportPreviewDto()))

        repo.preview(params(file.absolutePath, "saoke_NguyenVanA_thang9.xlsx", StatementFormat.XLSX))

        val text = bodyText(body.captured)
        assertFalse(text.contains("NguyenVanA"))
        assertFalse(text.contains("saoke_"))
        assertTrue(text.contains("filename=\"statement.xlsx\""))
        assertTrue(text.contains(StatementFormat.XLSX.mimeType))
    }

    @Test
    fun `than yeu cau la one-shot de bo ghi log HTTP bo qua noi dung`() = runTest {
        val file = tmp.newFile("f3.csv").apply { writeText("x") }
        val body = slot<RequestBody>()
        coEvery { api.importStatement(capture(body), any()) } returns
            Response.success(ApiEnvelope(success = true, data = ImportPreviewDto()))

        repo.preview(params(file.absolutePath, "a.csv", StatementFormat.CSV))

        assertTrue(body.captured.isOneShot())
    }

    @Test
    fun `tep tam khong con thi that bai ma khong goi may chu`() = runTest {
        val result = repo.preview(params(tmp.root.absolutePath + "/khong-co.csv", "a.csv", StatementFormat.CSV))
        assertTrue(result is AppResult.Failure)
        coVerify(exactly = 0) { api.importStatement(any(), any()) }
    }

    @Test
    fun `loi 422 giu nguyen error code va details`() = runTest {
        val file = tmp.newFile("f4.csv").apply { writeText("x") }
        val json = """{"success":false,"data":null,"message":"Số dư không khớp","error":{"code":"IMPORT_BALANCE_MISMATCH","details":{"check":"CHAIN","row":42}}}"""
        coEvery { api.importStatement(any(), any()) } returns Response.error(422, json.toResponseBody("application/json".toMediaType()))

        val error = (repo.preview(params(file.absolutePath, "a.csv", StatementFormat.CSV)) as AppResult.Failure).error as AppError.Api

        assertEquals("IMPORT_BALANCE_MISMATCH", error.code)
        assertEquals(422, error.httpStatus)
        assertEquals(42, (error.details?.get("row") as Number).toInt())
    }

    @Test
    fun `ghi gui dry_run false voi cung import_batch_id va dung thoi gian cho doc dai`() = runTest {
        val file = tmp.newFile("f6.csv").apply { writeText("ngay,so tien\n01/06/2026,1000\n") }
        val body = slot<RequestBody>()
        val tag = slot<com.pos.tax.reconciliation.core.network.LongReadTimeout>()
        coEvery { api.importStatement(capture(body), capture(tag)) } returns Response.success(
            ApiEnvelope(
                success = true,
                data = ImportPreviewDto(
                    totalRows = 1, newRows = 1, replayed = true,
                    results = com.pos.tax.reconciliation.data.remote.dto.reconciliation.ResultCountsDto(matched = 1)
                )
            )
        )

        val result = repo.commit(params(file.absolutePath, "saoke.csv", StatementFormat.CSV))

        val preview = (result as AppResult.Success).data
        assertTrue(preview.isWriteResult)
        assertTrue(preview.replayed)
        assertEquals(1, preview.results?.matched)
        val text = bodyText(body.captured)
        val dryRunValue = text.substringAfter("name=\"dry_run\"").substringAfter("\r\n\r\n").substringBefore("\r\n")
        assertEquals("false", dryRunValue)
        val batch = text.substringAfter("name=\"import_batch_id\"").substringAfter("\r\n\r\n").substringBefore("\r\n")
        assertEquals("batch-1", batch)
        assertTrue(body.captured.isOneShot())
        assertEquals(60, tag.captured.seconds)
    }

    @Test
    fun `xem truoc cung dung thoi gian cho doc 60 giay cua tai tep`() = runTest {
        val file = tmp.newFile("f7.csv").apply { writeText("x") }
        val tag = slot<com.pos.tax.reconciliation.core.network.LongReadTimeout>()
        coEvery { api.importStatement(any(), capture(tag)) } returns
            Response.success(ApiEnvelope(success = true, data = ImportPreviewDto()))
        repo.preview(params(file.absolutePath, "a.csv", StatementFormat.CSV))
        assertEquals(60, tag.captured.seconds)
    }

    @Test
    fun `ghi bi 409 IMPORT_IN_PROGRESS giu nguyen ma loi`() = runTest {
        val file = tmp.newFile("f8.csv").apply { writeText("x") }
        val json = """{"success":false,"data":null,"message":"Đang có lần nhập khác","error":{"code":"IMPORT_IN_PROGRESS","details":{"reason":"LOCK_TIMEOUT"}}}"""
        coEvery { api.importStatement(any(), any()) } returns Response.error(409, json.toResponseBody("application/json".toMediaType()))
        val error = (repo.commit(params(file.absolutePath, "a.csv", StatementFormat.CSV)) as AppResult.Failure).error as AppError.Api
        assertEquals("IMPORT_IN_PROGRESS", error.code)
        assertEquals(409, error.httpStatus)
        assertEquals("LOCK_TIMEOUT", error.details?.get("reason"))
    }

    @Test
    fun `mat mang tra ve loi mang`() = runTest {
        val file = tmp.newFile("f5.csv").apply { writeText("x") }
        coEvery { api.importStatement(any(), any()) } throws java.io.IOException()
        val result = repo.preview(params(file.absolutePath, "a.csv", StatementFormat.CSV))
        assertTrue((result as AppResult.Failure).error is AppError.Network)
    }
}
