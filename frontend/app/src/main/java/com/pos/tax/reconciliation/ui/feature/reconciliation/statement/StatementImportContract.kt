package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import android.os.Parcelable
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.pos.tax.reconciliation.domain.model.reconciliation.BalanceCheck
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview
import com.pos.tax.reconciliation.domain.model.reconciliation.PendingStatementShare
import com.pos.tax.reconciliation.domain.model.reconciliation.ResultCounts
import com.pos.tax.reconciliation.domain.model.reconciliation.StagedStatementFile
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementAmountMode
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementColumnField
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementDateFormat
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementThousandSeparator
import kotlinx.parcelize.Parcelize

/** Mã lỗi hiển thị của luồng nhập sao kê (M10-S1). Chuỗi cụ thể do giao diện quyết định theo [ImportIssue]. */
enum class ImportIssue(val atPickStep: Boolean) {
    // Kiểm tệp phía máy (thiết kế mục 3.5)
    FILE_TYPE(true), FILE_SIZE(true), FILE_EMPTY(true), FILE_UNREADABLE(true), FILE_LOST(true),

    // Lỗi máy chủ nằm ở bước chọn tệp (thiết kế mục 3.8)
    FILE_INVALID(true), FILE_TOO_LARGE(true), MAPPING_REQUIRED(true), ACCOUNT_NOT_BANK(true), ACCOUNT_UNAVAILABLE(true),

    // Khối chặn ở màn xem trước
    ACCOUNT_MISMATCH(false), BALANCE_MISMATCH(false), IN_PROGRESS(false), NETWORK(false), GENERIC(false),

    /** 429 RATE_LIMITED không có `reason` (nginx limit_req): thao tác quá nhanh, thử lại sau. Giữ tệp và `import_batch_id`. */
    RATE_LIMITED(false),

    /** 429 RATE_LIMITED `IMPORT_QUEUE_FULL`: hàng chờ phân tích của hệ thống đầy. */
    QUEUE_FULL(false),

    /** 429 RATE_LIMITED `IMPORT_STORE_BUSY`: cửa hàng đã có một tệp đang được phân tích. */
    STORE_BUSY(false),

    /** 409 IMPORT_IN_PROGRESS `LOCK_TIMEOUT`, `DEADLOCK`, `SERIALIZATION_FAILURE` (hoặc STATE_CONFLICT cùng lý do): chưa ghi, thử lại. */
    LOCK_CONFLICT(false),

    /** 503 OPERATION_TIMEOUT: máy chủ đã hủy, chưa ghi gì, thử lại cùng id. */
    TIMEOUT(false),

    /** 409 STATE_CONFLICT (`PAYMENT_ALREADY_SETTLED`, `UNIQUE_CONFLICT`, `REFERENCE_CONFLICT`, lý do lạ): đã rollback, thử lại. */
    STATE_CONFLICT(false),

    /** 401 (kể cả AUTH_TOKEN_INVALID sớm ở POST imports): phiên do xử lý toàn cục, M10 không hiện lỗi riêng. */
    SESSION_ENDED(false),

    /** 400 VALIDATION_FAILED trên `mapping` (xem trước hoặc PUT import-mapping): cách chọn cột máy chủ không nhận. */
    INVALID_MAPPING(false),

    // Điều khiển luồng: không có chuỗi riêng, ViewModel xử lý
    DUPLICATE_REQUEST(false), ENTITLEMENT_REQUIRED(false), SUBSCRIPTION_READ_ONLY(false), PERMISSION_DENIED(false)
}

/**
 * Một lỗi kèm dữ liệu phụ cần hiển thị. [row] chỉ cho BALANCE_MISMATCH (dòng đầu tiên lệch); [reasonCode] chỉ cho
 * FILE_INVALID (mã lý do của máy chủ, không phải nội dung tệp).
 */
@Immutable
data class ImportFailure(
    val issue: ImportIssue,
    val row: Int? = null,
    val reasonCode: String? = null,
    /** Chỉ cho ROW_MONEY_UNREADABLE: số dòng và mã lý do của từng dòng (không có nội dung ô). */
    val badRows: List<ImportBadRow> = emptyList(),
    val totalBadRows: Int? = null
)

/** Một dòng tiền hỏng: [reason] là mã cố định (AMOUNT_INVALID...), không phải nội dung ô. */
@Immutable
data class ImportBadRow(val row: Int, val reason: String)

