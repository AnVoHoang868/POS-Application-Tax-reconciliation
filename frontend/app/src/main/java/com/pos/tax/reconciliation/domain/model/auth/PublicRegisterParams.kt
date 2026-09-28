package com.pos.tax.reconciliation.domain.model.auth

data class PublicRegisterParams(
    val fullName: String,
    val username: String,
    val password: String,
    val phoneNumber: String? = null,
    val email: String? = null,
    val storeName: String? = null
)
