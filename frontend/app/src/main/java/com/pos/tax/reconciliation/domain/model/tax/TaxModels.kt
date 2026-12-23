package com.pos.tax.reconciliation.domain.model.tax

import com.pos.tax.reconciliation.core.util.VnDate
import java.math.BigDecimal
import java.math.RoundingMode

/*
 * M11 thuế hộ kinh doanh (lát F1). Tiền là Long VNĐ; tỉ lệ là BigDecimal; ngày là VnDate.
 * Mọi số thuế lấy nguyên từ máy chủ, ứng dụng không tự tính thuế.
 */

enum class PitMethod(val code: String) {
    REVENUE_PERCENT("REVENUE_PERCENT"),
    PROFIT_BASED("PROFIT_BASED"),

    /** Mã lạ từ máy chủ: không được đoán thành giá trị khác (có thể bị ghi đè khi lưu hồ sơ). */
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): PitMethod = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

enum class ProvisionalMode(val code: String) {
    INDUSTRY_RATE_ON_REVENUE("INDUSTRY_RATE_ON_REVENUE"),
    PROFIT_RATE_ON_REVENUE("PROFIT_RATE_ON_REVENUE"),
    NONE("NONE"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): ProvisionalMode = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

enum class TaxPeriodType(val code: String) {
    QUARTER("QUARTER"),
    ANNUAL_NOTICE("ANNUAL_NOTICE"),
    ANNUAL_SETTLEMENT("ANNUAL_SETTLEMENT");

    companion object {
        fun fromCode(code: String?): TaxPeriodType = entries.firstOrNull { it.code == code } ?: QUARTER
    }
}

enum class DeclarationStatus(val code: String) {
    DRAFT("DRAFT"),
    FINALIZED("FINALIZED"),
    SUBMITTED("SUBMITTED");

    companion object {
        /** null (xem thử, chưa lưu) và mã lạ đều trả null. */
        fun fromCode(code: String?): DeclarationStatus? = entries.firstOrNull { it.code == code }
    }
}

enum class RevenueGroup(val code: String) {
    UP_TO_EXEMPT("UP_TO_EXEMPT"),
    ABOVE_EXEMPT("ABOVE_EXEMPT"),
    OVER_PCT_MAX("OVER_PCT_MAX"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): RevenueGroup = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

enum class EinvoiceStatus(val code: String) {
    NOT_REQUIRED("NOT_REQUIRED"),
    OPTIONAL_REGISTERED("OPTIONAL_REGISTERED"),
    REQUIRED_PENDING_REGISTRATION("REQUIRED_PENDING_REGISTRATION"),
    REGISTERED("REGISTERED"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): EinvoiceStatus = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

enum class MethodSource(val code: String) {
    CHOSEN("CHOSEN"),
    FORCED_OVER_3B("FORCED_OVER_3B");

    companion object {
        fun fromCode(code: String?): MethodSource = entries.firstOrNull { it.code == code } ?: CHOSEN
    }
}

enum class PriorRevenueSource(val code: String) {
    DATA("DATA"),
    MANUAL("MANUAL"),
    NONE("NONE");

    companion object {
        fun fromCode(code: String?): PriorRevenueSource = entries.firstOrNull { it.code == code } ?: NONE
    }
}

/** Mức cảnh báo, theo thứ tự hiển thị (nặng trước). Mức lạ coi như INFO. */
enum class WarningSeverity(val code: String, val rank: Int) {
    BLOCKING("BLOCKING", 0),
    CRITICAL("CRITICAL", 1),
    WARNING("WARNING", 2),
    INFO("INFO", 3);

