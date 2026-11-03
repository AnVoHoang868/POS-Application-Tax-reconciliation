package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import android.os.Parcelable
import androidx.compose.runtime.Immutable
import com.pos.tax.reconciliation.domain.model.reconciliation.MappingRequiredInfo
import com.pos.tax.reconciliation.domain.model.reconciliation.SavedColumnMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementAmountMode
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementColumnField
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementDateFormat
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementMappingJson
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementThousandSeparator
import com.pos.tax.reconciliation.domain.model.reconciliation.requiredFields
import kotlinx.parcelize.Parcelize

/** Lỗi gắn với một ô chọn cột (thiết kế M10 mục 3.2, "Chống nhập sai bước 2"). */
enum class MappingFieldError { DUPLICATE }

/** Lý do đầu tiên khiến nút "Tiếp tục" mờ vì lựa chọn chưa hợp lệ (dòng gợi ý trên thanh đáy). */
enum class MappingHint { MISSING_REQUIRED, DUPLICATE, DATE_FORMAT, TOO_LARGE, OFFLINE, EXPIRED }

/**
 * Lựa chọn cột đang soạn ở bước chọn cột (M10-S1 bước 2). [headers] là NHÃN cột máy chủ trả trong
 * `details.headers` (không có giá trị ô nào), [columns] ánh xạ trường chuẩn sang một nhãn trong [headers].
 * Giữ trong SavedStateHandle nên xoay màn hình không mất lựa chọn. Thuần Kotlin (ngoài Parcelize) để kiểm thử.
 */
@Parcelize
@Immutable
data class MappingDraft(
    val headers: List<String>,
    val profileCode: String?,
    val amountMode: StatementAmountMode,
    val columns: Map<StatementColumnField, String> = emptyMap(),
    val dateFormat: StatementDateFormat? = null,
    val thousandSeparator: StatementThousandSeparator = StatementThousandSeparator.COMMA,
    /** Công tắc "Lưu cách chọn này cho tài khoản" (mặc định bật). */
    val saveForAccount: Boolean = true
) : Parcelable {

    /** Các ô hiện ra theo thứ tự thiết kế: ngày, cột tiền theo cách ghi, nội dung, rồi các ô tùy chọn. */
    val visibleFields: List<StatementColumnField> get() = visibleFieldsOf(amountMode)

    val requiredFields: List<StatementColumnField> get() = amountMode.requiredFields()

    fun labelOf(field: StatementColumnField): String? = columns[field]

    fun isRequired(field: StatementColumnField): Boolean = field in requiredFields

    /** Gán [label] cho [field]; null xóa lựa chọn. Nhãn không có trong [headers] hoặc ô không hiện thì bỏ qua. */
    fun withColumn(field: StatementColumnField, label: String?): MappingDraft = when {
        field !in visibleFields -> this
        label == null -> copy(columns = columns - field)
        label !in headers || !StatementMappingJson.isLabelAcceptable(label) -> this
        else -> copy(columns = columns + (field to label))
    }

    /** Đổi cách ghi số tiền: bỏ các cột không còn thuộc cách ghi mới (ví dụ chuyển sang một cột thì bỏ cột Có/Nợ). */
    fun withAmountMode(mode: StatementAmountMode): MappingDraft {
        if (mode == amountMode) return this
        val visible = visibleFieldsOf(mode)
        return copy(amountMode = mode, columns = columns.filterKeys { it in visible })
    }

    /** Áp cấu hình đã lưu của tài khoản làm gợi ý: chỉ nhận cột có nhãn nằm trong tệp này, bỏ phần không khớp. */
    fun withSaved(saved: SavedColumnMapping): MappingDraft {
        val mode = saved.amountMode ?: amountMode
        val visible = visibleFieldsOf(mode)
        val matched = saved.columns.filter { (field, label) ->
            field in visible && label in headers && StatementMappingJson.isLabelAcceptable(label)
        }
        return copy(
            amountMode = mode,
            columns = columns.filterKeys { it in visible } + matched,
            dateFormat = saved.dateFormat ?: dateFormat,
            thousandSeparator = saved.thousandSeparator ?: thousandSeparator
        )
    }

    /** Ô thứ hai trở đi cùng chọn một cột bị đánh dấu trùng; ô đầu giữ nguyên (thiết kế: "ô chọn sau hiện lỗi"). */
    val fieldErrors: Map<StatementColumnField, MappingFieldError>
        get() {
            val seen = HashSet<String>()
            val errors = LinkedHashMap<StatementColumnField, MappingFieldError>()
            visibleFields.forEach { field ->
                val label = columns[field] ?: return@forEach
                if (!seen.add(label)) errors[field] = MappingFieldError.DUPLICATE
            }
            return errors
        }

    val missingRequired: List<StatementColumnField>
        get() = requiredFields.filter { columns[it] == null }

    /** Chuỗi JSON `mapping` hoặc null khi lựa chọn chưa đủ hợp lệ để gửi. */
    fun toJson(): String? {
        val mapping = toMapping() ?: return null
        val json = StatementMappingJson.build(mapping)
        return json.takeIf { StatementMappingJson.sizeBytes(it) <= StatementMappingJson.MAX_BYTES }
    }

    /** Lý do đầu tiên khiến chưa hợp lệ (không tính mạng và thuê bao), null khi gửi được. */
    val hint: MappingHint?
        get() = when {
            missingRequired.isNotEmpty() -> MappingHint.MISSING_REQUIRED
            fieldErrors.isNotEmpty() -> MappingHint.DUPLICATE
            dateFormat == null -> MappingHint.DATE_FORMAT
            toMapping()?.let { StatementMappingJson.sizeBytes(StatementMappingJson.build(it)) > StatementMappingJson.MAX_BYTES } == true ->
                MappingHint.TOO_LARGE
            else -> null
        }

    val isValid: Boolean get() = hint == null

    private fun toMapping(): StatementMapping? {
        val format = dateFormat ?: return null
        if (missingRequired.isNotEmpty() || fieldErrors.isNotEmpty()) return null
        val used = columns.filterKeys { it in visibleFields }
        return StatementMapping(used, amountMode, format, thousandSeparator)
    }

    companion object {
        fun visibleFieldsOf(mode: StatementAmountMode): List<StatementColumnField> =
            listOf(StatementColumnField.DATE) + mode.amountFields + listOf(
                StatementColumnField.CONTENT,
                StatementColumnField.BALANCE,
                StatementColumnField.SOURCE_ID,
                StatementColumnField.COUNTERPARTY_NAME,
                StatementColumnField.COUNTERPARTY_ACCOUNT
            )

        /** Bản nháp trống từ nội dung 422; cách ghi số tiền gợi ý theo `required_fields` của máy chủ. */
        fun initial(info: MappingRequiredInfo): MappingDraft = MappingDraft(
            headers = info.headers,
            profileCode = info.profileCode,
            amountMode = info.suggestedAmountMode
        )
    }
}