/** Lỗi tạm thời của nhập sao kê: giữ tệp, cho "Thử lại" cùng `import_batch_id`. */
val ImportIssue.isTransient: Boolean
    get() = when (this) {
        ImportIssue.IN_PROGRESS, ImportIssue.NETWORK, ImportIssue.GENERIC, ImportIssue.RATE_LIMITED,
        ImportIssue.QUEUE_FULL, ImportIssue.STORE_BUSY, ImportIssue.LOCK_CONFLICT, ImportIssue.TIMEOUT,
        ImportIssue.STATE_CONFLICT -> true
        else -> false
    }

enum class AccountsLoad { LOADING, READY, ERROR }

/** Lý do đầu tiên khiến nút "Xem trước" mờ (dòng gợi ý trên thanh đáy). */
enum class PreviewHint { ACCOUNT, FILE, OFFLINE, EXPIRED }

/** Lý do đầu tiên khiến nút "Ghi và đối soát" mờ (thiết kế M10 mục 3.6). */
enum class CommitHint { BLOCKED, NO_NEW_ROWS, BALANCE_CHECK, INVALID_CHECK, OFFLINE, EXPIRED }

/** Tài khoản BANK đang hoạt động để chọn. Chỉ có 4 số cuối, không giữ số tài khoản đầy đủ. */
@Immutable
data class BankAccountOption(
    val id: String,
    val name: String,
    val bankName: String?,
    val last4: String?
)

/**
 * Kết quả một lần ghi để hiển thị ở bước 4. Chỉ có số đếm và tên tài khoản (không có nội dung giao dịch), nên an toàn để
 * giữ trong SavedStateHandle qua xoay màn hình và thu hồi tiến trình.
 */
@Parcelize
data class ImportResultSummary(
    val accountName: String,
    val bankName: String?,
    val last4: String?,
    val dateFromIso: String?,
    val dateToIso: String?,
    val newRows: Int,
    val duplicateRows: Int,
    val invalidRows: Int,
    val matched: Int,
    val manualConfirmed: Int,
    val underpaid: Int,
    val overpaid: Int,
    val unmatched: Int,
    /** Máy chủ trả lại kết quả của lần ghi trước (cùng `import_batch_id`): hiện thông báo "đã nhập trước đó". */
    val replayed: Boolean
) : Parcelable {
    val counts: ResultCounts get() = ResultCounts(matched, manualConfirmed, underpaid, overpaid, unmatched)

    /** Số việc cần xử lý (thiếu, thừa, chưa khớp): quyết định nút "Xem việc cần xử lý". */
    val needAction: Int get() = counts.needAction

    companion object {
        fun from(preview: ImportPreview, account: BankAccountOption?): ImportResultSummary {
            val results = preview.results ?: ResultCounts()
            return ImportResultSummary(
                accountName = account?.name.orEmpty(),
                bankName = account?.bankName,
                last4 = account?.last4,
                dateFromIso = preview.dateFromIso,
                dateToIso = preview.dateToIso,
                newRows = preview.newRows,
                duplicateRows = preview.duplicateRows,
                invalidRows = preview.invalidRows.size,
                matched = results.matched,
                manualConfirmed = results.manualConfirmed,
                underpaid = results.underpaid,
                overpaid = results.overpaid,
                unmatched = results.unmatched,
                replayed = preview.replayed
            )
        }
    }
}

/**
 * Bước ghi (pha 2): [COMMIT_SUPPORTED] = true vì backend đã hỗ trợ `dry_run = false`. Nút "Ghi và đối soát" chỉ bật khi
 * xem trước không có lỗi chặn và đã tích các xác nhận cần thiết (thiết kế M10 mục 3.6).
 */
object ImportCommitPolicy {
    const val COMMIT_SUPPORTED: Boolean = true

    /** Đủ điều kiện ghi, không tính việc đang ghi hay lỗi ghi trước đó (dùng cho "Thử lại" sau lỗi ghi). */
    fun canAttemptCommit(state: StatementImportUiState): Boolean {
        val preview = state.preview ?: return false
        return COMMIT_SUPPORTED &&
            state.result == null &&
            state.previewFailure == null &&
            !state.previewLoading &&
            preview.newRows > 0 &&
            (!state.needsBalanceConfirm || state.balanceConfirmed) &&
            (!state.needsInvalidConfirm || state.invalidConfirmed) &&
            state.isOnline && !state.isReadOnly && !state.planUnsupported && state.canUse
    }

