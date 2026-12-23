package com.pos.tax.reconciliation.data.remote.dto.tax

import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.DeclarationItem
import com.pos.tax.reconciliation.domain.model.tax.DeclarationPage
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceStatus
import com.pos.tax.reconciliation.domain.model.tax.IndustryLine
import com.pos.tax.reconciliation.domain.model.tax.ManualInputs
import com.pos.tax.reconciliation.domain.model.tax.QuarterResult
import com.pos.tax.reconciliation.domain.model.tax.Settlement
import com.pos.tax.reconciliation.domain.model.tax.TaxDeclaration
import com.pos.tax.reconciliation.domain.model.tax.MethodSource
import com.pos.tax.reconciliation.domain.model.tax.PitMethod
import com.pos.tax.reconciliation.domain.model.tax.PriorRevenueSource
import com.pos.tax.reconciliation.domain.model.tax.ProvisionalMode
import com.pos.tax.reconciliation.domain.model.tax.QuarterEstimate
import com.pos.tax.reconciliation.domain.model.tax.RevenueGroup
import com.pos.tax.reconciliation.domain.model.tax.ScopeStatus
import com.pos.tax.reconciliation.domain.model.tax.TaxScope
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.TaxProfile
import com.pos.tax.reconciliation.domain.model.tax.TaxSummary
import com.pos.tax.reconciliation.domain.model.tax.TaxWarning
import com.pos.tax.reconciliation.domain.model.tax.UnsupportedProduct
import com.pos.tax.reconciliation.domain.model.tax.WarningSeverity
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import java.math.BigDecimal

/*
 * DTO của M11 theo backend/app/modules/tax/api/schemas.py (snake_case). Tiền là số nguyên; tỉ lệ Decimal
 * do pydantic ghi dạng chuỗi nên đọc bằng String rồi đổi sang BigDecimal ở toDomain().
 */

@JsonClass(generateAdapter = true)
data class TaxWarningDto(
    @Json(name = "code") val code: String,
    @Json(name = "severity") val severity: String = "INFO",
    @Json(name = "quarter") val quarter: Int? = null,
    @Json(name = "params") val params: Map<String, String>? = null
) {
    fun toDomain() = TaxWarning(code, WarningSeverity.fromCode(severity), quarter, params.orEmpty())
}

@JsonClass(generateAdapter = true)
data class QuarterEstimateDto(
    @Json(name = "quarter") val quarter: Int,
    @Json(name = "computed") val computed: Boolean = false,
    @Json(name = "partial") val partial: Boolean = false,
    @Json(name = "revenue_cum") val revenueCum: Long = 0,
    @Json(name = "revenue_period") val revenuePeriod: Long = 0,
    @Json(name = "vat_cum") val vatCum: Long? = null,
    @Json(name = "vat_period") val vatPeriod: Long? = null,
    @Json(name = "pit_before_reduction_cum") val pitBeforeReductionCum: Long? = null,
    @Json(name = "pit_cum") val pitCum: Long? = null,
    @Json(name = "pit_period") val pitPeriod: Long? = null,
    @Json(name = "total_cum") val totalCum: Long? = null,
    @Json(name = "total_period") val totalPeriod: Long? = null
) {
    fun toDomain() = QuarterEstimate(
        quarter, computed, partial, revenueCum, revenuePeriod, vatCum, vatPeriod, pitBeforeReductionCum, pitCum, pitPeriod,
        totalCum, totalPeriod
    )
}

@JsonClass(generateAdapter = true)
data class UnsupportedProductDto(
    @Json(name = "product_id") val productId: String,
    @Json(name = "name") val name: String,
    @Json(name = "industry_code") val industryCode: String
) {
    fun toDomain() = UnsupportedProduct(productId, name, industryCode)
}

