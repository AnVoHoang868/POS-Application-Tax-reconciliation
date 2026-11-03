package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview
import com.pos.tax.reconciliation.domain.model.reconciliation.PreviewImportParams
import com.pos.tax.reconciliation.domain.model.reconciliation.SaveMappingParams
import com.pos.tax.reconciliation.domain.model.reconciliation.SavedColumnMapping

/** M10: nhập sao kê: xem trước (dry_run = true) rồi ghi (dry_run = false, cùng import_batch_id), và cấu hình cột theo tài khoản. */
interface StatementImportRepository {
    /** POST /reconciliation/imports với dry_run = true. Không ghi gì lên máy chủ. */
    suspend fun preview(params: PreviewImportParams): AppResult<ImportPreview>

    /**
     * POST /reconciliation/imports với dry_run = false, cùng `import_batch_id` và cùng tệp đã xem trước. Gửi lại sau khi
     * mất mạng là an toàn: máy chủ trả kết quả cũ với `replayed = true`. Dùng thời gian chờ đọc 60 giây.
     */
    suspend fun commit(params: PreviewImportParams): AppResult<ImportPreview>

    /** GET /reconciliation/import-mapping?account_id=: cấu hình đã lưu hoặc null (chưa lưu). */
    suspend fun savedMapping(accountId: String): AppResult<SavedColumnMapping?>

    /** PUT /reconciliation/import-mapping. Chỉ ADMIN và thuê bao còn hiệu lực. */
    suspend fun saveMapping(params: SaveMappingParams): AppResult<SavedColumnMapping>
}