    fun canCommit(state: StatementImportUiState): Boolean =
        canAttemptCommit(state) && !state.committing && state.commitFailure == null
}

/** Bảng đáy đang mở ở bước chọn cột: chọn cột cho một trường, hoặc chọn định dạng ngày giờ. */
sealed interface MappingSheet {
    data class Column(val field: StatementColumnField) : MappingSheet
    data object DateFormat : MappingSheet
}

/** Tiến trình lưu cấu hình cột (PUT import-mapping) sau khi xem trước thành công. Không chặn xem trước hay ghi. */
enum class MappingSaveStatus { IDLE, SAVING, SAVED, FAILED }

/**
 * Trạng thái bước chọn cột (M10-S1 bước 2) và cách chọn cột đang dùng cho bản xem trước.
 *
 * - [draft] null: chưa vào bước chọn cột. Có nhưng `headers` rỗng: tệp không có hàng tiêu đề đọc được (trạng thái rỗng).
 * - [activeJson]: chuỗi `mapping` đã cho xem trước thành công; xem trước, ghi và thử lại gửi đúng chuỗi này.
 * - [failure]: lỗi của lần "Tiếp tục" gần nhất, hiện ở đầu màn chọn cột (không rời màn).
 */
@Immutable
data class MappingStepState(
    val draft: MappingDraft? = null,
    val prefillLoading: Boolean = false,
    val submitting: Boolean = false,
    val failure: ImportFailure? = null,
    val sheet: MappingSheet? = null,
    val activeJson: String? = null,
    val saveStatus: MappingSaveStatus = MappingSaveStatus.IDLE,
    val saveFailure: ImportFailure? = null
)

