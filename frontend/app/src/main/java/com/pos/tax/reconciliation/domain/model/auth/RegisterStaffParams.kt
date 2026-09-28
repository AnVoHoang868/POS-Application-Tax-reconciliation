package com.pos.tax.reconciliation.domain.model.auth

import com.pos.tax.reconciliation.domain.model.UserRole

data class RegisterStaffParams(
    val storeId: String = "1",
    val fullName: String,
    val username: String,
    val password: String,
    val phoneNumber: String? = null,
    val email: String? = null,
    val role: UserRole = UserRole.STAFF
)
