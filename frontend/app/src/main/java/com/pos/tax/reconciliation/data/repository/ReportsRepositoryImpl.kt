package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.ReportsApiService
import com.pos.tax.reconciliation.data.remote.dto.reports.toDomain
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
import javax.inject.Singleton

@Singleton
class ReportsRepositoryImpl @Inject constructor(private val api: ReportsApiService) : ReportsRepository {

    override suspend fun overview(range: ReportRange): AppResult<Overview> =
        safeApiCall { api.overview(range.from.toIso(), range.to.toIso()) }.map { it.toDomain() }

    override suspend fun revenue(range: ReportRange, groupBy: RevenueGroupBy, payment: PaymentFilter): AppResult<RevenueReport> =
        safeApiCall { api.revenue(range.from.toIso(), range.to.toIso(), groupBy.code, payment.code) }.map { it.toDomain() }

    override suspend fun profitLoss(range: ReportRange): AppResult<ProfitLoss> =
        safeApiCall { api.profitLoss(range.from.toIso(), range.to.toIso()) }.map { it.toDomain() }

    override suspend fun cashflow(range: ReportRange): AppResult<CashflowReport> =
        safeApiCall { api.cashflow(range.from.toIso(), range.to.toIso()) }.map { it.toDomain() }

    override suspend fun topProducts(range: ReportRange, rank: ProductRank, limit: Int): AppResult<List<TopProduct>> =
        safeApiCall { api.topProducts(range.from.toIso(), range.to.toIso(), rank.code, limit) }
            .map { dto -> dto.items.map { it.toDomain() } }

    override suspend fun inventory(cursor: String?, filter: InventoryFilter, search: String, limit: Int): AppResult<InventoryPage> =
        safeApiCall { api.inventoryValuation(limit, cursor, filter.code, search.trim().ifEmpty { null }) }.map { it.toDomain() }
}