@Immutable
data class StatementImportUiState(
    val permissionsLoaded: Boolean = false,
    /** reconciliation.manage; false và đã nạp quyền thì hiện "Bạn không có quyền", không gọi API. */
    val canUse: Boolean = false,
    val canOpenAccounts: Boolean = false,
    val isReadOnly: Boolean = false,
    val isOnline: Boolean = true,
    /** 403 ENTITLEMENT_REQUIRED: thay toàn màn bằng khối "Gói không hỗ trợ". */
    val planUnsupported: Boolean = false,

    val accountsLoad: AccountsLoad = AccountsLoad.LOADING,
    val accounts: List<BankAccountOption> = emptyList(),
    val selectedAccountId: String? = null,
    val accountSheetOpen: Boolean = false,

    val file: StagedStatementFile? = null,
    val stagingFile: Boolean = false,
    val fileFailure: ImportFailure? = null,

    val previewLoading: Boolean = false,
    val preview: ImportPreview? = null,
    val previewFailure: ImportFailure? = null,
    val balanceConfirmed: Boolean = false,
    val invalidConfirmed: Boolean = false,
    val invalidSheetOpen: Boolean = false,

    /** Hộp xác nhận hai bước trước khi ghi (nêu tên tài khoản và số dòng). */
    val commitConfirmOpen: Boolean = false,
    /** Đang gửi `dry_run = false`: khóa mọi nút, các ô tích và hộp thoại (không đóng được). */
    val committing: Boolean = false,
    /** Lỗi ở lần ghi (mất mạng, đang có lần nhập khác, hàng đợi đầy, lỗi chung): thử lại cùng `import_batch_id`. */
    val commitFailure: ImportFailure? = null,
    /** Có giá trị khi đã ghi xong (hoặc nhận kết quả cũ): màn kết quả bước 4. */
    val result: ImportResultSummary? = null,

    /** Tệp mới nhận từ ứng dụng khác khi bước xem trước đang mở: hỏi có thay không. */
    val replacePrompt: PendingStatementShare? = null,

    /** Bước chọn cột (pha 3a). */
    val mapping: MappingStepState = MappingStepState()
) {
    /** Có bước chọn cột trong luồng này thì đếm "Bước x/3", không thì "Bước x/2" (thiết kế mục 3). */
    val totalSteps: Int get() = if (mapping.draft != null) 3 else 2

    /** Bản xem trước hiện tại dùng cách chọn cột thủ công. */
    val usesManualMapping: Boolean get() = mapping.activeJson != null

    /** Cho sửa lựa chọn cột: đủ quyền, không đang gửi hay tải gợi ý, chưa ghi xong. */
    val canEditMapping: Boolean
        get() = canUse && !planUnsupported && !mapping.submitting && !mapping.prefillLoading && !committing && result == null

    val canSubmitMapping: Boolean
        get() = canEditMapping && mapping.draft?.isValid == true && selectedAccount != null && file != null &&
            isOnline && !isReadOnly

    /** Lý do đầu tiên (mạng, thuê bao, rồi lựa chọn chưa hợp lệ) khiến "Tiếp tục" mờ; null khi bấm được. */
    val mappingHint: MappingHint?
        get() = when {
            !isOnline -> MappingHint.OFFLINE
            isReadOnly -> MappingHint.EXPIRED
            else -> mapping.draft?.hint
        }

    /** Có thể bấm "Thử lại lưu cấu hình cột" sau khi PUT lỗi. */
    val canRetrySaveMapping: Boolean
        get() = mapping.saveStatus == MappingSaveStatus.FAILED && mapping.activeJson != null && selectedAccount != null &&
            isOnline && !isReadOnly && canUse && !planUnsupported

    val selectedAccount: BankAccountOption?
        get() = accounts.firstOrNull { it.id == selectedAccountId }

    val canPreview: Boolean
        get() = canUse && !planUnsupported && selectedAccount != null && file != null &&
            isOnline && !isReadOnly && !previewLoading && !stagingFile && !committing && result == null

    /** Lý do đầu tiên (theo thiết kế: tài khoản, tệp, mạng, hết hạn); null khi bấm được. */
    val previewHint: PreviewHint?
        get() = when {
            selectedAccount == null -> PreviewHint.ACCOUNT
            file == null -> PreviewHint.FILE
            !isOnline -> PreviewHint.OFFLINE
            isReadOnly -> PreviewHint.EXPIRED
            else -> null
        }

    /** Kiểm số dư không đạt PASSED (SKIPPED hoặc giá trị lạ) thì bắt buộc tích xác nhận. */
    val needsBalanceConfirm: Boolean
        get() = preview?.let { it.balanceCheck != BalanceCheck.PASSED } ?: false

    /** Có dòng lỗi thì bắt buộc tích "Tôi hiểu N dòng lỗi sẽ không được ghi". */
    val needsInvalidConfirm: Boolean
        get() = preview?.invalidRows?.isNotEmpty() ?: false

    val canCommit: Boolean get() = ImportCommitPolicy.canCommit(this)

    /** Có thể bấm "Thử lại" sau lỗi ghi: gửi lại cùng `import_batch_id` và cùng tệp. */
    val canRetryCommit: Boolean get() = commitFailure != null && !committing && ImportCommitPolicy.canAttemptCommit(this)

    /** Lý do đầu tiên khiến nút ghi mờ (dòng gợi ý trên thanh đáy); null khi bấm được. */
    val commitHint: CommitHint?
        get() = when {
            preview == null || previewFailure != null -> CommitHint.BLOCKED
            preview.newRows <= 0 -> CommitHint.NO_NEW_ROWS
            needsBalanceConfirm && !balanceConfirmed -> CommitHint.BALANCE_CHECK
            needsInvalidConfirm && !invalidConfirmed -> CommitHint.INVALID_CHECK
            !isOnline -> CommitHint.OFFLINE
            isReadOnly -> CommitHint.EXPIRED
            else -> null
        }
}

sealed interface StatementImportUiEvent {
    data object OnPickFileClicked : StatementImportUiEvent

    /** [uri] null khi người dùng đóng bộ chọn tệp mà không chọn. */
    data class OnFilePicked(val uri: String?) : StatementImportUiEvent
    data object OnRemoveFileClicked : StatementImportUiEvent
    data object OnOpenAccountSheet : StatementImportUiEvent
    data object OnDismissAccountSheet : StatementImportUiEvent
    data class OnAccountSelected(val accountId: String) : StatementImportUiEvent

