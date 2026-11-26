package com.pos.tax.reconciliation.core.network

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.squareup.moshi.JsonEncodingException
import kotlinx.coroutines.CancellationException
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException

private const val UNKNOWN_CODE = "UNKNOWN"
private const val DEFAULT_ERROR_MESSAGE = "Đã xảy ra lỗi. Vui lòng thử lại."
private const val TIMEOUT_MESSAGE = "Máy chủ phản hồi chậm, hãy thử lại sau."

/** Hết thời gian chờ (SocketTimeoutException) khác mất mạng (UnknownHost, Connect...). */
internal fun IOException.toNetworkError(): AppError.Network =
    if (this is SocketTimeoutException) AppError.Network(TIMEOUT_MESSAGE, isTimeout = true) else AppError.Network()

/** Bọc lời gọi Retrofit trả về [ApiEnvelope] thành [AppResult]; lỗi giữ nguyên error.code. */
suspend fun <T : Any> safeApiCall(call: suspend () -> Response<ApiEnvelope<T>>): AppResult<T> {
    return execute(call) { env ->
        val data = env.data
        if (env.success && data != null) AppResult.Success(data, env.message) else null
    }
}

/** Dùng cho endpoint mà `data` có thể là null khi thành công (ví dụ cấu hình chưa lưu): null là kết quả hợp lệ. */
suspend fun <T : Any> safeApiCallNullable(call: suspend () -> Response<ApiEnvelope<T>>): AppResult<T?> {
    return execute(call) { env -> if (env.success) AppResult.Success<T?>(env.data, env.message) else null }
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
        AppResult.Failure(e.toNetworkError())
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
        AppResult.Failure(e.toNetworkError())
    } catch (e: Exception) {
        AppResult.Failure(AppError.Unknown(e))
    }
}

/** Thân nhị phân của một phản hồi tệp (ví dụ .xlsx) kèm tên tệp lấy từ `Content-Disposition` (có thể null). */
class BinaryBody(val bytes: ByteArray, val fileName: String?)

private val FILE_NAME_REGEX = Regex("""filename\*?=(?:UTF-8'')?"?([^";]+)"?""", RegexOption.IGNORE_CASE)

/** Tên tệp trong header `Content-Disposition`, null nếu không có. */
fun parseContentDispositionFileName(header: String?): String? =
    header?.let { FILE_NAME_REGEX.find(it)?.groupValues?.get(1)?.trim()?.takeIf { name -> name.isNotEmpty() } }

/**
 * Bọc lời gọi trả tệp nhị phân (không có khung [ApiEnvelope]). 2xx: trả byte; lỗi: máy chủ vẫn trả JSON bọc envelope
 * nên đọc `error.code` như [safeApiCall]. Không ghi nội dung tệp ra log.
 */
suspend fun safeApiCallBinary(call: suspend () -> Response<okhttp3.ResponseBody>): AppResult<BinaryBody> {
    return try {
        val res = call()
        val body = res.body()
        if (res.isSuccessful && body != null) {
            AppResult.Success(BinaryBody(body.bytes(), parseContentDispositionFileName(res.headers()["Content-Disposition"])))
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
        AppResult.Failure(e.toNetworkError())
    } catch (e: Exception) {
        AppResult.Failure(AppError.Unknown(e))
    }
}
