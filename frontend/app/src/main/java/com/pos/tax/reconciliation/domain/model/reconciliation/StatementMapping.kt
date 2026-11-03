package com.pos.tax.reconciliation.domain.model.reconciliation

import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import okio.Buffer

/**
 * Trường chuẩn của sao kê mà người dùng gán cột (m10-spec mục 7.6.1, backend `statement/profiles/base.py::Field`).
 * [key] là khóa gửi lên trong `mapping.columns`.
 */
enum class StatementColumnField(val key: String) {
    DATE("date"),
    DEBIT("debit"),
    CREDIT("credit"),
    AMOUNT("amount"),
    DIRECTION("direction"),
    BALANCE("balance"),
    CONTENT("content"),
    SOURCE_ID("source_id"),
    COUNTERPARTY_NAME("counterparty_name"),
    COUNTERPARTY_ACCOUNT("counterparty_account");

    companion object {
        fun fromKey(key: String?): StatementColumnField? = entries.firstOrNull { it.key == key?.trim() }
    }
}

/** Cách ghi số tiền (backend `AmountMode`, danh sách đóng 3 giá trị). [amountFields] là các cột tiền bắt buộc theo cách ghi. */
enum class StatementAmountMode(val code: String, val amountFields: List<StatementColumnField>) {
    DEBIT_CREDIT_COLUMNS("DEBIT_CREDIT_COLUMNS", listOf(StatementColumnField.CREDIT, StatementColumnField.DEBIT)),
    SIGNED("SIGNED", listOf(StatementColumnField.AMOUNT)),
    AMOUNT_WITH_DIRECTION("AMOUNT_WITH_DIRECTION", listOf(StatementColumnField.AMOUNT, StatementColumnField.DIRECTION));

    companion object {
        fun fromCode(code: String?): StatementAmountMode? = entries.firstOrNull { it.code == code?.trim()?.uppercase() }
    }
}

/** Định dạng ngày giờ máy chủ hỗ trợ (backend `values.py::DATE_FORMATS`, danh sách đóng; ngày trước, tháng sau). */
enum class StatementDateFormat(val pattern: String) {
    DMY_SLASH_TIME("dd/MM/yyyy HH:mm:ss"),
    DMY_DASH_TIME("dd-MM-yyyy HH:mm:ss"),
    DMY_SLASH("dd/MM/yyyy"),
    DMY_DASH("dd-MM-yyyy"),
    YMD_DASH_TIME("yyyy-MM-dd HH:mm:ss");

    companion object {
        fun fromPattern(pattern: String?): StatementDateFormat? = entries.firstOrNull { it.pattern == pattern }
    }
}

/** Dấu ngăn nghìn của số tiền trong tệp (backend: `","` hoặc `"."`). */
enum class StatementThousandSeparator(val symbol: String) {
    COMMA(","),
    DOT(".");

    companion object {
        fun fromSymbol(symbol: String?): StatementThousandSeparator? = entries.firstOrNull { it.symbol == symbol }
    }
}

/** Các trường bắt buộc theo cách ghi số tiền: ngày, nội dung và các cột tiền (backend `engine._find_header`). */
fun StatementAmountMode.requiredFields(): List<StatementColumnField> =
    listOf(StatementColumnField.DATE) + amountFields + StatementColumnField.CONTENT

/**
 * Cách chọn cột đã hoàn chỉnh. [columns] ánh xạ trường chuẩn sang NHÃN cột của tệp (nhãn do máy chủ trả trong
 * `details.headers`). Thuần Kotlin để kiểm thử hình dạng JSON.
 */
data class StatementMapping(
    val columns: Map<StatementColumnField, String>,
    val amountMode: StatementAmountMode,
    val dateFormat: StatementDateFormat,
    val thousandSeparator: StatementThousandSeparator = StatementThousandSeparator.COMMA
)

/**
 * Dựng chuỗi JSON `mapping` đúng hình dạng backend `ImportMapping` (extra = forbid):
 * `{"profile":"GENERIC","columns":{...},"date_formats":[...],"amount_mode":"...","thousand_separator":","}`.
 * Khóa cột theo thứ tự cố định của [StatementColumnField] nên cùng lựa chọn luôn ra cùng chuỗi (máy chủ tính
 * `request_hash` trên chuỗi này: xem trước, ghi và thử lại phải gửi đúng một chuỗi).
 */