@JsonClass(generateAdapter = true)
data class TaxSummaryDto(
    @Json(name = "tax_year") val taxYear: Int,
    @Json(name = "through_quarter") val throughQuarter: Int = 1,
    @Json(name = "rule_set_code") val ruleSetCode: String = "",
    @Json(name = "revenue_cumulative") val revenueCumulative: Long = 0,
    @Json(name = "exempt_threshold") val exemptThreshold: Long = 0,
    @Json(name = "pct_method_max") val pctMethodMax: Long = 0,
    @Json(name = "exempt_ratio") val exemptRatio: String = "0",
    @Json(name = "pct_max_ratio") val pctMaxRatio: String = "0",
    @Json(name = "revenue_group") val revenueGroup: String = "UP_TO_EXEMPT",
    @Json(name = "pit_method") val pitMethod: String = "REVENUE_PERCENT",
    @Json(name = "profile_exists") val profileExists: Boolean = false,
    @Json(name = "current_quarter") val currentQuarter: QuarterEstimateDto,
    @Json(name = "quarters") val quarters: List<QuarterEstimateDto> = emptyList(),
    @Json(name = "einvoice_status") val einvoiceStatus: String = "NOT_REQUIRED",
    @Json(name = "einvoice_deadline") val einvoiceDeadline: String? = null,
    @Json(name = "blocked") val blocked: Boolean = false,
    @Json(name = "warnings") val warnings: List<TaxWarningDto> = emptyList(),
    @Json(name = "unsupported_products") val unsupportedProducts: List<UnsupportedProductDto> = emptyList(),
    @Json(name = "scope_status") val scopeStatus: String? = null,
    @Json(name = "scope_reason") val scopeReason: String? = null,
    @Json(name = "available_types") val availableTypes: List<String>? = null
) {
    fun toDomain() = TaxSummary(
        taxYear = taxYear,
        throughQuarter = throughQuarter,
        ruleSetCode = ruleSetCode,
        revenueCumulative = revenueCumulative,
        exemptThreshold = exemptThreshold,
        pctMethodMax = pctMethodMax,
        exemptRatio = exemptRatio.toDecimalOrZero(),
        pctMaxRatio = pctMaxRatio.toDecimalOrZero(),
        revenueGroup = RevenueGroup.fromCode(revenueGroup),
        pitMethod = PitMethod.fromCode(pitMethod),
        profileExists = profileExists,
        currentQuarter = currentQuarter.toDomain(),
        quarters = quarters.map { it.toDomain() },
        einvoiceStatus = EinvoiceStatus.fromCode(einvoiceStatus),
        einvoiceDeadline = VnDate.parse(einvoiceDeadline),
        blocked = blocked,
        warnings = warnings.map { it.toDomain() },
        unsupportedProducts = unsupportedProducts.map { it.toDomain() },
        scope = scopeOf(scopeStatus, scopeReason, availableTypes)
    )
}

