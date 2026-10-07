package com.pos.tax.reconciliation.domain.model.auth

data class ChangePasswordParams(
    val currentPassword: String,
    val newPassword: String
)
