package com.pos.tax.reconciliation.core.network

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.squareup.moshi.JsonEncodingException
import kotlinx.coroutines.CancellationException
import retrofit2.Response
import java.io.IOException

private const val UNKNOWN_CODE = "UNKNOWN"
private const val DEFAULT_ERROR_MESSAGE = "Đã xảy ra lỗi. Vui lòng thử lại."

/** Bọc lời gọi Retrofit trả về [ApiEnvelope] thành [AppResult]; lỗi giữ nguyên error.code. */
suspend fun <T : Any> safeApiCall(call: suspend () -> Response<ApiEnvelope<T>>): AppResult<T> {
    return execute(call) { env ->
        val data = env.data
        if (env.success && data != null) AppResult.Success(data, env.message) else null
    }
}

/** Endpoint có thể trả `data = null` khi thành công (ví dụ GET cấu hình chưa lưu): null là kết quả hợp lệ. */
suspend fun <T : Any> safeApiCallOptional(call: suspend () -> Response<ApiEnvelope<T>>): AppResult<T?> {
    return execute(call) { env -> if (env.success) AppResult.Success(env.data, env.message) else null }
}

/** Dùng cho endpoint thành công không có dữ liệu (xóa, đổi mật khẩu...). */
suspend fun safeApiCallUnit(call: suspend () -> Response<ApiEnvelope<Any>>): AppResult<Unit> {
    return execute(call) { env ->
        if (env.success) AppResult.Success(Unit, env.message) else null
    }
}

/** Dùng cho endpoint trả 204 (không có thân): xóa danh mục, xóa sản phẩm, xóa ảnh. */
suspend fun safeApiCallNoContent(call: suspend () -> Response<Unit>): AppResult<Unit> {
    return try {
        val res = call()
        if (res.isSuccessful) {
            AppResult.Success(Unit, null)
        } else {
            val env = ApiErrorParser.parse(res.errorBody()?.string())
            AppResult.Failure(
                AppError.Api(
                    httpStatus = res.code(),
                    code = env?.error?.code ?: UNKNOWN_CODE,
                    message = env?.message?.takeIf { it.isNotBlank() }
                        ?: res.message().takeIf { it.isNotBlank() }
                        ?: DEFAULT_ERROR_MESSAGE,
                    details = env?.error?.details,
                    requestId = env?.requestId
                )
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        AppResult.Failure(AppError.Network())
    } catch (e: Exception) {
        AppResult.Failure(AppError.Unknown(e))
    }
}

private suspend fun <T, R> execute(
    call: suspend () -> Response<ApiEnvelope<T>>,
    onSuccess: (ApiEnvelope<T>) -> AppResult<R>?
): AppResult<R> {
    return try {
        val res = call()
        val body = res.body()
        if (res.isSuccessful && body != null) {
            onSuccess(body)?.let { return it }
        }
        val env = body ?: ApiErrorParser.parse(res.errorBody()?.string())
        AppResult.Failure(
            AppError.Api(
                httpStatus = res.code(),
                code = env?.error?.code ?: UNKNOWN_CODE,
                message = env?.message?.takeIf { it.isNotBlank() }
                    ?: res.message().takeIf { it.isNotBlank() }
                    ?: DEFAULT_ERROR_MESSAGE,
                details = env?.error?.details,
                requestId = env?.requestId
            )
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: JsonEncodingException) {
        AppResult.Failure(AppError.Unknown(e))
    } catch (e: IOException) {
        AppResult.Failure(AppError.Network())
    } catch (e: Exception) {
        AppResult.Failure(AppError.Unknown(e))
    }
}
