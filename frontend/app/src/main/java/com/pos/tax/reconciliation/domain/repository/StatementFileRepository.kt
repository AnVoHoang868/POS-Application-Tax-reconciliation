package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.domain.model.reconciliation.PendingStatementShare
import com.pos.tax.reconciliation.domain.model.reconciliation.StageResult
import kotlinx.coroutines.flow.StateFlow

/**
 * Khu bộ nhớ tạm riêng của ứng dụng cho tệp sao kê (thiết kế M10 mục 3.4 và 3.5) và hộp chờ tệp nhận từ ứng dụng khác.
 * Bản sao bị xóa khi: bỏ tệp, đổi tệp, hủy luồng, đăng xuất, hoặc ứng dụng khởi động lại. Tên tệp và nội dung không ghi log.
 */
interface StatementFileRepository {
    /** Tệp nhận qua SEND/VIEW đang chờ vào màn nhập sao kê; null khi không có. */
    val pendingShare: StateFlow<PendingStatementShare?>

    /** Sao chép nguồn `content://` vào bộ nhớ tạm sau khi kiểm đuôi và dung lượng. */
    suspend fun stage(source: String): StageResult

    /** Nhận một hoặc nhiều tệp chia sẻ: dùng tệp đầu tiên, sao chép ngay (quyền đọc chỉ tồn tại ngắn) rồi đặt vào hộp chờ. */
    suspend fun receiveShared(sources: List<String>)

    /** Lấy ra và xóa khỏi hộp chờ (không xóa bản sao tệp). */
    fun consumePendingShare(): PendingStatementShare?

    /** Bỏ tệp chờ chưa dùng và xóa bản sao của nó (người dùng không có quyền, gói không hỗ trợ). */
    fun discardPendingShare()

    fun exists(path: String): Boolean

    fun delete(path: String)

    /** Xóa toàn bộ bản sao và hộp chờ (đăng xuất, khởi động lại ứng dụng). */
    suspend fun clearAll()
}
