package com.pos.tax.reconciliation.ui.feature.tax

import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.DeclarationItem
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.ManualInputs
import com.pos.tax.reconciliation.domain.model.tax.Settlement
import com.pos.tax.reconciliation.domain.model.tax.TaxDeclaration
import com.pos.tax.reconciliation.domain.model.tax.TaxWarning
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceStatus
import com.pos.tax.reconciliation.domain.model.tax.MethodSource
import com.pos.tax.reconciliation.domain.model.tax.PitMethod
import com.pos.tax.reconciliation.domain.model.tax.PriorRevenueSource
import com.pos.tax.reconciliation.domain.model.tax.ProvisionalMode
import com.pos.tax.reconciliation.domain.model.tax.QuarterEstimate
import com.pos.tax.reconciliation.domain.model.tax.RevenueGroup
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.TaxProfile
import com.pos.tax.reconciliation.domain.model.tax.TaxSummary
import java.math.BigDecimal

/** Quyền thuế: [view] = tax.view, [manage] = tax.manage; [loaded] = cờ quyền đã nạp từ máy chủ. */
fun taxChecker(view: Boolean = false, manage: Boolean = false, readOnly: Boolean = false, loaded: Boolean = true): PermissionChecker =
    PermissionChecker().apply {
        if (loaded) {
            val flags = buildList {
                if (view) add(Permissions.TAX_VIEW)
                if (manage) add(Permissions.TAX_MANAGE)
            }
            update(flags, subscriptionReadOnly = readOnly)
        }
    }

fun quarter(q: Int = 4, computed: Boolean = true, partial: Boolean = false, vat: Long? = 1_000, pit: Long? = 500) =
    QuarterEstimate(q, computed, partial, 200_000_000, 50_000_000, vat, vat, pit, pit, pit)

fun summary(
    year: Int = 2026,
    profileExists: Boolean = true,
    revenue: Long = 400_000_000,
    blocked: Boolean = false
) = TaxSummary(
    taxYear = year, throughQuarter = 4, ruleSetCode = "VN-2026", revenueCumulative = revenue,
    exemptThreshold = 1_000_000_000, pctMethodMax = 3_000_000_000,
    exemptRatio = BigDecimal("0.4"), pctMaxRatio = BigDecimal("0.1333"),
    revenueGroup = RevenueGroup.UP_TO_EXEMPT, pitMethod = PitMethod.REVENUE_PERCENT, profileExists = profileExists,
    currentQuarter = quarter(), quarters = listOf(quarter(1), quarter(2)), einvoiceStatus = EinvoiceStatus.NOT_REQUIRED,
    einvoiceDeadline = null, blocked = blocked, warnings = emptyList(), unsupportedProducts = emptyList()
)

fun profile(
    year: Int = 2026,
    exists: Boolean = true,
    method: PitMethod = PitMethod.REVENUE_PERCENT,
    source: MethodSource = MethodSource.CHOSEN,
    lockedUntil: Int? = null,
    prior: Long? = null,
    vatReduction: Boolean = false,
    location: String? = null
) = TaxProfile(
    taxYear = year, exists = exists, pitMethod = method, methodLockedUntilYear = lockedUntil, methodSource = source,
    priorYearRevenue = prior, priorYearRevenueEffective = prior, priorYearRevenueSource = PriorRevenueSource.NONE,
    businessStartDate = null, locationCode = location, provisionalMode = ProvisionalMode.INDUSTRY_RATE_ON_REVENUE,
    vatReductionEnabled = vatReduction, pitReductionEnabled = false, einvoiceStatus = EinvoiceStatus.NOT_REQUIRED,
    einvoiceDeadline = null, warnings = emptyList()
)

fun declaration(
    id: String? = "d1",
    type: TaxPeriodType = TaxPeriodType.QUARTER,
    no: Int = 3,
    amendment: Int? = 0,
    status: DeclarationStatus? = DeclarationStatus.DRAFT,
    due: VnDate? = VnDate(2026, 10, 30),
    isLatest: Boolean? = null,
    serverOverdue: Boolean? = null
) = DeclarationItem(
    id = id, taxYear = 2026, periodType = type, periodNo = no, formCode = "01/CNKD", amendmentNo = amendment,
    supersedesId = null, status = status, dueDate = due, revenueTotal = 1_000, vatPayable = 10, pitPayable = 5,
    pitReductionAmount = 0, pitOverpaid = null, serverOverdue = serverOverdue, isLatest = isLatest
)

/** Chi tiết tờ khai (DeclarationOut) tối thiểu cho test của S4. */
fun detail(
    id: String? = "d1",
    type: TaxPeriodType = TaxPeriodType.QUARTER,
    no: Int = 3,
    status: DeclarationStatus? = DeclarationStatus.DRAFT,
    amendment: Int? = 0,
    blocked: Boolean = false,
    hash: String = "a".repeat(64),
    warnings: List<TaxWarning> = emptyList(),
    settlement: Settlement? = null,
    manual: ManualInputs = ManualInputs(null, 0),
    finalizedAt: String? = null,
    sourceChanged: Boolean? = null,
    isLatest: Boolean? = null,
    year: Int = 2026
) = TaxDeclaration(
    item = declaration(id = id, type = type, no = no, amendment = amendment, status = status, isLatest = isLatest)
        .copy(taxYear = year),
    finalizedAt = finalizedAt, submittedAt = null, submissionRef = null, inputsHash = hash, deductibleTotal = null,
    pitProvisionalSuggested = null, ruleSetCode = "HKD_2026_V1", engineVersion = "m11-engine/2", pitMethod = PitMethod.PROFIT_BASED,
    provisionalMode = ProvisionalMode.INDUSTRY_RATE_ON_REVENUE, throughQuarter = no.coerceIn(1, 4), manualInputs = manual,
    blocked = blocked, warnings = warnings, quarters = emptyList(), settlement = settlement, sourceChanged = sourceChanged,
    periodEnded = null
)

fun settlement(l15: Long? = null) = Settlement(
    l09 = 1_200_000_000, l10 = 0, l10Groups = mapOf("A" to 0L), l11 = 1_200_000_000, l12 = BigDecimal("0.15"), l13 = 180_000_000,
    l13a = 54_000_000, l14 = 0, l15 = l15, l16 = 0, l17 = null, l18 = null, l19 = null, l20 = null
)
