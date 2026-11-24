package com.pos.tax.reconciliation.core.network

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class SafeApiCallTest {

    private fun errorBody(json: String) = json.toResponseBody("application/json".toMediaType())

    @Test
    fun `thanh cong tra ve data va message`() = runTest {
        val env = ApiEnvelope(success = true, data = "ok", message = "Xong")
        val result = safeApiCall { Response.success(env) }
        assertEquals(AppResult.Success("ok", "Xong"), result)
    }

    @Test
    fun `loi 4xx giu nguyen error code va details`() = runTest {
        val json = """{"success":false,"data":null,"message":"Hết hàng","error":{"code":"STOCK_INSUFFICIENT","details":{"product_id":"p1"}},"request_id":"r-1"}"""
        val result = safeApiCall<String> { Response.error(409, errorBody(json)) }
        val error = (result as AppResult.Failure).error as AppError.Api
        assertEquals(409, error.httpStatus)
        assertEquals("STOCK_INSUFFICIENT", error.code)
        assertEquals("Hết hàng", error.message)
        assertEquals("p1", error.details?.get("product_id"))
        assertEquals("r-1", error.requestId)
    }

    @Test
    fun `than loi khong phai JSON thi code la UNKNOWN`() = runTest {
        val result = safeApiCall<String> { Response.error(502, errorBody("<html>Bad gateway</html>")) }
        val error = (result as AppResult.Failure).error as AppError.Api
        assertEquals(502, error.httpStatus)
        assertEquals("UNKNOWN", error.code)
    }

    @Test
    fun `http 200 nhung success false van la loi`() = runTest {
        val env = ApiEnvelope<String>(success = false, message = "Sai", error = com.pos.tax.reconciliation.core.result.ApiError("VALIDATION_ERROR"))
        val result = safeApiCall { Response.success(env) }
        val error = (result as AppResult.Failure).error as AppError.Api
        assertEquals("VALIDATION_ERROR", error.code)
    }

    @Test
    fun `IOException thanh loi mang`() = runTest {
        val result = safeApiCall<String> { throw IOException("timeout") }
        assertTrue((result as AppResult.Failure).error is AppError.Network)
    }

    @Test
    fun `ngoai le khac thanh Unknown`() = runTest {
        val result = safeApiCall<String> { throw IllegalStateException("boom") }
        assertTrue((result as AppResult.Failure).error is AppError.Unknown)
    }

    @Test
    fun `safeApiCallUnit chap nhan data null`() = runTest {
        val env = ApiEnvelope<Any>(success = true, data = null, message = "Đã đổi")
        val result = safeApiCallUnit { Response.success(env) }
        assertEquals(AppResult.Success(Unit, "Đã đổi"), result)
    }

    @Test
    fun `ApiErrorParser tra null voi chuoi rong`() {
        assertNull(ApiErrorParser.parse(""))
        assertNull(ApiErrorParser.parse(null))
    }

    private fun networkErrorOf(throwable: IOException): AppError {
        val binary = kotlinx.coroutines.runBlocking { safeApiCallBinary { throw throwable } }
        return (binary as AppResult.Failure).error
    }

    @Test
    fun `SocketTimeoutException la Network isTimeout`() {
        val error = networkErrorOf(java.net.SocketTimeoutException("timeout")) as AppError.Network
        assertTrue(error.isTimeout)
        assertEquals("Máy chủ phản hồi chậm, hãy thử lại sau.", error.message)
    }

    @Test
    fun `UnknownHost va Connect van la mat mang khong phai timeout`() {
        listOf(java.net.UnknownHostException("h"), java.net.ConnectException("c")).forEach {
            val error = networkErrorOf(it) as AppError.Network
            assertFalse(error.isTimeout)
            assertEquals(AppError.Network().message, error.message)
        }
    }

    @Test
    fun `safeApiCall va NoContent cung phan biet timeout`() = runTest {
        val a = safeApiCall<String> { throw java.net.SocketTimeoutException() }
        assertTrue(((a as AppResult.Failure).error as AppError.Network).isTimeout)
        val b = safeApiCallNoContent { throw java.net.UnknownHostException() }
        assertFalse(((b as AppResult.Failure).error as AppError.Network).isTimeout)
    }
}
