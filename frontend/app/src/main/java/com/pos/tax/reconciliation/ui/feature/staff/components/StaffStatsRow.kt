package com.pos.tax.reconciliation.ui.feature.staff.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

@Composable
internal fun StaffStatsRow(staffList: List<UserProfile>, modifier: Modifier = Modifier) {
    val active = staffList.count { it.status.equals("ACTIVE", ignoreCase = true) }
    val locked = staffList.count { it.status.equals("LOCKED", ignoreCase = true) }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatMiniCard(stringResource(R.string.m1_staff_stat_total), staffList.size.toString(), Icons.Default.Group, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
        StatMiniCard(stringResource(R.string.m1_staff_stat_active), active.toString(), Icons.Default.CheckCircle, SemanticSuccess, Modifier.weight(1f))
        StatMiniCard(stringResource(R.string.m1_staff_stat_locked), locked.toString(), Icons.Default.Lock, SemanticWarning, Modifier.weight(1f))
    }
}
