package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.data.remote.api.VoucherApiService
import com.pos.tax.reconciliation.data.remote.dto.voucher.VoucherCreateDto
import com.pos.tax.reconciliation.data.remote.dto.voucher.VoucherDto
import com.pos.tax.reconciliation.data.remote.dto.voucher.VoucherValidateRequestDto
import com.pos.tax.reconciliation.data.remote.dto.voucher.VoucherValidateResponseDto
import com.pos.tax.reconciliation.domain.model.voucher.DiscountType
import com.pos.tax.reconciliation.domain.model.voucher.VoucherForm
import com.pos.tax.reconciliation.domain.model.voucher.VoucherStatus
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import com.squareup.moshi.Moshi
import okhttp3.RequestBody
import okio.Buffer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class VoucherRepositoryImplTest {

    private val api = mockk<VoucherApiService>()
    private val moshi = Moshi.Builder().build()
    private val repo = VoucherRepositoryImpl(api, moshi)

    @Suppress("UNCHECKED_CAST")
    private fun RequestBody.asMap(): Map<String, Any?> {
        val buffer = Buffer().also { writeTo(it) }
        return moshi.adapter(Map::class.java).fromJson(buffer.readUtf8()) as Map<String, Any?>
    }

    private fun <T> ok(data: T) = Response.success(ApiEnvelope(success = true, data = data))

    private val dto = VoucherDto(id = "v1", code = "SALE10", discountType = "PERCENT", discountValue = 10)

    private fun form(type: DiscountType, max: Long? = 50_000L) = VoucherForm(
        code = " sale10 ", name = "  ", discountType = type, discountValue = 10,
        maxDiscountAmount = max, minOrderAmount = 100_000L, usageLimit = null, perCustomerLimit = 1,
        startDate = "2026-10-01T00:00:00Z", endDate = "2026-12-31T00:00:00Z"
    )

    @Test
    fun `create viet hoa ma va giu tran giam voi PERCENT`() = runTest {
        val body = slot<VoucherCreateDto>()
        coEvery { api.create(capture(body)) } returns ok(dto)

        repo.create(form(DiscountType.PERCENT))

        assertEquals("SALE10", body.captured.code)
        assertNull(body.captured.name)
        assertEquals("PERCENT", body.captured.discountType)
        assertEquals(50_000L, body.captured.maxDiscountAmount)
    }

    @Test
    fun `create bo tran giam voi FIXED_AMOUNT`() = runTest {
        val body = slot<VoucherCreateDto>()
        coEvery { api.create(capture(body)) } returns ok(dto.copy(discountType = "FIXED_AMOUNT"))

        repo.create(form(DiscountType.FIXED_AMOUNT))

        assertNull(body.captured.maxDiscountAmount)
    }

    @Test
    fun `setStatus chi gui trang thai`() = runTest {
        val body = slot<RequestBody>()
        coEvery { api.update("v1", capture(body)) } returns ok(dto.copy(status = "INACTIVE"))

        val result = repo.setStatus("v1", VoucherStatus.INACTIVE)

        assertEquals(mapOf<String, Any?>("status" to "INACTIVE"), body.captured.asMap())
        assertEquals(VoucherStatus.INACTIVE, (result as AppResult.Success).data.status)
    }

    @Test
    fun `update gui null tuong minh de bo gioi han`() = runTest {
        val body = slot<RequestBody>()
        coEvery { api.update("v1", capture(body)) } returns ok(dto)

        repo.update("v1", form(DiscountType.PERCENT).copy(usageLimit = null, perCustomerLimit = null, maxDiscountAmount = null))

        val map = body.captured.asMap()
        assertTrue(map.containsKey("usage_limit") && map["usage_limit"] == null)
        assertTrue(map.containsKey("per_customer_limit") && map["per_customer_limit"] == null)
        assertTrue(map.containsKey("max_discount_amount") && map["max_discount_amount"] == null)
        assertEquals("SALE10", map["code"])
        assertNull(map["name"])
    }

    @Test
    fun `update voi FIXED_AMOUNT khong gui tran giam`() = runTest {
        val body = slot<RequestBody>()
        coEvery { api.update("v1", capture(body)) } returns ok(dto)

        repo.update("v1", form(DiscountType.FIXED_AMOUNT, max = 50_000L))

        assertNull(body.captured.asMap()["max_discount_amount"])
    }

    @Test
    fun `setStatus tu choi EXPIRED vi no duoc tinh tu ngay ket thuc`() = runTest {
        val thrown = runCatching { repo.setStatus("v1", VoucherStatus.EXPIRED) }.exceptionOrNull()
        assertTrue(thrown is IllegalArgumentException)
    }

    @Test
    fun `validate viet hoa ma va map ket qua`() = runTest {
        val body = slot<VoucherValidateRequestDto>()
        coEvery { api.validate(capture(body)) } returns ok(
            VoucherValidateResponseDto(valid = false, reason = "VOUCHER_EXPIRED", message = "het han")
        )

        val check = (repo.validate(" sale10", 200_000L, "cust-1") as AppResult.Success).data

        assertEquals("SALE10", body.captured.code)
        assertEquals(200_000L, body.captured.orderAmount)
        assertEquals("cust-1", body.captured.customerId)
        assertFalse(check.valid)
        assertEquals("VOUCHER_EXPIRED", check.reason)
    }

    @Test
    fun `voucher da dung thi isUsed`() {
        assertTrue(dto.copy(usedCount = 2).toDomain().isUsed)
        assertFalse(dto.toDomain().isUsed)
    }
}
