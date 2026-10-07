package com.pos.tax.reconciliation.ui.feature.staff

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole

fun roleLabelRes(role: UserRole): Int = when (role) {
    UserRole.ADMIN -> R.string.m1_staff_role_admin
    UserRole.MANAGER -> R.string.m1_staff_role_manager
    UserRole.STAFF -> R.string.m1_staff_role_staff
}
