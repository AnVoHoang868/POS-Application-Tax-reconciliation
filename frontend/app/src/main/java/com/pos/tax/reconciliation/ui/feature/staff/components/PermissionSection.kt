package com.pos.tax.reconciliation.ui.feature.staff.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.ui.feature.products.components.StatusBadge
import com.pos.tax.reconciliation.ui.feature.staff.permissionLabel

/** Nhóm hiển thị quyền chi tiết. Chỉ để sắp xếp giao diện; cờ quyền và cách bật/tắt không đổi. */
private enum class PermissionGroup(@StringRes val titleRes: Int, val flags: Set<String>) {
    SALE(
        R.string.staff_perm_group_sale,
        setOf("sale.create", "price.override", "discount.manual", "payment.confirm_manual", "return.create", "return.approve")
    ),
    GOODS(
        R.string.staff_perm_group_goods,
        setOf("product.write", "customer.manage", "import.create", "debt.pay", "stock.count", "stock.adjust.approve")
    ),
    MONEY(
        R.string.staff_perm_group_money,
        setOf("cashbook.write", "account.manage", "reconciliation.manage", Permissions.TAX_VIEW, Permissions.TAX_MANAGE)
    ),
    OTHER(R.string.staff_perm_group_other, emptySet())
}

private fun groupOf(flag: String): PermissionGroup =
    PermissionGroup.values().firstOrNull { flag in it.flags } ?: PermissionGroup.OTHER

@Composable
internal fun PermissionSection(
    flags: Collection<String>,
    selected: Collection<String>,
    enabled: Boolean,
    onToggle: (String) -> Unit
) {
    val groups = remember(flags) {
        PermissionGroup.values()
            .map { group -> group to flags.filter { groupOf(it) == group } }
            .filter { it.second.isNotEmpty() }
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
            Text(
                text = stringResource(id = R.string.m1_staff_permissions_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(id = R.string.m1_staff_permissions_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
            )
            groups.forEachIndexed { index, (group, groupFlags) ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PermissionGroupBlock(
                    group = group,
                    groupFlags = groupFlags,
                    selected = selected,
                    enabled = enabled,
                    initiallyExpanded = index == 0,
                    onToggle = onToggle
                )
            }
        }
    }
}

@Composable
private fun PermissionGroupBlock(
    group: PermissionGroup,
    groupFlags: List<String>,
    selected: Collection<String>,
    enabled: Boolean,
    initiallyExpanded: Boolean,
    onToggle: (String) -> Unit
) {
    var expanded by rememberSaveable(group.name) { mutableStateOf(initiallyExpanded) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    val onCount = groupFlags.count { it in selected }

    Column(modifier = Modifier.animateContentSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable { expanded = !expanded }
        ) {
            Text(
                text = stringResource(id = group.titleRes),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            StatusBadge(
                text = stringResource(id = R.string.staff_perm_group_count, onCount, groupFlags.size),
                color = if (onCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp).rotate(rotation)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column {
                groupFlags.forEach { flag ->
                    val checked = flag in selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = checked,
                                enabled = enabled,
                                role = Role.Switch,
                                onValueChange = { onToggle(flag) }
                            )
                    ) {
                        Text(
                            text = permissionLabel(flag),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
                    }
                }
            }
        }
    }
}
