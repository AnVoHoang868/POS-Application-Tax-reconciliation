package com.pos.tax.reconciliation.core.share

import android.content.Intent
import android.net.Uri

/**
 * Đọc Intent SEND, SEND_MULTIPLE, VIEW do ứng dụng khác (Zalo, email, trình duyệt) gửi tới để mở tệp sao kê
 * (thiết kế M10 mục 3.4). Chỉ trích xuất chuỗi Uri; việc kiểm nguồn, đuôi tệp, dung lượng và sao chép nằm ở
 * StatementFileRepository. Không ghi Uri hay tên tệp vào log.
 */
object StatementShareIntents {

    fun isShareAction(intent: Intent?): Boolean = when (intent?.action) {
        Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE, Intent.ACTION_VIEW -> true
        else -> false
    }

    /** Các Uri nhận được theo thứ tự, không trùng. Rỗng khi không có tệp (ví dụ chỉ chia sẻ văn bản). */
    @Suppress("DEPRECATION")
    fun extractSources(intent: Intent?): List<String> {
        if (intent == null || !isShareAction(intent)) return emptyList()
        val uris = LinkedHashSet<String>()
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.let { uris += it.toString() }
            Intent.ACTION_SEND -> intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { uris += it.toString() }
            Intent.ACTION_SEND_MULTIPLE ->
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.forEach { uris += it.toString() }
        }
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uris += it.toString() }
        }
        return uris.toList()
    }
}
