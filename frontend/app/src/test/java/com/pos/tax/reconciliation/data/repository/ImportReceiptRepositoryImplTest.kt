package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.api.ImportReceiptApiService
import com.pos.tax.reconciliation.data.remote.dto.importreceipt.ImportReceiptCancelDto
import com.pos.tax.reconciliation.data.remote.dto.importreceipt.ImportReceiptCreateDto
import com.pos.tax.reconciliation.data.remote.dto.importreceipt.ImportReceiptDto
import com.pos.tax.reconciliation.data.remote.dto.importreceipt.ImportSupplierRefDto
import com.pos.tax.reconciliation.domain.model.importreceipt.CreateImportReceiptParams
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportLineParams
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptFilter
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class ImportReceiptRepositoryImplTest {

    private val api = mockk<ImportReceiptApiService>()
    private val repo = ImportReceiptRepositoryImpl(api)

    private fun <T> ok(data: T) = Response.success(ApiEnvelope(success = true, data = data))

    private val dto = ImportReceiptDto(
        id = "r1", receiptCode = "PN-0001", supplier = ImportSupplierRefDto("sup-1", "An Phát"),
        totalAmount = 100_000, paidAmount = 40_000, debtAmount = 60_000,
        debtRemainAmount = 25_000, debtStatus = "PARTIAL", status = "COMPLETED"
    )

    private fun params(paid: Long, accountId: String?, batch: String? = null, note: String? = null) =
        CreateImportReceiptParams(
            id = "id-1", supplierId = "sup-1", importTime = null,
            lines = listOf(ImportLineParams("p1", 2.0, 50_000, batch, null)),
            paidAmount = paid, accountId = accountId, dueDate = null, note = note
        )

    @Test
    fun `list bo khoang trang tu khoa gui ma trang thai va map trang ket qua`() = runTest {
        coEvery { api.list(any(), any(), any(), any(), any(), any(), any()) } returns ok(Page(listOf(dto), "next", 4L))

        val result = repo.list(ImportReceiptFilter(query = "  PN-01 ", status = ImportReceiptStatus.CANCELLED), "cur")

        coVerify { api.list("PN-01", null, "CANCELLED", null, null, 30, "cur") }
        val page = (result as AppResult.Success).data
        assertEquals("PN-0001", page.items.single().receiptCode)
        assertEquals(ImportReceiptStatus.COMPLETED, page.items.single().status)
        assertEquals(60_000L, page.items.single().debtAmount)
        // Còn nợ hiển thị theo khoản nợ hiện tại, không phải nợ lúc lập phiếu.
        assertEquals(25_000L, page.items.single().debtRemainAmount)
        assertEquals(true, page.items.single().hasOutstandingDebt)
        assertEquals(true, page.items.single().isDebtPartial)
        assertEquals("next", page.nextCursor)
        assertEquals(4L, page.total)
    }

    @Test
    fun `list voi tu khoa rong khong gui q`() = runTest {
        coEvery { api.list(any(), any(), any(), any(), any(), any(), any()) } returns ok(Page<ImportReceiptDto>(emptyList(), null, 0L))
        repo.list(ImportReceiptFilter(query = "  "), null)
        coVerify { api.list(null, null, null, null, null, 30, null) }
    }

    @Test
    fun `create gui id do client sinh va khong tra ngay thi bo tai khoan`() = runTest {
        val body = slot<ImportReceiptCreateDto>()
        coEvery { api.create(capture(body)) } returns ok(dto)

        repo.create(params(paid = 0, accountId = "acc1"))

        assertEquals("id-1", body.captured.id)
        assertEquals(0L, body.captured.paidAmount)
        assertNull(body.captured.accountId)
    }

    @Test
    fun `create co tra ngay thi gui tai khoan`() = runTest {
        val body = slot<ImportReceiptCreateDto>()
        coEvery { api.create(capture(body)) } returns ok(dto)

        repo.create(params(paid = 40_000, accountId = "acc1"))

        assertEquals("acc1", body.captured.accountId)
        assertEquals(40_000L, body.captured.paidAmount)
    }

    @Test
    fun `create cat khoang trang so lo ghi chu va bo truong rong`() = runTest {
        val body = slot<ImportReceiptCreateDto>()
        coEvery { api.create(capture(body)) } returns ok(dto)

        repo.create(params(paid = 0, accountId = null, batch = "  ", note = "  giao sớm "))

        assertNull(body.captured.lines.single().batchCode)
        assertEquals("giao sớm", body.captured.note)
        assertEquals(2.0, body.captured.lines.single().quantity, 0.0)
        assertEquals(50_000L, body.captured.lines.single().unitPrice)
    }

    @Test
    fun `cancel cat khoang trang ly do va tra phieu da map`() = runTest {
        val body = slot<ImportReceiptCancelDto>()
        coEvery { api.cancel("r1", capture(body)) } returns ok(dto.copy(status = "CANCELLED"))

        val result = repo.cancel("r1", "  Nhập nhầm ")

        assertEquals("Nhập nhầm", body.captured.reason)
        assertTrue((result as AppResult.Success).data.isCancelled)
    }
}
