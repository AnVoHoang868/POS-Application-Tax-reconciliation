package com.pos.tax.reconciliation.domain.model.reconciliation

/** Định dạng sao kê được nhận (M10-R1). Xác định theo đuôi tên tệp, không theo MIME. */
enum class StatementFormat(val extension: String, val mimeType: String) {
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    CSV("csv", "text/csv")
}

/** Lỗi kiểm tệp phía máy trước khi gửi (thiết kế M10 mục 3.5). */
enum class FileCheckError { TYPE, SIZE, EMPTY, UNREADABLE }

/** Bản sao tạm của tệp sao kê trong bộ nhớ riêng của ứng dụng. [displayName] chỉ để hiển thị, không gửi đi, không ghi log. */
data class StagedStatementFile(
    val path: String,
    val displayName: String,
    val sizeBytes: Long,
    val format: StatementFormat
)

/** Kết quả sao chép tệp vào bộ nhớ tạm. */
sealed interface StageResult {
    data class Staged(val file: StagedStatementFile) : StageResult
    data class Rejected(val error: FileCheckError, val displayName: String?) : StageResult
}

/** Tệp nhận từ ứng dụng khác (Zalo, email, trình duyệt) đang chờ vào màn nhập sao kê. */
data class PendingStatementShare(
    val file: StagedStatementFile?,
    val error: FileCheckError?,
    val displayName: String?,
    val multipleFiles: Boolean
)

/** Kết quả kiểm chuỗi số dư do máy chủ trả (chỉ PASSED, SKIPPED). Giá trị lạ hoặc vắng coi như [SKIPPED]: bắt xác nhận. */
enum class BalanceCheck {
    PASSED, SKIPPED;

    companion object {
        fun fromCode(code: String?): BalanceCheck =
            if (code?.trim()?.uppercase() == "PASSED") PASSED else SKIPPED
    }
}

/** Một dòng lỗi định dạng. [reason] là MÃ cố định của máy chủ (ví dụ DATE_INVALID), không kèm nội dung ô. */
data class InvalidStatementRow(val row: Int, val reason: String)

/** Kết quả xem trước (dry-run) của một lần nhập sao kê (m10-spec 7.3). Không chứa nội dung giao dịch. */
data class ImportPreview(
    val importBatchId: String,
    val accountId: String,
    val profileCode: String?,
    val dateFromIso: String?,
    val dateToIso: String?,
    val totalRows: Int,
    val creditRows: Int,
    val debitRows: Int,
    val newRows: Int,
    val duplicateRows: Int,
    val invalidRows: List<InvalidStatementRow>,
    val balanceCheck: BalanceCheck,
    val openingBalance: Long?,
    val statementEndBalance: Long?,
    val warnings: List<String>,
    /** Kết quả khớp dự kiến khi xem trước (`expected_results`); null khi máy chủ không trả. */
    val expectedResults: ResultCounts? = null,
    /** Kết quả khớp thật sau khi ghi (`results`); null khi mới xem trước. */
    val results: ResultCounts? = null,
    /** true: máy chủ trả lại kết quả cũ của lần ghi trước cùng `import_batch_id` (m10-spec 7.3). */
    val replayed: Boolean = false
) {
    /** Phản hồi là kết quả của một lần GHI (vừa ghi hoặc ghi trước đó), không phải xem trước. */
    val isWriteResult: Boolean get() = results != null

    /** Tệp đã nhập trước đó: không có dòng mới và mọi dòng đều đã có (UI-15). */
    val isAllDuplicate: Boolean get() = totalRows > 0 && newRows == 0 && duplicateRows == totalRows

    /** Không có giao dịch nào dùng được (tệp trống hoặc mọi dòng đều lỗi). */
    val hasNothingUsable: Boolean get() = totalRows == 0 || (newRows == 0 && duplicateRows == 0)
}

/** Tham số xem trước. [file] là bản sao tạm; [importBatchId] sinh một lần khi chọn tệp và giữ khi thử lại. */
data class PreviewImportParams(
    val accountId: String,
    val importBatchId: String,
    val file: StagedStatementFile,
    /**
     * Chuỗi JSON `mapping` (từ [StatementMappingJson.build]) khi người dùng đã chọn cột; null thì máy chủ tự nhận diện hoặc dùng
     * cấu hình đã lưu. Xem trước, ghi và mọi lần thử lại của một lần nhập phải gửi CÙNG chuỗi (máy chủ băm chuỗi này).
     */
    val mappingJson: String? = null
)
