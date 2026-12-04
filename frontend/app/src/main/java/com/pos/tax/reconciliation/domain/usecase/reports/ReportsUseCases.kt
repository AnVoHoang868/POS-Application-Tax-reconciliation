package com.pos.tax.reconciliation.domain.usecase.reports

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.reports.CashflowReport
import com.pos.tax.reconciliation.domain.model.reports.InventoryFilter
import com.pos.tax.reconciliation.domain.model.reports.InventoryPage
import com.pos.tax.reconciliation.domain.model.reports.Overview
import com.pos.tax.reconciliation.domain.model.reports.PaymentFilter
import com.pos.tax.reconciliation.domain.model.reports.ProductRank
import com.pos.tax.reconciliation.domain.model.reports.ProfitLoss
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy
import com.pos.tax.reconciliation.domain.model.reports.RevenueReport
import com.pos.tax.reconciliation.domain.model.reports.TopProduct
import com.pos.tax.reconciliation.domain.repository.ReportsRepository
import javax.inject.Inject

class GetOverviewUseCase @Inject constructor(private val repository: ReportsRepository) {
    suspend operator fun invoke(range: ReportRange): AppResult<Overview> = repository.overview(range)
}

class GetRevenueReportUseCase @Inject constructor(private val repository: ReportsRepository) {
    suspend operator fun invoke(range: ReportRange, groupBy: RevenueGroupBy, payment: PaymentFilter): AppResult<RevenueReport> =
        repository.revenue(range, groupBy, payment)
}

class GetProfitLossUseCase @Inject constructor(private val repository: ReportsRepository) {
    suspend operator fun invoke(range: ReportRange): AppResult<ProfitLoss> = repository.profitLoss(range)
}

class GetCashflowReportUseCase @Inject constructor(private val repository: ReportsRepository) {
    suspend operator fun invoke(range: ReportRange): AppResult<CashflowReport> = repository.cashflow(range)
}

class GetTopProductsUseCase @Inject constructor(private val repository: ReportsRepository) {
    suspend operator fun invoke(range: ReportRange, rank: ProductRank): AppResult<List<TopProduct>> =
        repository.topProducts(range, rank)
}

class GetInventoryValuationUseCase @Inject constructor(private val repository: ReportsRepository) {
    suspend operator fun invoke(cursor: String?, filter: InventoryFilter, search: String): AppResult<InventoryPage> =
        repository.inventory(cursor, filter, search)
}
