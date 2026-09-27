package com.pos.tax.reconciliation.core.result

sealed interface AppResult<out T> {
    data class Success<out T>(val data: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
    data object Loading : AppResult<Nothing>
}

sealed class AppError(open val message: String) {
    data class HttpError(val code: Int, override val message: String) : AppError(message)
    data class NetworkError(override val message: String = "Không có kết nối mạng. Đã chuyển sang chế độ Offline.") : AppError(message)
    data class BusinessError(val errorCode: String, override val message: String) : AppError(message)
    data class UnknownError(val throwable: Throwable) : AppError(throwable.localizedMessage ?: "Đã xảy ra lỗi không xác định")
}

inline fun <T> AppResult<T>.onSuccess(action: (value: T) -> Unit): AppResult<T> {
    if (this is AppResult.Success) action(data)
    return this
}

inline fun <T> AppResult<T>.onFailure(action: (error: AppError) -> Unit): AppResult<T> {
    if (this is AppResult.Failure) action(error)
    return this
}
