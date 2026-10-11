package com.pos.tax.reconciliation.core.result

private const val VALIDATION_FAILED = "VALIDATION_FAILED"
private const val MAX_FIELD_LINES = 3

/**
 * Nội dung hiển thị cho người dùng. Lỗi VALIDATION_FAILED kèm tên trường sai
 * (ví dụ "components.0.quantity: ...") để biết chính xác dữ liệu nào bị máy chủ từ chối.
 */
val AppError.displayMessage: String
    get() {
        val api = this as? AppError.Api ?: return message
        if (api.code != VALIDATION_FAILED) return message
        val fields = api.details?.get("fields") as? List<*> ?: return message
        val lines = fields.mapNotNull { item ->
            (item as? Map<*, *>)?.let { "${it["field"]}: ${it["message"]}" }
        }.take(MAX_FIELD_LINES)
        return if (lines.isEmpty()) message else "$message (${lines.joinToString("; ")})"
    }