@JsonClass(generateAdapter = true)
data class TaxProfileDto(
    @Json(name = "tax_year") val taxYear: Int,
    @Json(name = "exists") val exists: Boolean = false,
    @Json(name = "pit_method") val pitMethod: String = "REVENUE_PERCENT",
    @Json(name = "method_locked_until_year") val methodLockedUntilYear: Int? = null,
    @Json(name = "method_source") val methodSource: String = "CHOSEN",
    @Json(name = "prior_year_revenue") val priorYearRevenue: Long? = null,
    @Json(name = "prior_year_revenue_effective") val priorYearRevenueEffective: Long? = null,
    @Json(name = "prior_year_revenue_source") val priorYearRevenueSource: String = "NONE",
    @Json(name = "prior_year_revenue_system") val priorYearRevenueSystem: Long? = null,
    @Json(name = "business_start_date") val businessStartDate: String? = null,
    @Json(name = "location_code") val locationCode: String? = null,
    @Json(name = "provisional_mode") val provisionalMode: String = "INDUSTRY_RATE_ON_REVENUE",
    @Json(name = "vat_reduction_enabled") val vatReductionEnabled: Boolean = false,
    @Json(name = "pit_reduction_enabled") val pitReductionEnabled: Boolean = true,
    @Json(name = "einvoice_status") val einvoiceStatus: String = "NOT_REQUIRED",
    @Json(name = "einvoice_deadline") val einvoiceDeadline: String? = null,
    @Json(name = "warnings") val warnings: List<TaxWarningDto> = emptyList(),
    @Json(name = "profit_method_enabled") val profitMethodEnabled: Boolean? = null,
    @Json(name = "scope_status") val scopeStatus: String? = null,
    @Json(name = "scope_reason") val scopeReason: String? = null,
    @Json(name = "available_types") val availableTypes: List<String>? = null
) {
    fun toDomain() = TaxProfile(
        taxYear = taxYear,
        exists = exists,
        pitMethod = PitMethod.fromCode(pitMethod),
        methodLockedUntilYear = methodLockedUntilYear,
        methodSource = MethodSource.fromCode(methodSource),
        priorYearRevenue = priorYearRevenue,
        priorYearRevenueEffective = priorYearRevenueEffective,
        priorYearRevenueSource = PriorRevenueSource.fromCode(priorYearRevenueSource),
        priorYearRevenueSystem = priorYearRevenueSystem,
        businessStartDate = VnDate.parse(businessStartDate),
        locationCode = locationCode,
        provisionalMode = ProvisionalMode.fromCode(provisionalMode),
        vatReductionEnabled = vatReductionEnabled,
        pitReductionEnabled = pitReductionEnabled,
        einvoiceStatus = EinvoiceStatus.fromCode(einvoiceStatus),
        einvoiceDeadline = VnDate.parse(einvoiceDeadline),
        warnings = warnings.map { it.toDomain() },
        scope = scopeOf(scopeStatus, scopeReason, availableTypes)
    )
}

/** PUT thay toàn bộ: gửi đủ 7 trường (null của trường tùy chọn được ghi rõ để xóa giá trị). */
@JsonClass(generateAdapter = true)
data class TaxProfileUpdateRequestDto(
    @Json(name = "pit_method") val pitMethod: String,
    @Json(name = "prior_year_revenue") val priorYearRevenue: Long?,
    @Json(name = "business_start_date") val businessStartDate: String?,
    @Json(name = "location_code") val locationCode: String?,
    @Json(name = "provisional_mode") val provisionalMode: String,
    @Json(name = "vat_reduction_enabled") val vatReductionEnabled: Boolean,
    @Json(name = "pit_reduction_enabled") val pitReductionEnabled: Boolean
)

/** Thân của preview và tạo bản nháp. F1 chưa gửi `manual_inputs` (chỉ quyết toán, lát F2). */
@JsonClass(generateAdapter = true)
data class DeclarationRequestDto(
    @Json(name = "tax_year") val taxYear: Int,
    @Json(name = "period_type") val periodType: String,
    @Json(name = "period_no") val periodNo: Int,
    @Json(name = "manual_inputs") val manualInputs: ManualInputsDto? = null
)

/**
 * Dòng danh sách và phần đầu của chi tiết (DeclarationItemOut). Trường lạ (result, lines, warnings...) bị bỏ qua,
 * lát F2 sẽ thêm DTO chi tiết đầy đủ.
 */
