package com.pos.tax.reconciliation.domain.model.auth

data class InviteStaffParams(
    val fullName: String,
    val username: String,
    val phoneNumber: String? = null,
    val email: String? = null
)