    companion object {
        fun fromCode(code: String?): WarningSeverity = entries.firstOrNull { it.code == code } ?: INFO
    }
}

/** Mã lỗi riêng M11 (backend `service/codes.py`). Logic dựa vào mã, không so chuỗi thông báo. */
object TaxErrorCode {
    const val VALIDATION_FAILED = "VALIDATION_FAILED"
    const val PERMISSION_DENIED = "PERMISSION_DENIED"
    const val TAX_PERIOD_INVALID = "TAX_PERIOD_INVALID"
    const val TAX_METHOD_LOCKED = "TAX_METHOD_LOCKED"
    const val TAX_PROFILE_REQUIRED = "TAX_PROFILE_REQUIRED"
    const val TAX_PERIOD_NOT_ENDED = "TAX_PERIOD_NOT_ENDED"
    const val TAX_DECLARATION_NOT_APPLICABLE = "TAX_DECLARATION_NOT_APPLICABLE"
    const val TAX_OUT_OF_SCOPE = "TAX_OUT_OF_SCOPE"
    /** 422: phương pháp lợi nhuận đã tắt (chỉ tính TNCN theo doanh thu); details.tax_year, supported_method. */
    const val TAX_PROFIT_METHOD_UNSUPPORTED = "TAX_PROFIT_METHOD_UNSUPPORTED"
    const val TAX_DECLARATION_FINALIZED = "TAX_DECLARATION_FINALIZED"
    const val TAX_DECLARATION_NOT_FINALIZED = "TAX_DECLARATION_NOT_FINALIZED"
    const val TAX_DRAFT_EXISTS = "TAX_DRAFT_EXISTS"
    const val TAX_DRAFT_STALE = "TAX_DRAFT_STALE"
    const val TAX_NOT_LATEST_AMENDMENT = "TAX_NOT_LATEST_AMENDMENT"
    const val TAX_RULE_SET_MISSING = "TAX_RULE_SET_MISSING"
    const val TAX_RULE_SET_AMBIGUOUS = "TAX_RULE_SET_AMBIGUOUS"
}

/** Lý do `details.reason` của TAX_DECLARATION_NOT_APPLICABLE. */
object TaxNotApplicableReason {
    const val NOT_PROFIT_BASED = "NOT_PROFIT_BASED"
    const val REVENUE_ABOVE_EXEMPT = "REVENUE_ABOVE_EXEMPT"
}

data class TaxWarning(
    val code: String,
    val severity: WarningSeverity,
    val quarter: Int?,
    val params: Map<String, String>
)

/** BLOCKING, CRITICAL, WARNING, INFO; cùng mức thì theo quý tăng dần rồi theo mã (khớp thứ tự máy chủ). */
fun List<TaxWarning>.sortedForDisplay(): List<TaxWarning> =
    sortedWith(compareBy<TaxWarning>({ it.severity.rank }, { it.quarter ?: 0 }, { it.code }))

/** Ước tính thuế một quý; `null` là chưa tính được (ngoài phạm vi hệ thống). */
data class QuarterEstimate(
    val quarter: Int,
    val computed: Boolean,
    val partial: Boolean,
    val revenueCum: Long,
    val revenuePeriod: Long,
    val vatCum: Long?,
    val vatPeriod: Long?,
    val pitBeforeReductionCum: Long?,
    val pitCum: Long?,
    val pitPeriod: Long?,
    /** VAT + TNCN lũy kế do máy chủ cộng; null khi cả hai chưa tính (không tự cộng ở máy). */
    val totalCum: Long? = null,
    /** VAT + TNCN của quý do máy chủ cộng; null khi cả hai chưa tính (không tự cộng ở máy). */
    val totalPeriod: Long? = null
)

data class UnsupportedProduct(val productId: String, val name: String, val industryCode: String)

/** Phạm vi hỗ trợ do máy chủ quyết định (ứng dụng không tự so ngưỡng 3 tỷ). */
enum class ScopeStatus { IN_SCOPE, OUT_OF_SCOPE }

/** Lý do ngoài phạm vi (`scope_reason`); mã lạ giữ nguyên chuỗi để hiển thị chung. */
object ScopeReason {
    const val FORCED_OVER_3B = "FORCED_OVER_3B"
    const val LOCKED = "LOCKED"
    const val STORED_PROFIT_BASED = "STORED_PROFIT_BASED"
}

/**
 * Phạm vi hỗ trợ của một năm: [status], [reason] và các loại tờ khai được phép lập ([availableTypes], rỗng khi ngoài phạm vi).
 * Thiếu trường (máy chủ cũ) thì coi như trong phạm vi với quý và thông báo năm ([DEFAULT]).
 */
data class TaxScope(
    val status: ScopeStatus = ScopeStatus.IN_SCOPE,
    val reason: String? = null,
    val availableTypes: List<TaxPeriodType> = DEFAULT_TYPES
) {
    val isOutOfScope: Boolean get() = status == ScopeStatus.OUT_OF_SCOPE

    fun offers(type: TaxPeriodType): Boolean = !isOutOfScope && type in availableTypes

    companion object {
        val DEFAULT_TYPES = listOf(TaxPeriodType.QUARTER, TaxPeriodType.ANNUAL_NOTICE)
        val DEFAULT = TaxScope()
    }
}

data class TaxSummary(
    val taxYear: Int,
    val throughQuarter: Int,
    val ruleSetCode: String,
    val revenueCumulative: Long,
    val exemptThreshold: Long,
    val pctMethodMax: Long,
    val exemptRatio: BigDecimal,
    val pctMaxRatio: BigDecimal,
    val revenueGroup: RevenueGroup,
    val pitMethod: PitMethod,
    val profileExists: Boolean,
    val currentQuarter: QuarterEstimate,
    val quarters: List<QuarterEstimate>,
    val einvoiceStatus: EinvoiceStatus,
    val einvoiceDeadline: VnDate?,
    val blocked: Boolean,
    val warnings: List<TaxWarning>,
    val unsupportedProducts: List<UnsupportedProduct>,
    val scope: TaxScope = TaxScope.DEFAULT
)

data class TaxProfile(
    val taxYear: Int,
    val exists: Boolean,
    val pitMethod: PitMethod,
    val methodLockedUntilYear: Int?,
    val methodSource: MethodSource,
    val priorYearRevenue: Long?,
    val priorYearRevenueEffective: Long?,
    val priorYearRevenueSource: PriorRevenueSource,
    val businessStartDate: VnDate?,
    val locationCode: String?,
    val provisionalMode: ProvisionalMode,
    val vatReductionEnabled: Boolean,
    val pitReductionEnabled: Boolean,
    val einvoiceStatus: EinvoiceStatus,
    val einvoiceDeadline: VnDate?,
    val warnings: List<TaxWarning>,
    val scope: TaxScope = TaxScope.DEFAULT,
    /** Doanh thu năm trước do hệ thống tính từ hóa đơn (null khi chưa có dữ liệu); khác với số nhập tay. */
    val priorYearRevenueSystem: Long? = null
)

/** PUT hồ sơ thay toàn bộ: luôn gửi đủ 7 trường. */
data class TaxProfileUpdate(
    val pitMethod: PitMethod,
    val priorYearRevenue: Long?,
    val businessStartDate: VnDate?,
    val locationCode: String?,
    val provisionalMode: ProvisionalMode,
    val vatReductionEnabled: Boolean,
    val pitReductionEnabled: Boolean
)

/** Một dòng của danh sách tờ khai (cũng là phần đầu của chi tiết). */
data class DeclarationItem(
    val id: String?,
    val taxYear: Int,
    val periodType: TaxPeriodType,
    val periodNo: Int,
    val formCode: String,
    val amendmentNo: Int?,
    val supersedesId: String?,
    val status: DeclarationStatus?,
    val dueDate: VnDate?,
    val revenueTotal: Long,
    val vatPayable: Long,
    val pitPayable: Long,
    val pitReductionAmount: Long,
    val pitOverpaid: Long?,
    /** Tổng VAT + TNCN phải nộp do máy chủ cộng; null (bản cũ, xem thử) thì không tự cộng. */
    val totalPayable: Long? = null,
    /** False khi máy chủ chưa tính được số phải nộp (tờ khai bị chặn, quý chưa đủ dữ liệu): không được hiện 0 hay tự cộng. */
    val payableKnown: Boolean = true,
    /** `is_overdue` của máy chủ (chưa nộp và quá hạn theo giờ Việt Nam); null ở bản xem thử. */
    val serverOverdue: Boolean? = null,
    /** `is_latest` của máy chủ (bản có số bổ sung cao nhất của kỳ); null ở bản xem thử. */
    val isLatest: Boolean? = null
) {
    /** Quá hạn nộp: ưu tiên cờ của máy chủ; chưa có (bản xem thử) thì so ngày hạn với [today] (chỉ khi chưa nộp). */
    fun isOverdue(today: VnDate): Boolean {
        if (status == DeclarationStatus.SUBMITTED) return false
        serverOverdue?.let { return it }
        val due = dueDate ?: return false
        return due < today
    }
}

data class DeclarationPage(val items: List<DeclarationItem>, val nextCursor: String?)

data class DeclarationFilter(
    val taxYear: Int,
    val periodType: TaxPeriodType? = null,
    val status: DeclarationStatus? = null
)

/** Kỳ cần lập hoặc xem thử; quý 1..4, `periodNo` = 0 cho hai loại năm. */
data class DeclarationSpecParams(val taxYear: Int, val periodType: TaxPeriodType, val periodNo: Int)

/** Kết quả POST /declarations: 201 = lập mới, 200 = tính lại bản nháp đang có. */
data class DraftResult(val declaration: TaxDeclaration, val created: Boolean)

/** Quy tắc kỳ thuế thuần Kotlin (khớp ADR 7.4), để kiểm thử. */
object TaxPeriodRules {
    /** Chỉ chọn được từ năm hệ thống bắt đầu hỗ trợ (bộ luật 2026). */
    const val FIRST_YEAR = 2026

