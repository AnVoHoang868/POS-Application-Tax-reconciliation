package com.pos.tax.reconciliation.core.network

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/** Endpoints whose `data` is null on success (saved import mapping that does not exist yet). */
class SafeApiCallNullableTest {

    @Test
    fun `success with null data is a success with null`() = runTest {
        val result = safeApiCallNullable<String> { Response.success(ApiEnvelope(success = true, data = null)) }
        assertEquals(AppResult.Success<String?>(null, null), result)
    }

    @Test
    fun `success with data returns the data`() = runTest {
        val result = safeApiCallNullable { Response.success(ApiEnvelope(success = true, data = "x")) }
        assertEquals("x", (result as AppResult.Success).data)
    }

    @Test
    fun `an error status is still a failure with its code`() = runTest {
        val json = """{"success":false,"data":null,"message":"m","error":{"code":"FORBIDDEN"}}"""
        val result = safeApiCallNullable<String> { Response.error(403, json.toResponseBody("application/json".toMediaType())) }
        val error = (result as AppResult.Failure).error as AppError.Api
        assertEquals("FORBIDDEN", error.code)
        assertTrue(error.httpStatus == 403)
    }
}
