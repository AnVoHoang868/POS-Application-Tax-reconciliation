package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.data.remote.api.ReconciliationApiService
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ImportPreviewDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.SaveMappingRequestDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.SavedMappingDto
import com.pos.tax.reconciliation.domain.model.reconciliation.PreviewImportParams
import com.pos.tax.reconciliation.domain.model.reconciliation.SaveMappingParams
import com.pos.tax.reconciliation.domain.model.reconciliation.StagedStatementFile
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementAmountMode
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementColumnField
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.Response

/** Phần chọn cột của StatementImportRepositoryImpl: form `mapping` của POST imports, GET và PUT import-mapping. */
class StatementMappingRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val api = mockk<ReconciliationApiService>()
    private val repo = StatementImportRepositoryImpl(api)

    private val mappingJson =
        """{"profile":"GENERIC","columns":{"date":"Ngày GD","amount":"Số tiền","content":"Diễn giải"},""" +
            """"date_formats":["dd/MM/yyyy HH:mm:ss"],"amount_mode":"SIGNED","thousand_separator":","}"""

    private fun params(path: String, mapping: String?) = PreviewImportParams(
        accountId = "acc-1",
        importBatchId = "batch-1",
        file = StagedStatementFile(path, "saoke.csv", 10L, StatementFormat.CSV),
        mappingJson = mapping
    )

    private fun bodyText(body: RequestBody): String {
        val buffer = Buffer()
        body.writeTo(buffer)
        return buffer.readUtf8()
    }

    private fun part(text: String, name: String) =
        text.substringAfter("name=\"$name\"").substringAfter("\r\n\r\n").substringBefore("\r\n")

    @Test
    fun `xem truoc co mapping gui them phan form mapping dung chuoi JSON`() = runTest {
        val file = tmp.newFile("m1.csv").apply { writeText("x") }
        val body = slot<RequestBody>()
        coEvery { api.importStatement(capture(body), any()) } returns
            Response.success(ApiEnvelope(success = true, data = ImportPreviewDto()))

        repo.preview(params(file.absolutePath, mappingJson))

        val text = bodyText(body.captured)
        assertTrue(text.contains("name=\"mapping\""))
        assertEquals(mappingJson, part(text, "mapping"))
        assertEquals("true", part(text, "dry_run"))
        assertEquals("batch-1", part(text, "import_batch_id"))
    }

    @Test
    fun `ghi gui cung chuoi mapping voi xem truoc`() = runTest {
        val file = tmp.newFile("m2.csv").apply { writeText("x") }
        val bodies = mutableListOf<RequestBody>()
        coEvery { api.importStatement(capture(bodies), any()) } returns
            Response.success(ApiEnvelope(success = true, data = ImportPreviewDto()))

        repo.preview(params(file.absolutePath, mappingJson))
        repo.commit(params(file.absolutePath, mappingJson))

        val preview = bodyText(bodies[0])
        val commit = bodyText(bodies[1])
        assertEquals(part(preview, "mapping"), part(commit, "mapping"))
        assertEquals("false", part(commit, "dry_run"))
    }

    @Test
    fun `khong co mapping thi khong gui phan mapping`() = runTest {
        val file = tmp.newFile("m3.csv").apply { writeText("x") }
        val body = slot<RequestBody>()
        coEvery { api.importStatement(capture(body), any()) } returns
            Response.success(ApiEnvelope(success = true, data = ImportPreviewDto()))

        repo.preview(params(file.absolutePath, null))

        assertFalse(bodyText(body.captured).contains("name=\"mapping\""))
    }

    @Test
    fun `phan mapping khong lam lo noi dung vao ten tep gui len`() = runTest {
        val file = tmp.newFile("m4.csv").apply { writeText("x") }
        val body = slot<RequestBody>()
        coEvery { api.importStatement(capture(body), any()) } returns
            Response.success(ApiEnvelope(success = true, data = ImportPreviewDto()))
        repo.preview(params(file.absolutePath, mappingJson))
        assertTrue(bodyText(body.captured).contains("filename=\"statement.csv\""))
    }

    // ------------------------------------------------------------ GET

    @Test
    fun `GET chua luu thi data null la thanh cong va tra null`() = runTest {
        coEvery { api.importMapping("acc-1") } returns Response.success(ApiEnvelope<SavedMappingDto>(success = true, data = null))

        val result = repo.savedMapping("acc-1")

        assertTrue(result is AppResult.Success)
        assertNull((result as AppResult.Success).data)
    }

    @Test
    fun `GET da luu tra cau hinh doi sang domain`() = runTest {
        coEvery { api.importMapping("acc-1") } returns Response.success(
            ApiEnvelope(
                success = true,
                data = SavedMappingDto(
                    accountId = "acc-1", profile = "GENERIC", columns = mapOf("date" to "Ngày GD"),
                    dateFormats = listOf("dd/MM/yyyy"), amountMode = "SIGNED", thousandSeparator = "."
                )
            )
        )
        val saved = (repo.savedMapping("acc-1") as AppResult.Success).data!!
        assertEquals("Ngày GD", saved.columns[StatementColumnField.DATE])
        assertEquals(StatementAmountMode.SIGNED, saved.amountMode)
    }

    @Test
    fun `GET loi 404 giu ma loi`() = runTest {
        val json = """{"success":false,"data":null,"message":"x","error":{"code":"NOT_FOUND"}}"""
        coEvery { api.importMapping(any()) } returns Response.error(404, json.toResponseBody("application/json".toMediaType()))
        val error = (repo.savedMapping("acc-9") as AppResult.Failure).error as AppError.Api
        assertEquals("NOT_FOUND", error.code)
        assertEquals(404, error.httpStatus)
    }

    @Test
    fun `GET mat mang tra loi mang`() = runTest {
        coEvery { api.importMapping(any()) } throws java.io.IOException()
        assertTrue((repo.savedMapping("acc-1") as AppResult.Failure).error is AppError.Network)
    }

    // ------------------------------------------------------------ PUT

    @Test
    fun `PUT gui account_id va mapping la doi tuong da doc tu chuoi`() = runTest {
        val body = slot<SaveMappingRequestDto>()
        coEvery { api.saveImportMapping(capture(body)) } returns Response.success(
            ApiEnvelope(success = true, data = SavedMappingDto(accountId = "acc-1", profile = "GENERIC"))
        )

        val result = repo.saveMapping(SaveMappingParams("acc-1", mappingJson))

        assertTrue(result is AppResult.Success)
        assertEquals("acc-1", body.captured.accountId)
        assertEquals("GENERIC", body.captured.mapping["profile"])
        assertEquals("SIGNED", body.captured.mapping["amount_mode"])
        assertEquals(listOf("dd/MM/yyyy HH:mm:ss"), body.captured.mapping["date_formats"])
        @Suppress("UNCHECKED_CAST")
        assertEquals("Số tiền", (body.captured.mapping["columns"] as Map<String, Any?>)["amount"])
        coVerify(exactly = 1) { api.saveImportMapping(any()) }
    }

    @Test
    fun `PUT cac loi 403 400 422 giu nguyen ma loi`() = runTest {
        listOf(
            403 to "SUBSCRIPTION_READ_ONLY", 400 to "VALIDATION_FAILED", 422 to "IMPORT_ACCOUNT_NOT_BANK", 404 to "NOT_FOUND"
        ).forEach { (status, code) ->
            val json = """{"success":false,"data":null,"message":"x","error":{"code":"$code"}}"""
            coEvery { api.saveImportMapping(any()) } returns Response.error(status, json.toResponseBody("application/json".toMediaType()))
            val error = (repo.saveMapping(SaveMappingParams("acc-1", mappingJson)) as AppResult.Failure).error as AppError.Api
            assertEquals(code, error.code)
            assertEquals(status, error.httpStatus)
        }
    }

    @Test
    fun `PUT mat mang tra loi mang`() = runTest {
        coEvery { api.saveImportMapping(any()) } throws java.io.IOException()
        assertTrue((repo.saveMapping(SaveMappingParams("acc-1", mappingJson)) as AppResult.Failure).error is AppError.Network)
    }
}
