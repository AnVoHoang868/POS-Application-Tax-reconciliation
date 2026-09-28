package com.pos.tax.reconciliation.domain.model.auth

data class ActivateAccountParams(
    val usernameOrPhone: String,
    val activationToken: String,
    val newPassword: String
)