@JsonClass(generateAdapter = true)
data class DeclarationItemDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "tax_year") val taxYear: Int,
    @Json(name = "period_type") val periodType: String,
    @Json(name = "period_no") val periodNo: Int = 0,
    @Json(name = "form_code") val formCode: String = "",
    @Json(name = "amendment_no") val amendmentNo: Int? = null,
    @Json(name = "supersedes_id") val supersedesId: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "due_date") val dueDate: String? = null,
    @Json(name = "revenue_total") val revenueTotal: Long = 0,
    @Json(name = "vat_payable") val vatPayable: Long = 0,
    @Json(name = "pit_payable") val pitPayable: Long = 0,
    @Json(name = "pit_reduction_amount") val pitReductionAmount: Long = 0,
    @Json(name = "pit_overpaid") val pitOverpaid: Long? = null,
    @Json(name = "total_payable") val totalPayable: Long? = null,
    @Json(name = "payable_known") val payableKnown: Boolean = true,
    @Json(name = "is_overdue") val isOverdue: Boolean? = null,
    @Json(name = "is_latest") val isLatest: Boolean? = null
) {
    fun toDomain() = DeclarationItem(
        id = id,
        taxYear = taxYear,
        periodType = TaxPeriodType.fromCode(periodType),
        periodNo = periodNo,
        formCode = formCode,
        amendmentNo = amendmentNo,
        supersedesId = supersedesId,
        status = DeclarationStatus.fromCode(status),
        dueDate = VnDate.parse(dueDate),
        revenueTotal = revenueTotal,
        vatPayable = vatPayable,
        pitPayable = pitPayable,
        pitReductionAmount = pitReductionAmount,
        pitOverpaid = pitOverpaid,
        totalPayable = totalPayable,
        payableKnown = payableKnown,
        serverOverdue = isOverdue,
        isLatest = isLatest
    )
}

@JsonClass(generateAdapter = true)
data class DeclarationPageDto(
    @Json(name = "items") val items: List<DeclarationItemDto> = emptyList(),
    @Json(name = "next_cursor") val nextCursor: String? = null
) {
    fun toDomain() = DeclarationPage(items.map { it.toDomain() }, nextCursor)
}

/** Phạm vi từ ba trường của máy chủ; thiếu hoặc mã lạ thì coi là trong phạm vi với quý và thông báo năm. */
internal fun scopeOf(status: String?, reason: String?, types: List<String>?): TaxScope {
    val out = status == "OUT_OF_SCOPE"
    val available = types?.map { TaxPeriodType.fromCode(it) }?.distinct() ?: TaxScope.DEFAULT_TYPES
    return TaxScope(if (out) ScopeStatus.OUT_OF_SCOPE else ScopeStatus.IN_SCOPE, reason, if (out) emptyList() else available)
}

private fun String.toDecimalOrZero(): BigDecimal = toBigDecimalOrNull() ?: BigDecimal.ZERO

// ---------------------------------------------------------------------------
// Lát F2: chi tiết tờ khai
// ---------------------------------------------------------------------------

@JsonClass(generateAdapter = true)
data class ManualInputsDto(
    @Json(name = "pit_provisional_paid") val pitProvisionalPaid: Long? = null,
    @Json(name = "disaster_reduction") val disasterReduction: Long = 0
) {
    fun toDomain() = ManualInputs(pitProvisionalPaid, disasterReduction)
}