object StatementMappingJson {
    /** Giới hạn của máy chủ: 8.192 byte JSON gọn UTF-8 (`MAX_MAPPING_JSON_BYTES`). */
    const val MAX_BYTES = 8 * 1024

    /** Độ dài nhãn tối đa máy chủ chấp nhận (`MAX_COLUMN_LABEL_CHARS`). */
    const val MAX_LABEL_CHARS = 100

    const val PROFILE_GENERIC = "GENERIC"

    fun build(mapping: StatementMapping): String {
        val buffer = Buffer()
        JsonWriter.of(buffer).use { w ->
            w.beginObject()
            w.name("profile").value(PROFILE_GENERIC)
            w.name("columns").beginObject()
            StatementColumnField.entries.forEach { field ->
                mapping.columns[field]?.let { w.name(field.key).value(it) }
            }
            w.endObject()
            w.name("date_formats").beginArray().value(mapping.dateFormat.pattern).endArray()
            w.name("amount_mode").value(mapping.amountMode.code)
            w.name("thousand_separator").value(mapping.thousandSeparator.symbol)
            w.endObject()
        }
        return buffer.readUtf8()
    }

    /** Đối tượng JSON của cùng cấu hình, cho thân `PUT import-mapping` (ở đó `mapping` là đối tượng, không phải chuỗi). */
    @Suppress("UNCHECKED_CAST")
    fun toMap(json: String): Map<String, Any?> =
        JsonReader.of(Buffer().writeUtf8(json)).use { it.readJsonValue() } as Map<String, Any?>

    fun sizeBytes(json: String): Int = json.toByteArray(Charsets.UTF_8).size

    fun isLabelAcceptable(label: String): Boolean = label.isNotBlank() && label.length <= MAX_LABEL_CHARS
}

/**
 * Nội dung 422 `IMPORT_MAPPING_REQUIRED` (spec 7.2): chỉ NHÃN cột, tên trường bắt buộc và mã profile. Không có giá trị ô nào.
 * Chịu trường lạ và trường thiếu.
 */
data class MappingRequiredInfo(
    val headers: List<String>,
    val requiredFields: List<String>,
    val profileCode: String?
) {
    companion object {
        /** Số nhãn tối đa giữ lại (máy chủ trả tối đa 30; dư để chịu thay đổi nhỏ). */
        private const val MAX_HEADERS = 60

        fun fromDetails(details: Map<String, Any?>?): MappingRequiredInfo = MappingRequiredInfo(
            headers = (details?.get("headers") as? List<*>)
                .orEmpty()
                .mapNotNull { (it as? String)?.trim() }
                .filter(StatementMappingJson::isLabelAcceptable)
                .distinct()
                .take(MAX_HEADERS),
            requiredFields = (details?.get("required_fields") as? List<*>).orEmpty().mapNotNull { it as? String },
            profileCode = details?.get("profile_code") as? String
        )
    }

    /** Cách ghi số tiền gợi ý từ `required_fields` của máy chủ (cột chiều, rồi cột số tiền đơn, mặc định hai cột Có/Nợ). */
    val suggestedAmountMode: StatementAmountMode
        get() = when {
            "direction" in requiredFields -> StatementAmountMode.AMOUNT_WITH_DIRECTION
            "amount" in requiredFields -> StatementAmountMode.SIGNED
            else -> StatementAmountMode.DEBIT_CREDIT_COLUMNS
        }
}

/** Cấu hình cột đã lưu của một tài khoản (`GET`, `PUT /reconciliation/import-mapping`). Phần chưa lưu là null. */
data class SavedColumnMapping(
    val accountId: String,
    val profile: String?,
    val columns: Map<StatementColumnField, String>,
    val amountMode: StatementAmountMode?,
    val dateFormat: StatementDateFormat?,
    val thousandSeparator: StatementThousandSeparator?
)

/** Tham số lưu cấu hình cột. [mappingJson] là chuỗi dựng bởi [StatementMappingJson.build]. */
data class SaveMappingParams(val accountId: String, val mappingJson: String)
