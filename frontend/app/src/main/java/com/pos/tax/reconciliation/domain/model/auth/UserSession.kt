package com.pos.tax.reconciliation.domain.model.auth

data class UserSession(
    val accessToken: String,
    val tokenType: String = "bearer",
    val user: UserProfile
)
