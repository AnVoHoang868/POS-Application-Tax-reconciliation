package com.pos.tax.reconciliation.domain.model.store

data class Store(
    val id: String,
    val name: String,
    val taxCode: String?,
    val businessType: String?,
    /** MONTH hoặc QUARTER. */
    val taxFilingPeriod: String,
    val phone: String?,
    val email: String?,
    val address: String?
)

data class UpdateStoreParams(
    val name: String,
    val taxCode: String,
    val businessType: String,
    val taxFilingPeriod: String,
    val phone: String,
    val email: String,
    val address: String
)
