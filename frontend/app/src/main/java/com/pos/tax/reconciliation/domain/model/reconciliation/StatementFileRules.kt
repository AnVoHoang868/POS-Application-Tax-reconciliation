package com.pos.tax.reconciliation.domain.model.reconciliation

import java.util.Locale

/**
 * Kiểm tệp sao kê phía máy trước khi gửi (thiết kế M10 mục 3.3 và 3.5). Thuần Kotlin để kiểm thử.
 * Máy chủ vẫn kiểm lại (IMPORT_FILE_INVALID, IMPORT_FILE_TOO_LARGE).
 */
object StatementFileRules {
    const val MAX_BYTES: Long = 5L * 1024 * 1024

    /** Định dạng theo ĐUÔI tên tệp, không phân biệt hoa thường. Không dựa vào MIME (nhiều máy gắn octet-stream cho CSV). */
    fun formatOf(displayName: String?): StatementFormat? {
        val name = displayName?.trim().orEmpty()
        val dot = name.lastIndexOf('.')
        if (dot < 0 || dot == name.lastIndex) return null
        return when (name.substring(dot + 1).lowercase(Locale.ROOT)) {
            "xlsx" -> StatementFormat.XLSX
            "csv" -> StatementFormat.CSV
            else -> null
        }
    }

    /**
     * Lỗi đầu tiên của tệp theo tên và dung lượng đã biết, hoặc null nếu hợp lệ.
     * [sizeBytes] null nghĩa là hệ thống không báo dung lượng: chỉ kiểm đuôi, dung lượng được kiểm lại khi sao chép.
     */
    fun check(displayName: String?, sizeBytes: Long?): FileCheckError? {
        if (formatOf(displayName) == null) return FileCheckError.TYPE
        if (sizeBytes != null) {
            if (sizeBytes <= 0L) return FileCheckError.EMPTY
            if (sizeBytes > MAX_BYTES) return FileCheckError.SIZE
        }
        return null
    }

    /**
     * Chỉ nhận nguồn `content://` của ứng dụng khác. Chặn `file://` (đọc được cả thư mục riêng của ứng dụng) và
     * chính FileProvider của ứng dụng (tránh bị ép đọc ảnh, biên lai nội bộ rồi tải lên).
     */
    fun isAcceptableSource(scheme: String?, authority: String?, ownAuthority: String): Boolean {
        if (!"content".equals(scheme, ignoreCase = true)) return false
        return !authority.isNullOrBlank() && !authority.equals(ownAuthority, ignoreCase = true)
    }

    /** Dung lượng hiển thị kiểu Việt Nam (dấu phẩy thập phân): "320 KB" (dưới 1 MB), "1,5 MB". */
    fun formatSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        if (bytes < 1024L * 1024L) return "${bytes / 1024} KB"
        val tenths = bytes * 10 / (1024L * 1024L)
        return "${tenths / 10},${tenths % 10} MB"
    }

    /** "2026-06-08" thành "08/06/2026"; sai dạng hoặc null thì trả null. */
    fun formatIsoDate(iso: String?): String? {
        val parts = iso?.trim()?.split('-') ?: return null
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        if (m !in 1..12 || d !in 1..31) return null
        return String.format(Locale.US, "%02d/%02d/%04d", d, m, y)
    }
}
