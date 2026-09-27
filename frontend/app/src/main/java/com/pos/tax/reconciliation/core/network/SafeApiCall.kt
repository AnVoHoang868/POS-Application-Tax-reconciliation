package com.pos.tax.reconciliation.core.network

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import retrofit2.Response
import java.io.IOException

/**
 * Helper hàm dùng chung để bọc an toàn mọi lời gọi mạng Retrofit sang AppResult<T>
 */
suspend fun <T> safeApiCall(apiCall: suspend () -> Response<T>): AppResult<T> {
    return try {
        val response = apiCall()
        val body = response.body()
        if (response.isSuccessful && body != null) {
            AppResult.Success(body)
        } else {
            val errorMsg = response.errorBody()?.string() ?: response.message()
            AppResult.Failure(AppError.HttpError(response.code(), errorMsg))
        }
    } catch (e: IOException) {
        AppResult.Failure(AppError.NetworkError("Lỗi kết nối mạng: ${e.localizedMessage}"))
    } catch (e: Exception) {
        AppResult.Failure(AppError.UnknownError(e))
    }
}
