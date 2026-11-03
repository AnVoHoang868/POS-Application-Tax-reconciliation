package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementAmountMode
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementColumnField
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementDateFormat
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementThousandSeparator

/** Chuỗi tiếng Việt cho mã lý do dòng lỗi và mã lỗi của luồng nhập sao kê. Thuần Kotlin (trả id chuỗi) để kiểm thử. */
object ImportLabels {

    /** Mã lý do dòng lỗi của máy chủ (m10-spec 7.3). Mã lạ hoặc rỗng thì dùng chuỗi chung, không hiện mã thô. */
    @StringRes
    fun invalidReasonRes(code: String?): Int = when (code?.trim()?.uppercase()) {
        "DATE_INVALID" -> R.string.recon_invalid_reason_date_invalid
        "AMOUNT_INVALID" -> R.string.recon_invalid_reason_amount_invalid
        "DECIMAL_AMOUNT" -> R.string.recon_invalid_reason_decimal_amount
        "NEGATIVE_AMOUNT" -> R.string.recon_invalid_reason_negative_amount
        "BOTH_SIDES_SET" -> R.string.recon_invalid_reason_both_sides_set
        "NO_AMOUNT" -> R.string.recon_invalid_reason_no_amount
        "DIRECTION_INVALID" -> R.string.recon_invalid_reason_direction_invalid
        "BALANCE_INVALID" -> R.string.recon_invalid_reason_balance_invalid
        "TOO_LONG" -> R.string.recon_invalid_reason_too_long
        "NO_DEDUP_KEY" -> R.string.recon_invalid_reason_no_dedup_key
        "SOURCE_ID_CONFLICT" -> R.string.recon_invalid_reason_source_id_conflict
        "SOURCE_ID_RESERVED" -> R.string.recon_invalid_reason_source_id_reserved
        else -> R.string.recon_invalid_reason_unknown
    }

    /** Chuỗi cho lỗi bước chọn tệp. [ImportIssue] không thuộc bước này trả null. */
    @StringRes
    fun pickIssueRes(failure: ImportFailure): Int? = when (failure.issue) {
        ImportIssue.FILE_TYPE -> R.string.recon_imp_err_type
        ImportIssue.FILE_SIZE -> R.string.recon_imp_err_size
        ImportIssue.FILE_EMPTY -> R.string.recon_imp_err_empty
        ImportIssue.FILE_UNREADABLE -> R.string.recon_imp_err_unreadable
        ImportIssue.FILE_LOST -> R.string.recon_imp_err_file_lost
        ImportIssue.FILE_INVALID -> fileInvalidRes(failure.reasonCode)
        ImportIssue.FILE_TOO_LARGE -> tooLargeRes(failure.reasonCode)
        ImportIssue.MAPPING_REQUIRED -> R.string.recon_imp_err_mapping_required
        ImportIssue.ACCOUNT_NOT_BANK -> R.string.recon_imp_err_account_not_bank
        ImportIssue.ACCOUNT_UNAVAILABLE -> R.string.recon_imp_err_account_unavailable
        else -> null
    }

    /** `details.reason` của IMPORT_FILE_INVALID là mã cố định của máy chủ, không chứa nội dung tệp. */
    @StringRes
    fun fileInvalidRes(reasonCode: String?): Int = when (reasonCode?.trim()?.uppercase()) {
        "UNSUPPORTED_FORMAT", "NOT_XLSX", "BINARY_CONTENT" -> R.string.recon_imp_err_invalid_unsupported
        "MACRO_NOT_ALLOWED" -> R.string.recon_imp_err_invalid_macro
        "ENCODING" -> R.string.recon_imp_err_invalid_encoding
        "EMPTY_FILE", "NO_SHEET" -> R.string.recon_imp_err_invalid_empty
        // Backend dùng ROW_MONEY_UNREADABLE (spec ghi MONEY_ROWS_INVALID): chấp nhận cả hai.
        "ROW_MONEY_UNREADABLE", "MONEY_ROWS_INVALID" -> R.string.recon_imp_err_invalid_money_rows
        "ANALYSIS_TIMEOUT" -> R.string.recon_imp_err_invalid_analysis_timeout
        "BALANCE_LABEL_AMBIGUOUS" -> R.string.recon_imp_err_invalid_balance_label
        "CSV_MALFORMED" -> R.string.recon_imp_err_invalid_csv
        // EMPTY_FILE... UNREADABLE, BALANCE_LABEL_UNREADABLE và mã lạ: câu chung.
        else -> R.string.recon_imp_err_invalid
    }

