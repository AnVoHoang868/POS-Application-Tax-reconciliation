package com.pos.tax.reconciliation.core.result

sealed interface AppResult<out T> {
    data class Success<out T>(val data: T, val message: String? = null) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
    data object Loading : AppResult<Nothing>
}

sealed class AppError(open val message: String) {
    /** Lỗi từ máy chủ: giữ nguyên error.code và details. Logic dựa vào [code], không so chuỗi message. */
    data class Api(
        val httpStatus: Int,
        val code: String,
        override val message: String,
        val details: Map<String, Any?>? = null,
        val requestId: String? = null
    ) : AppError(message)

    /**
     * Lỗi đường truyền. [isTimeout] = true khi máy chủ phản hồi quá chậm (SocketTimeoutException), tách khỏi mất mạng
     * thật (UnknownHost/Connect...) để UI hiện đúng thông báo; mọi chỗ kiểm `is AppError.Network` vẫn đúng.
     */
    data class Network(
        override val message: String = "Không có kết nối mạng. Vui lòng kiểm tra Internet.",
        val isTimeout: Boolean = false
    ) : AppError(message)

    data class Unknown(val throwable: Throwable) :
        AppError(throwable.localizedMessage ?: "Đã xảy ra lỗi không xác định")
}

/** Mã lỗi nghiệp vụ nếu là lỗi từ máy chủ, ngược lại null. */
val AppError.apiCode: String? get() = (this as? AppError.Api)?.code

inline fun <T> AppResult<T>.onSuccess(action: (value: T) -> Unit): AppResult<T> {
    if (this is AppResult.Success) action(data)
    return this
}

inline fun <T> AppResult<T>.onFailure(action: (error: AppError) -> Unit): AppResult<T> {
    if (this is AppResult.Failure) action(error)
    return this
}

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> = when (this) {
    is AppResult.Success -> AppResult.Success(transform(data), message)
    is AppResult.Failure -> this
    is AppResult.Loading -> this
}
