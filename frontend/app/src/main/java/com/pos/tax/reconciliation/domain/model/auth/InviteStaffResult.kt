package com.pos.tax.reconciliation.domain.model.auth

data class InviteStaffResult(
    val user: UserProfile,
    val temporaryPassword: String,
    val activationToken: String
)
