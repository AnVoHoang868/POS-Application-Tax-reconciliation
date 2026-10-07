package com.pos.tax.reconciliation.ui.feature.staff.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.auth.UserProfile

@Composable
internal fun StaffStatsRow(staffList: List<UserProfile>) {
    val active = staffList.count { it.status.equals("ACTIVE", ignoreCase = true) }
    val locked = staffList.count { it.status.equals("LOCKED", ignoreCase = true) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatMiniCard(stringResource(id = R.string.m1_staff_stat_total), staffList.size.toString(), Modifier.weight(1f))
        StatMiniCard(stringResource(id = R.string.m1_staff_stat_active), active.toString(), Modifier.weight(1f))
        StatMiniCard(stringResource(id = R.string.m1_staff_stat_locked), locked.toString(), Modifier.weight(1f))
    }
}
