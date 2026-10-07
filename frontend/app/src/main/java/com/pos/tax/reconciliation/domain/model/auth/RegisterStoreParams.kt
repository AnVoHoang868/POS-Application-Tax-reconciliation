package com.pos.tax.reconciliation.domain.model.auth

data class RegisterStoreParams(
    val storeName: String,
    val adminName: String,
    val email: String,
    val password: String,
    val taxCode: String? = null,
    val phone: String? = null,
    val businessType: String? = null
)
