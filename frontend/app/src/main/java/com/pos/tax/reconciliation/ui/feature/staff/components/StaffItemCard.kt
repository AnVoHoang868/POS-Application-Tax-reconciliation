package com.pos.tax.reconciliation.ui.feature.staff.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.feature.products.components.StatusBadge
import com.pos.tax.reconciliation.ui.feature.staff.roleLabelRes
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

/**
 * Thẻ nhân viên: ảnh đại diện (có chấm trạng thái), tên, email / tài khoản, nhãn vai trò và trạng thái.
 * Nút ba chấm mở bảng thao tác do màn danh sách quản lý ([onMoreClick]).
 */
@Composable
internal fun StaffItemCard(
    staff: UserProfile,
    canAct: Boolean,
    onMoreClick: () -> Unit
) {
    val isLocked = staff.status.equals("LOCKED", ignoreCase = true)
    val displayName = staff.fullName.ifEmpty { staff.username }
    val roleColor = when (staff.role) {
        UserRole.ADMIN -> MaterialTheme.colorScheme.error
        UserRole.MANAGER -> MaterialTheme.colorScheme.primary
        UserRole.STAFF -> MaterialTheme.colorScheme.secondary
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = if (canAct) 4.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .alpha(if (isLocked) 0.7f else 1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    AppAvatar(name = displayName, size = 50.dp, muted = isLocked, imageUrl = staff.avatar)
                    Box(
                        modifier = Modifier
                            .size(15.dp)
                            .background(MaterialTheme.colorScheme.surface, CircleShape)
                            .padding(2.5.dp)
                            .background(if (isLocked) SemanticWarning else SemanticSuccess, CircleShape)
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = staff.email ?: staff.username,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                        StatusBadge(stringResource(roleLabelRes(staff.role)), roleColor)
                        if (isLocked) {
                            StatusBadge(stringResource(R.string.m1_staff_badge_locked), SemanticWarning)
                        } else if (staff.mustChangePassword) {
                            StatusBadge(stringResource(R.string.m1_staff_badge_must_change), SemanticWarning)
                        }
                    }
                }
            }

            if (canAct) {
                IconButton(onClick = onMoreClick) {
                    Icon(Icons.Default.MoreVert, stringResource(R.string.m1_staff_menu_more))
                }
            }
        }
    }
}
