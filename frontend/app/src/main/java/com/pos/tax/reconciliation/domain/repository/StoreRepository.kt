package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig
import com.pos.tax.reconciliation.domain.model.store.Store
import com.pos.tax.reconciliation.domain.model.store.UpdateStoreParams

interface StoreRepository {
    suspend fun getStore(): AppResult<Store>
    suspend fun updateStore(params: UpdateStoreParams): AppResult<Store>
    suspend fun getLoyaltyConfig(): AppResult<LoyaltyConfig>
}