    /**
     * 413 IMPORT_FILE_TOO_LARGE. `FILE_SIZE`, `ROW_COUNT`: quá 5 MB hoặc 5.000 dòng. Không có reason (413 của nginx, thân
     * không phải JSON): "Tệp quá lớn". Mọi reason khác (SHEET_SIZE, SHARED_STRINGS_SIZE, SHEET_DIMENSION, ROW_CELLS,
     * XML_PART_SIZE, ZIP_ENTRIES... và mã lạ): quá lớn hoặc quá phức tạp, không phải "sai định dạng".
     */
    @StringRes
    fun tooLargeRes(reasonCode: String?): Int = when (reasonCode?.trim()?.uppercase()) {
        null, "" -> R.string.recon_imp_err_too_large_plain
        "FILE_SIZE", "ROW_COUNT" -> R.string.recon_imp_err_too_large
        else -> R.string.recon_imp_err_too_complex
    }

    /** Lỗi tạm thời (giữ tệp, thử lại cùng id), mỗi trường hợp một câu. Null: không phải lỗi tạm thời. */
    @StringRes
    fun transientRes(issue: ImportIssue): Int? = when (issue) {
        ImportIssue.IN_PROGRESS -> R.string.recon_err_import_in_progress
        ImportIssue.RATE_LIMITED -> R.string.recon_err_rate_limited
        ImportIssue.QUEUE_FULL -> R.string.recon_err_import_queue_full
        ImportIssue.STORE_BUSY -> R.string.recon_err_import_store_busy
        ImportIssue.LOCK_CONFLICT -> R.string.recon_err_import_lock_conflict
        ImportIssue.TIMEOUT -> R.string.recon_err_timeout
        ImportIssue.STATE_CONFLICT -> R.string.recon_err_import_state_conflict
        ImportIssue.GENERIC -> R.string.recon_err_generic
        else -> null
    }

    /** Số dòng tiền hỏng hiện tối đa (phần còn lại gộp thành "và N dòng khác"). */
    const val MAX_BAD_ROWS_SHOWN = 5

    // ---------------------------------------------------------------- bước chọn cột

    @StringRes
    fun mappingFieldRes(field: StatementColumnField): Int = when (field) {
        StatementColumnField.DATE -> R.string.recon_map_field_date
        StatementColumnField.CREDIT -> R.string.recon_map_field_credit
        StatementColumnField.DEBIT -> R.string.recon_map_field_debit
        StatementColumnField.AMOUNT -> R.string.recon_map_field_amount
        StatementColumnField.DIRECTION -> R.string.recon_map_field_direction
        StatementColumnField.CONTENT -> R.string.recon_map_field_description
        StatementColumnField.BALANCE -> R.string.recon_map_field_balance
        StatementColumnField.SOURCE_ID -> R.string.recon_map_field_source_id
        StatementColumnField.COUNTERPARTY_NAME -> R.string.recon_map_field_cp_name
        StatementColumnField.COUNTERPARTY_ACCOUNT -> R.string.recon_map_field_cp_account
    }

    /** Dòng nhắc dưới ô chọn (không phải lỗi); null khi không có. */
    @StringRes
    fun mappingFieldHintRes(field: StatementColumnField): Int? = when (field) {
        StatementColumnField.DATE -> R.string.recon_map_date_hint
        StatementColumnField.BALANCE -> R.string.recon_map_balance_hint
        StatementColumnField.SOURCE_ID -> R.string.recon_map_source_id_hint
        else -> null
    }

    @StringRes
    fun amountModeRes(mode: StatementAmountMode): Int = when (mode) {
        StatementAmountMode.DEBIT_CREDIT_COLUMNS -> R.string.recon_map_mode_two_cols
        StatementAmountMode.SIGNED -> R.string.recon_map_mode_signed
        StatementAmountMode.AMOUNT_WITH_DIRECTION -> R.string.recon_map_mode_direction
    }

    @StringRes
    fun dateFormatRes(format: StatementDateFormat): Int = when (format) {
        StatementDateFormat.DMY_SLASH_TIME -> R.string.recon_map_date_fmt_dmy_slash_time
        StatementDateFormat.DMY_DASH_TIME -> R.string.recon_map_date_fmt_dmy_dash_time
        StatementDateFormat.DMY_SLASH -> R.string.recon_map_date_fmt_dmy_slash
        StatementDateFormat.DMY_DASH -> R.string.recon_map_date_fmt_dmy_dash
        StatementDateFormat.YMD_DASH_TIME -> R.string.recon_map_date_fmt_ymd_dash_time
    }

    @StringRes
    fun thousandRes(separator: StatementThousandSeparator): Int = when (separator) {
        StatementThousandSeparator.COMMA -> R.string.recon_map_thousand_comma
        StatementThousandSeparator.DOT -> R.string.recon_map_thousand_dot
    }