/** Các thông báo doanh thu nửa năm của hộ mới ra kinh doanh (Nghị định 68 Điều 9 khoản 1); rỗng với hộ khác. */
@JsonClass(generateAdapter = true)
data class NoticePeriodsDto(
    @Json(name = "new_business") val newBusiness: Boolean = false,
    @Json(name = "periods") val periods: List<NoticePeriodDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class NoticePeriodDto(
    @Json(name = "half") val half: Int = 0,
    @Json(name = "label") val label: String = "",
    @Json(name = "due_date") val dueDate: String = ""
)

/** Số thuế đã nộp thừa trong năm của thông báo năm (mục E của 01/TKN-CNKD), đồng. */
@JsonClass(generateAdapter = true)
data class OverpaidDto(
    @Json(name = "vat") val vat: Long = 0,
    @Json(name = "pit") val pit: Long = 0,
    @Json(name = "total") val total: Long = 0
)

@JsonClass(generateAdapter = true)
data class FinalizeRequestDto(@Json(name = "inputs_hash") val inputsHash: String)

@JsonClass(generateAdapter = true)
data class SubmittedRequestDto(
    @Json(name = "submitted_at") val submittedAt: String,
    @Json(name = "submission_ref") val submissionRef: String
)

@JsonClass(generateAdapter = true)
data class IndustryLineDto(
    @Json(name = "industry_code") val industryCode: String = "",
    @Json(name = "is_vat_reduced_20") val isVatReduced20: Boolean = false,
    @Json(name = "revenue_cum") val revenueCum: Long = 0,
    @Json(name = "vat_cum") val vatCum: Long? = null,
    @Json(name = "pit_cum") val pitCum: Long? = null
) {
    fun toDomain() = IndustryLine(industryCode, isVatReduced20, revenueCum, vatCum, pitCum)
}

@JsonClass(generateAdapter = true)
data class QuarterResultDto(
    @Json(name = "quarter") val quarter: Int,
    @Json(name = "computed") val computed: Boolean = false,
    @Json(name = "partial") val partial: Boolean = false,
    @Json(name = "revenue_cum") val revenueCum: Long = 0,
    @Json(name = "revenue_period") val revenuePeriod: Long = 0,
    @Json(name = "vat_cum") val vatCum: Long? = null,
    @Json(name = "vat_period") val vatPeriod: Long? = null,
    @Json(name = "pit_cum") val pitCum: Long? = null,
    @Json(name = "pit_period") val pitPeriod: Long? = null,
    @Json(name = "pit_after_reduction_cum") val pitAfterReductionCum: Long? = null,
    @Json(name = "pit_after_reduction_period") val pitAfterReductionPeriod: Long? = null,
    @Json(name = "provisional_cum") val provisionalCum: Long? = null,
    @Json(name = "provisional_period") val provisionalPeriod: Long? = null,
    @Json(name = "provisional_after_reduction_cum") val provisionalAfterReductionCum: Long? = null,
    @Json(name = "provisional_after_reduction_period") val provisionalAfterReductionPeriod: Long? = null,
    @Json(name = "lines") val lines: List<IndustryLineDto> = emptyList()
) {
    fun toDomain() = QuarterResult(
        quarter, computed, partial, revenueCum, revenuePeriod, vatCum, vatPeriod, pitCum, pitPeriod,
        pitAfterReductionCum, pitAfterReductionPeriod, provisionalCum, provisionalPeriod,
        provisionalAfterReductionCum, provisionalAfterReductionPeriod, lines.map { it.toDomain() }
    )
}

@JsonClass(generateAdapter = true)
data class SettlementDto(
    @Json(name = "l09") val l09: Long = 0,
    @Json(name = "l10") val l10: Long = 0,
    @Json(name = "l10_groups") val l10Groups: Map<String, Long>? = null,
    @Json(name = "l11") val l11: Long = 0,
    @Json(name = "l12") val l12: String = "0",
    @Json(name = "l13") val l13: Long = 0,
    @Json(name = "l13a") val l13a: Long = 0,
    @Json(name = "l14") val l14: Long = 0,
    @Json(name = "l15") val l15: Long? = null,
    @Json(name = "l16") val l16: Long = 0,
    @Json(name = "l17") val l17: Long? = null,
    @Json(name = "l18") val l18: Long? = null,
    @Json(name = "l19") val l19: Long? = null,
    @Json(name = "l20") val l20: Long? = null
) {
    fun toDomain() = Settlement(
        l09, l10, l10Groups.orEmpty(), l11, l12.toBigDecimalOrNull() ?: BigDecimal.ZERO, l13, l13a, l14, l15, l16,
        l17, l18, l19, l20
    )
}

@JsonClass(generateAdapter = true)
data class DeclarationResultDto(
    @Json(name = "quarters") val quarters: List<QuarterResultDto> = emptyList(),
    @Json(name = "settlement") val settlement: SettlementDto? = null
)

/** DeclarationOut đầy đủ (chi tiết, kết quả của preview, tạo nháp, chốt, bổ sung, nộp). */
@JsonClass(generateAdapter = true)
data class TaxDeclarationDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "tax_year") val taxYear: Int,
    @Json(name = "period_type") val periodType: String,
    @Json(name = "period_no") val periodNo: Int = 0,
    @Json(name = "form_code") val formCode: String = "",
    @Json(name = "amendment_no") val amendmentNo: Int? = null,
    @Json(name = "supersedes_id") val supersedesId: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "due_date") val dueDate: String? = null,
    @Json(name = "finalized_at") val finalizedAt: String? = null,
    @Json(name = "submitted_at") val submittedAt: String? = null,
    @Json(name = "submission_ref") val submissionRef: String? = null,
    @Json(name = "inputs_hash") val inputsHash: String = "",
    @Json(name = "revenue_total") val revenueTotal: Long = 0,
    @Json(name = "vat_payable") val vatPayable: Long = 0,
    @Json(name = "pit_payable") val pitPayable: Long = 0,
    @Json(name = "pit_reduction_amount") val pitReductionAmount: Long = 0,
    @Json(name = "deductible_total") val deductibleTotal: Long? = null,
    @Json(name = "pit_provisional_suggested") val pitProvisionalSuggested: Long? = null,
    @Json(name = "pit_overpaid") val pitOverpaid: Long? = null,
    @Json(name = "rule_set_code") val ruleSetCode: String = "",
    @Json(name = "engine_version") val engineVersion: String = "",
    @Json(name = "pit_method") val pitMethod: String = "REVENUE_PERCENT",
    @Json(name = "provisional_mode") val provisionalMode: String = "INDUSTRY_RATE_ON_REVENUE",
    @Json(name = "through_quarter") val throughQuarter: Int = 1,
    @Json(name = "manual_inputs") val manualInputs: ManualInputsDto? = null,
    @Json(name = "blocked") val blocked: Boolean = false,
    @Json(name = "warnings") val warnings: List<TaxWarningDto> = emptyList(),
    @Json(name = "result") val result: DeclarationResultDto? = null,
    @Json(name = "source_changed") val sourceChanged: Boolean? = null,
    @Json(name = "period_ended") val periodEnded: Boolean? = null,
    @Json(name = "total_payable") val totalPayable: Long? = null,
    @Json(name = "payable_known") val payableKnown: Boolean = true,
    @Json(name = "is_overdue") val isOverdue: Boolean? = null,
    @Json(name = "is_latest") val isLatest: Boolean? = null
) {
    fun toItem() = DeclarationItem(
        id = id, taxYear = taxYear, periodType = TaxPeriodType.fromCode(periodType), periodNo = periodNo,
        formCode = formCode, amendmentNo = amendmentNo, supersedesId = supersedesId,
        status = DeclarationStatus.fromCode(status), dueDate = VnDate.parse(dueDate), revenueTotal = revenueTotal,
        vatPayable = vatPayable, pitPayable = pitPayable, pitReductionAmount = pitReductionAmount,
        pitOverpaid = pitOverpaid, totalPayable = totalPayable, payableKnown = payableKnown,
        serverOverdue = isOverdue, isLatest = isLatest
    )

    fun toDomain() = TaxDeclaration(
        item = toItem(),
        finalizedAt = finalizedAt,
        submittedAt = submittedAt,
        submissionRef = submissionRef,
        inputsHash = inputsHash,
        deductibleTotal = deductibleTotal,
        pitProvisionalSuggested = pitProvisionalSuggested,
        ruleSetCode = ruleSetCode,
        engineVersion = engineVersion,
        pitMethod = PitMethod.fromCode(pitMethod),
        provisionalMode = ProvisionalMode.fromCode(provisionalMode),
        throughQuarter = throughQuarter,
        manualInputs = manualInputs?.toDomain() ?: ManualInputs(null, 0),
        blocked = blocked,
        warnings = warnings.map { it.toDomain() },
        quarters = result?.quarters.orEmpty().map { it.toDomain() },
        settlement = result?.settlement?.toDomain(),
        sourceChanged = sourceChanged,
        periodEnded = periodEnded
    )
}
