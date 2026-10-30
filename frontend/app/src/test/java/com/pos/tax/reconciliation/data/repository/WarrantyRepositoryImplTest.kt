package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.api.WarrantyApiService
import com.pos.tax.reconciliation.data.remote.dto.warranty.WarrantyItemDto
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyMatchType
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.squareup.moshi.Moshi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response

/** M6: DTO theo snake_case của schemas.py, bỏ qua trường thừa, ánh xạ trạng thái; repository chỉ GET với limit 50. */
class WarrantyRepositoryImplTest {
    private val api = mockk<WarrantyApiService>()
    private val repo = WarrantyRepositoryImpl(api)

    private fun <T> ok(data: T) = Response.success(ApiEnvelope(success = true, data = data))

    private val json = """
        {"invoice_detail_id":"d1","invoice_id":"i1","invoice_code":"HD-20261028-0001","sold_at":"2026-10-28T03:00:00Z",
         "product_id":"p1","product_name":"Samsung S24","sku":"SKU1","serial":"SN-1","line_type":"COMBO_CHILD",
         "combo_parent_product_name":"Combo A","quantity":"1.000","returned_quantity":"0.000","warranty_days":365,
         "warranty_start_date":"2026-10-28T03:00:00Z","warranty_end_date":"2027-10-28T16:59:59Z","status":"ACTIVE",
         "days_remaining":365,"customer":{"id":"c1","name":"A","phone":"0912345678","is_deleted":true},
         "match_type":"SERIAL","selling_price":99999999,"cost_price":1}
    """.trimIndent()

    @Test
    fun `doc dung ten truong snake_case, bo qua truong thua nhu gia`() {
        val dto = Moshi.Builder().build().adapter(WarrantyItemDto::class.java).fromJson(json)!!
        val item = dto.toDomain()
        assertEquals("d1", item.invoiceDetailId)
        assertEquals("HD-20261028-0001", item.invoiceCode)
        assertEquals(WarrantyStatus.ACTIVE, item.status)
        assertEquals(365, item.daysRemaining)
        assertEquals("Combo A", item.comboParentProductName)
        assertEquals(WarrantyMatchType.SERIAL, item.matchType)
        assertTrue(item.customer!!.isDeleted)
        assertEquals("0912345678", item.customer!!.phone)
    }

    @Test
    fun `trang thai la va khach an danh anh xa an toan`() {
        val dto = WarrantyItemDto(invoiceDetailId = "d", status = "WEIRD", customer = null, daysRemaining = null)
        val item = dto.toDomain()
        assertEquals(WarrantyStatus.NO_WARRANTY, item.status)
        assertNull(item.customer)
        assertNull(item.matchType)
    }

    @Test
    fun `tim goi search voi q limit 50 va cursor, tra items cursor total`() = runTest {
        coEvery { api.search("SN-1", 50, null) } returns ok(Page(listOf(WarrantyItemDto(invoiceDetailId = "d1", status = "ACTIVE")), "next", 7L))
        val res = repo.search("SN-1", null) as AppResult.Success
        assertEquals(listOf("d1"), res.data.items.map { it.invoiceDetailId })
        assertEquals("next", res.data.nextCursor)
        assertEquals(7L, res.data.total)
        coVerify(exactly = 1) { api.search("SN-1", 50, null) }
    }

    @Test
    fun `danh sach goi status dung ma may chu va chuyen cursor`() = runTest {
        coEvery { api.list("EXPIRING", 50, "c") } returns ok(Page(emptyList<WarrantyItemDto>(), null, 0L))
        val res = repo.list(WarrantyStatus.EXPIRING, "c") as AppResult.Success
        assertTrue(res.data.items.isEmpty())
        assertNull(res.data.nextCursor)
    }

    @Test
    fun `chi tiet doc mot WarrantyItem`() = runTest {
        coEvery { api.get("d9") } returns ok(WarrantyItemDto(invoiceDetailId = "d9", status = "RETURNED"))
        assertEquals(WarrantyStatus.RETURNED, (repo.get("d9") as AppResult.Success).data.status)
    }

    private fun <T> err(status: Int, code: String): Response<ApiEnvelope<T>> = Response.error(
        status,
        """{"success":false,"data":null,"message":"x","error":{"code":"$code","message":"x"}}"""
            .toResponseBody("application/json".toMediaType())
    )

    @Test
    fun `loi 403 404 500 giu ma loi may chu`() = runTest {
        coEvery { api.get("d1") } returns err(404, "NOT_FOUND")
        coEvery { api.search("q", 50, null) } returns err(403, "PERMISSION_DENIED")
        coEvery { api.list("ACTIVE", 50, null) } returns err(500, "INTERNAL_ERROR")
        assertEquals("NOT_FOUND", ((repo.get("d1") as AppResult.Failure).error as com.pos.tax.reconciliation.core.result.AppError.Api).code)
        assertEquals("PERMISSION_DENIED", ((repo.search("q", null) as AppResult.Failure).error as com.pos.tax.reconciliation.core.result.AppError.Api).code)
        assertEquals("INTERNAL_ERROR", ((repo.list(WarrantyStatus.ACTIVE, null) as AppResult.Failure).error as com.pos.tax.reconciliation.core.result.AppError.Api).code)
    }

    @Test
    fun `JSON khach null, phone null, days_remaining null, warranty_end_date null duoc doc dung`() {
        val j = """{"invoice_detail_id":"d2","invoice_code":"HD-1","sold_at":"2026-10-28T03:00:00Z","product_name":"P","serial":"S",
            "warranty_days":0,"warranty_end_date":null,"status":"NO_WARRANTY","days_remaining":null,"customer":null}"""
        val item = Moshi.Builder().build().adapter(WarrantyItemDto::class.java).fromJson(j)!!.toDomain()
        assertNull(item.customer)
        assertNull(item.daysRemaining)
        assertNull(item.warrantyEndDate)
        assertEquals(WarrantyStatus.NO_WARRANTY, item.status)
        val deleted = """{"invoice_detail_id":"d3","status":"ACTIVE","days_remaining":5,"customer":{"id":"c","name":"Cũ","phone":null,"is_deleted":true}}"""
        val d = Moshi.Builder().build().adapter(WarrantyItemDto::class.java).fromJson(deleted)!!.toDomain()
        assertNull(d.customer!!.phone)
        assertTrue(d.customer!!.isDeleted)
    }

    @Test
    fun `trang rong khi tim khong thay la thanh cong khong phai loi`() = runTest {
        coEvery { api.search("zz", 50, null) } returns ok(Page(emptyList<WarrantyItemDto>(), null, 0L))
        val res = repo.search("zz", null) as AppResult.Success
        assertTrue(res.data.items.isEmpty())
        assertEquals(0L, res.data.total)
    }
}
