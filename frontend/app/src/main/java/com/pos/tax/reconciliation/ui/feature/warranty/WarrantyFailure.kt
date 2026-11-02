package com.pos.tax.reconciliation.ui.feature.warranty

import com.pos.tax.reconciliation.core.result.AppError

/** Cách xử lý lỗi tải trang đầu (hàm thuần để kiểm thử). */
enum class WarrantyFailure { PermissionDenied, InvalidQuery, RateLimited, Network, Server }

fun classifyWarrantyFailure(error: AppError): WarrantyFailure {
    val code = (error as? AppError.Api)?.code
    return when {
        code == "PERMISSION_DENIED" -> WarrantyFailure.PermissionDenied
        code == "VALIDATION_FAILED" -> WarrantyFailure.InvalidQuery
        code == "RATE_LIMITED" -> WarrantyFailure.RateLimited
        error is AppError.Network -> WarrantyFailure.Network
        else -> WarrantyFailure.Server
    }
}
