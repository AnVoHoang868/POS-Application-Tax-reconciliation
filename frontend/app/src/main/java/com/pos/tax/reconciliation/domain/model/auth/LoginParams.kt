package com.pos.tax.reconciliation.domain.model.auth

data class LoginParams(
    val usernameOrPhone: String,
    val password: String
)