    /** Ngày cuối kỳ: quý 1 = 31/03, 2 = 30/06, 3 = 30/09, 4 = 31/12; hai loại năm = 31/12. */
    fun periodEnd(year: Int, type: TaxPeriodType, periodNo: Int): VnDate = when (type) {
        TaxPeriodType.QUARTER -> when (periodNo) {
            1 -> VnDate(year, 3, 31)
            2 -> VnDate(year, 6, 30)
            3 -> VnDate(year, 9, 30)
            else -> VnDate(year, 12, 31)
        }
        else -> VnDate(year, 12, 31)
    }

    /** Ngày sớm nhất chốt được: ngày hôm sau ngày cuối kỳ. */
    fun firstFinalizableDay(year: Int, type: TaxPeriodType, periodNo: Int): VnDate = periodEnd(year, type, periodNo).plusDays(1)

    /** Kỳ đã kết thúc khi hôm nay (giờ Việt Nam) sau ngày cuối kỳ. */
    fun isEnded(year: Int, type: TaxPeriodType, periodNo: Int, today: VnDate): Boolean =
        today > periodEnd(year, type, periodNo)

    /** Các năm chọn được, mới nhất trước: từ [FIRST_YEAR] đến năm hiện tại (ít nhất một năm). */
    fun selectableYears(currentYear: Int): List<Int> =
        (currentYear.coerceAtLeast(FIRST_YEAR) downTo FIRST_YEAR).toList()

}

/** Hiển thị tỉ lệ thập phân của máy chủ ("0.4500") thành phần trăm kiểu Việt ("45%", "13,3%"), tối đa một chữ số lẻ. */
fun BigDecimal.toPercentText(): String {
    val pct = multiply(BigDecimal(100)).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros()
    return pct.toPlainString().replace('.', ',') + "%"
}

/** Phần đầy của thanh tiến độ (0..1), hạn ở 100%. */
fun BigDecimal.toFillFraction(): Float = coerceIn(BigDecimal.ZERO, BigDecimal.ONE).toFloat()

// ---------------------------------------------------------------------------
// Lát F2: chi tiết tờ khai (S4)
// ---------------------------------------------------------------------------

/** Số do người dùng nhập, chỉ quyết toán nhận: [15] đã tạm nộp (tùy chọn) và [16] giảm thiên tai (mặc định 0). */
data class ManualInputs(val pitProvisionalPaid: Long?, val disasterReduction: Long = 0)

/** Dòng theo ngành trong một quý của kết quả. */
data class IndustryLine(
    val industryCode: String,
    val isVatReduced20: Boolean,
    val revenueCum: Long,
    val vatCum: Long?,
    val pitCum: Long?
)

/** Kết quả một quý của tờ khai (engine `QuarterOut`); số `null` là chưa tính được. */
data class QuarterResult(
    val quarter: Int,
    val computed: Boolean,
    val partial: Boolean,
    val revenueCum: Long,
    val revenuePeriod: Long,
    val vatCum: Long?,
    val vatPeriod: Long?,
    val pitCum: Long?,
    val pitPeriod: Long?,
    val pitAfterReductionCum: Long?,
    val pitAfterReductionPeriod: Long?,
    val provisionalCum: Long?,
    val provisionalPeriod: Long?,
    val provisionalAfterReductionCum: Long?,
    val provisionalAfterReductionPeriod: Long?,
    val lines: List<IndustryLine>
)

/** Các chỉ tiêu mẫu 02/CNKD-TNCN-QTT ([09] đến [20]); `l10Groups` có khóa A, B, C, D, DD, E. */
data class Settlement(
    val l09: Long,
    val l10: Long,
    val l10Groups: Map<String, Long>,
    val l11: Long,
    val l12: BigDecimal,
    val l13: Long,
    val l13a: Long,
    val l14: Long,
    val l15: Long?,
    val l16: Long,
    val l17: Long?,
    val l18: Long?,
    val l19: Long?,
    val l20: Long?
)

/** Chi tiết tờ khai đã lưu hoặc xem thử (khi đó `item.id`, `item.status`, `item.amendmentNo` là null). */
data class TaxDeclaration(
    val item: DeclarationItem,
    val finalizedAt: String?,
    val submittedAt: String?,
    val submissionRef: String?,
    val inputsHash: String,
    val deductibleTotal: Long?,
    val pitProvisionalSuggested: Long?,
    val ruleSetCode: String,
    val engineVersion: String,
    val pitMethod: PitMethod,
    val provisionalMode: ProvisionalMode,
    val throughQuarter: Int,
    val manualInputs: ManualInputs,
    val blocked: Boolean,
    val warnings: List<TaxWarning>,
    val quarters: List<QuarterResult>,
    val settlement: Settlement?,
    val sourceChanged: Boolean?,
    val periodEnded: Boolean?
) {
    val id: String? get() = item.id
    val status: DeclarationStatus? get() = item.status
    val isPreview: Boolean get() = item.id == null
    val periodType: TaxPeriodType get() = item.periodType
    val amendmentNo: Int get() = item.amendmentNo ?: 0

    /** Quý của tờ khai (quý `throughQuarter`) trong kết quả; dùng cho khối "Theo ngành". */
    val currentQuarter: QuarterResult? get() = quarters.firstOrNull { it.quarter == throughQuarter } ?: quarters.lastOrNull()

    /** Cảnh báo mức chặn (BLOCKING). */
    val blockingWarnings: List<TaxWarning> get() = warnings.filter { it.severity == WarningSeverity.BLOCKING }

    val hasProvisionalPaidRequired: Boolean get() = warnings.any { it.code == "PROVISIONAL_PAID_REQUIRED" }
}

/** Tệp xuất từ máy chủ (bảng đối chiếu .xlsx). */
class ExportedTaxFile(val fileName: String, val bytes: ByteArray)

/** Tệp đã ghi vào bộ nhớ tạm để chia sẻ. */
data class SharedTaxFile(val uriString: String, val mime: String)

/** Có phải tờ khai quyết toán nhận hai ô nhập [15], [16]. */
fun TaxDeclaration.acceptsManualInputs(): Boolean = periodType == TaxPeriodType.ANNUAL_SETTLEMENT

/** Một thông báo doanh thu nửa năm của hộ mới ra kinh doanh: `half` 1 là 6 tháng đầu năm, 2 là 6 tháng cuối năm. */
data class NoticeHalf(val half: Int, val label: String, val dueDate: String)