    @StringRes
    fun mappingHintRes(hint: MappingHint): Int = when (hint) {
        MappingHint.MISSING_REQUIRED -> R.string.recon_map_hint_missing
        MappingHint.DUPLICATE -> R.string.recon_map_hint_duplicate
        MappingHint.DATE_FORMAT -> R.string.recon_map_hint_date_format
        MappingHint.TOO_LARGE -> R.string.recon_map_hint_too_large
        MappingHint.OFFLINE -> R.string.recon_map_hint_offline
        MappingHint.EXPIRED -> R.string.recon_map_hint_expired
    }

    /**
     * Khối lỗi ở đầu màn chọn cột. IMPORT_MAPPING_REQUIRED lặp lại và lỗi cột số tiền không kèm chi tiết thì nhắc "Kiểm tra lại
     * cột số tiền và ngày"; IMPORT_FILE_INVALID hiện lý do của máy chủ (mã cố định, không có nội dung ô).
     */
    @StringRes
    fun mappingFailureRes(failure: ImportFailure): Int = when (failure.issue) {
        ImportIssue.MAPPING_REQUIRED -> R.string.recon_map_err_still_required
        ImportIssue.FILE_INVALID -> fileInvalidRes(failure.reasonCode)
        ImportIssue.INVALID_MAPPING -> R.string.recon_map_err_invalid
        ImportIssue.NETWORK -> R.string.recon_map_err_network
        else -> transientRes(failure.issue) ?: R.string.recon_err_generic
    }

    /** Thông báo riêng khi PUT lưu cấu hình cột lỗi (không chặn xem trước và ghi). */
    @StringRes
    fun saveFailureRes(failure: ImportFailure?): Int = when (failure?.issue) {
        ImportIssue.NETWORK -> R.string.recon_prev_map_save_err_network
        ImportIssue.SUBSCRIPTION_READ_ONLY -> R.string.recon_prev_map_save_err_read_only
        ImportIssue.PERMISSION_DENIED, ImportIssue.ENTITLEMENT_REQUIRED -> R.string.recon_prev_map_save_err_forbidden
        ImportIssue.ACCOUNT_NOT_BANK, ImportIssue.ACCOUNT_UNAVAILABLE -> R.string.recon_prev_map_save_err_account
        ImportIssue.INVALID_MAPPING -> R.string.recon_prev_map_save_err_invalid
        else -> R.string.recon_prev_map_save_err_generic
    }

    /** Số dòng có dấu chấm ngăn nghìn: 5.000. */
    fun formatCount(count: Int): String = MoneyInput.format(count.toLong()).removeSuffix(" đ")

    /** Cảnh báo của máy chủ cần hiện riêng. BALANCE_CHECK_* đã có thẻ kiểm số dư nên bỏ qua; mã lạ bỏ qua. */
    @StringRes
    fun warningRes(code: String): Int? = when (code.trim().uppercase()) {
        "ACCOUNT_NUMBER_NOT_IN_FILE" -> R.string.recon_prev_warning_account_not_in_file
        else -> null
    }
}

/** Chuỗi hiển thị cho lỗi ở màn xem trước (khối chặn). [accountName] dùng cho IMPORT_ACCOUNT_MISMATCH. */
@Composable
fun ImportFailure.previewMessage(accountName: String?): String = when (issue) {
    ImportIssue.ACCOUNT_MISMATCH -> stringResource(R.string.recon_prev_err_account_mismatch, accountName.orEmpty())
    ImportIssue.BALANCE_MISMATCH ->
        if (row != null) stringResource(R.string.recon_prev_err_balance_mismatch, row)
        else stringResource(R.string.recon_prev_err_balance_mismatch_norow)
    ImportIssue.NETWORK -> stringResource(R.string.recon_prev_err_network)
    else -> stringResource(ImportLabels.transientRes(issue) ?: R.string.recon_err_generic)
}

/**
 * Các dòng tiền hỏng (ROW_MONEY_UNREADABLE) để hiện dưới câu lỗi: "Dòng 17: Số tiền không hợp lệ", tối đa
 * [ImportLabels.MAX_BAD_ROWS_SHOWN] dòng, phần còn lại "Và N dòng khác". Chỉ số dòng và lý do, không có nội dung ô.
 * Rỗng khi không có dòng nào.
 */
@Composable
fun ImportFailure.badRowsText(): String {
    if (badRows.isEmpty()) return ""
    val shown = badRows.take(ImportLabels.MAX_BAD_ROWS_SHOWN)
    val lines = shown.map { stringResource(R.string.recon_imp_err_bad_row, it.row, stringResource(ImportLabels.invalidReasonRes(it.reason))) }
    val remaining = (totalBadRows ?: badRows.size) - shown.size
    val more = if (remaining > 0) listOf(stringResource(R.string.recon_imp_err_bad_rows_more, remaining)) else emptyList()
    return (lines + more).joinToString("\n")
}
