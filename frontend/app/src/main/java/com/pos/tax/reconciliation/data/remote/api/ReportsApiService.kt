package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.data.remote.dto.reports.CashflowDto
import com.pos.tax.reconciliation.data.remote.dto.reports.InventoryValuationDto
import com.pos.tax.reconciliation.data.remote.dto.reports.OverviewDto
import com.pos.tax.reconciliation.data.remote.dto.reports.ProfitLossDto
import com.pos.tax.reconciliation.data.remote.dto.reports.RevenueReportDto
import com.pos.tax.reconciliation.data.remote.dto.reports.TopProductsDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/** M11 reports (backend `/api/v1/reports`). `from` and `to` are Vietnam dates `yyyy-MM-dd`. All calls need `report.view`. */
interface ReportsApiService {

    @GET("reports/overview")
    suspend fun overview(@Query("from") from: String, @Query("to") to: String): Response<ApiEnvelope<OverviewDto>>

    @GET("reports/revenue")
    suspend fun revenue(
        @Query("from") from: String,
        @Query("to") to: String,
        @Query("group_by") groupBy: String,
        @Query("payment_method") paymentMethod: String? = null
    ): Response<ApiEnvelope<RevenueReportDto>>

    @GET("reports/profit-loss")
    suspend fun profitLoss(@Query("from") from: String, @Query("to") to: String): Response<ApiEnvelope<ProfitLossDto>>

    @GET("reports/cashflow")
    suspend fun cashflow(@Query("from") from: String, @Query("to") to: String): Response<ApiEnvelope<CashflowDto>>

    @GET("reports/top-products")
    suspend fun topProducts(
        @Query("from") from: String,
        @Query("to") to: String,
        @Query("by") by: String,
        @Query("limit") limit: Int
    ): Response<ApiEnvelope<TopProductsDto>>

    @GET("reports/inventory-valuation")
    suspend fun inventoryValuation(
        @Query("limit") limit: Int,
        @Query("cursor") cursor: String? = null,
        @Query("stock_filter") stockFilter: String = "all",
        @Query("search") search: String? = null
    ): Response<ApiEnvelope<InventoryValuationDto>>
}
