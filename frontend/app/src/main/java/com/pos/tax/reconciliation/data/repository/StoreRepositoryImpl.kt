package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.StoreApiService
import com.pos.tax.reconciliation.data.remote.dto.store.StoreUpdateRequestDto
import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig
import com.pos.tax.reconciliation.domain.model.store.Store
import com.pos.tax.reconciliation.domain.model.store.UpdateStoreParams
import com.pos.tax.reconciliation.domain.repository.StoreRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StoreRepositoryImpl @Inject constructor(
    private val api: StoreApiService
) : StoreRepository {

    override suspend fun getStore(): AppResult<Store> =
        safeApiCall { api.getStore() }.map { it.toDomain() }

    override suspend fun updateStore(params: UpdateStoreParams): AppResult<Store> {
        val dto = StoreUpdateRequestDto(
            name = params.name,
            taxCode = params.taxCode,
            businessType = params.businessType,
            taxFilingPeriod = params.taxFilingPeriod,
            phone = params.phone,
            email = params.email,
            address = params.address
        )
        return safeApiCall { api.updateStore(dto) }.map { it.toDomain() }
    }

    override suspend fun getLoyaltyConfig(): AppResult<LoyaltyConfig> =
        safeApiCall { api.getSettings() }.map { it.toLoyaltyConfig() }
}