    /** Mở luồng từ thẻ "Lần nhập gần nhất" của một tài khoản (S2): chọn sẵn tài khoản đó, một lần. */
    data class OnPreselectAccount(val accountId: String) : StatementImportUiEvent
    data object OnRetryAccounts : StatementImportUiEvent
    data object OnOpenAccountsClicked : StatementImportUiEvent
    data object OnPreviewClicked : StatementImportUiEvent
    data object OnPreviewScreenOpened : StatementImportUiEvent
    data object OnRetryPreview : StatementImportUiEvent
    data object OnCancelPreview : StatementImportUiEvent
    data object OnBackToPickClicked : StatementImportUiEvent
    data class OnBalanceConfirmToggled(val checked: Boolean) : StatementImportUiEvent
    data class OnInvalidConfirmToggled(val checked: Boolean) : StatementImportUiEvent
    data object OnShowAllInvalidRows : StatementImportUiEvent
    data object OnDismissAllInvalidRows : StatementImportUiEvent
    data object OnReplaceShareConfirmed : StatementImportUiEvent
    data object OnReplaceShareDismissed : StatementImportUiEvent
    data class OnConnectivityChanged(val online: Boolean) : StatementImportUiEvent
    data object OnLeaveFlowClicked : StatementImportUiEvent

    // Bước ghi (pha 2)
    /** Bấm "Ghi và đối soát": mở hộp xác nhận, chưa gửi gì. */
    data object OnCommitClicked : StatementImportUiEvent
    data object OnCommitConfirmDismissed : StatementImportUiEvent

    /** Bấm xác nhận trong hộp: gửi `dry_run = false` với cùng `import_batch_id`. Bỏ qua khi đang gửi. */
    data object OnCommitConfirmed : StatementImportUiEvent

    /** "Thử lại" sau lỗi ghi (không qua hộp xác nhận lần nữa): cùng `import_batch_id` và cùng tệp. */
    data object OnRetryCommit : StatementImportUiEvent
    data object OnResultScreenOpened : StatementImportUiEvent
    data object OnResultTodoClicked : StatementImportUiEvent

    // Bước chọn cột (pha 3a)
    /** Mở bước chọn cột mà chưa có bản nháp (ví dụ tiến trình bị thu hồi): quay về bước chọn tệp. */
    data object OnMappingScreenOpened : StatementImportUiEvent
    data class OnMappingSheetOpened(val sheet: MappingSheet) : StatementImportUiEvent
    data object OnMappingSheetDismissed : StatementImportUiEvent

    /** [label] null = "Không có" (chỉ cho ô tùy chọn). */
    data class OnMappingColumnSelected(val field: StatementColumnField, val label: String?) : StatementImportUiEvent
    data class OnMappingAmountModeSelected(val mode: StatementAmountMode) : StatementImportUiEvent
    data class OnMappingDateFormatSelected(val format: StatementDateFormat) : StatementImportUiEvent
    data class OnMappingThousandSelected(val separator: StatementThousandSeparator) : StatementImportUiEvent
    data class OnMappingSaveToggled(val checked: Boolean) : StatementImportUiEvent

    /** "Tiếp tục": gửi lại xem trước (dry_run = true) với `mapping`, cùng tệp và cùng `import_batch_id`. Bỏ qua khi đang gửi. */
    data object OnMappingNextClicked : StatementImportUiEvent

    /** Back khi đang gửi lại xem trước: ngắt lời gọi (xem trước không ghi gì). */
    data object OnMappingCancelSubmit : StatementImportUiEvent

    /** "Chọn lại cột" ở màn xem trước: quay lại bước chọn cột với lựa chọn đã giữ. */
    data object OnMappingReselectClicked : StatementImportUiEvent
    data object OnRetrySaveMapping : StatementImportUiEvent
}

sealed interface StatementImportUiEffect {
    data object LaunchFilePicker : StatementImportUiEffect
    data object NavigateToPreview : StatementImportUiEffect
    data object NavigateBackToPick : StatementImportUiEffect

    /** Mở (hoặc quay lại) bước chọn cột: máy chủ cần người dùng chọn cột, hoặc "Chọn lại cột". */
    data object NavigateToMapping : StatementImportUiEffect
    data object NavigateToAccounts : StatementImportUiEffect

    /** Đã ghi xong: sang màn kết quả (bước 4), bỏ bước 1 và 3 khỏi ngăn xếp. */
    data object NavigateToResult : StatementImportUiEffect

    /** Từ màn kết quả sang danh sách "Cần xử lý" (S3), rời hẳn luồng nhập. */
    data object NavigateToTodo : StatementImportUiEffect

    /** Rời hẳn luồng nhập (không có quyền, gói không hỗ trợ, thoát). */
    data object ExitFlow : StatementImportUiEffect
    data class ShowMessage(@StringRes val messageRes: Int) : StatementImportUiEffect
}
