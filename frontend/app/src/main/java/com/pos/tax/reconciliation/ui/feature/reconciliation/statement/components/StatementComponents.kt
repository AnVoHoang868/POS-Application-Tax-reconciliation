package com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.OfflineBanner
import com.pos.tax.reconciliation.ui.feature.cashbook.components.ReadOnlyBanner

/** Hai biểu ngữ cố định dưới hero (thiết kế M10 mục 1.3): chỉ đọc rồi cần mạng. Không đóng được. */
@Composable
fun ReconBanners(isReadOnly: Boolean, isOnline: Boolean, modifier: Modifier = Modifier) {
    Column(modifier) {
        if (isReadOnly) ReadOnlyBanner(stringResource(R.string.recon_banner_read_only))
        if (!isOnline) OfflineBanner(stringResource(R.string.recon_banner_offline))
    }
}

/** Khối lỗi chặn: nền errorContainer, biểu tượng và chữ (không chỉ dựa vào màu), [actions] là các nút >= 48dp. */
@Composable
fun ReconErrorBlock(
    message: String,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {}
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
        }
    }
}

/** Nút phụ có viền, cao tối thiểu 48dp. */
@Composable
fun ReconOutlinedAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.heightIn(min = 48.dp)
    ) { Text(text) }
}

/** Dòng ô tích bắt buộc: toàn dòng chạm được, cao tối thiểu 48dp. */
@Composable
fun ConfirmCheckRow(
    checked: Boolean,
    text: String,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(end = 12.dp))
        Text(text = text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

/** Dòng "Bước x/y · ..." là chữ, không chạm được. */
@Composable
fun StepLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    )
}

/** Gói không có đối soát ngân hàng (403 ENTITLEMENT_REQUIRED): thay toàn nội dung; không có nút nâng cấp, không có Thử lại. */
@Composable
fun PlanUnsupportedContent(onBack: () -> Unit, modifier: Modifier = Modifier) {
    CenteredMessage(
        icon = Icons.Default.Lock,
        title = stringResource(R.string.recon_plan_unsupported_title),
        message = stringResource(R.string.recon_plan_unsupported_message),
        actionLabel = stringResource(R.string.recon_plan_unsupported_back),
        onAction = onBack,
        modifier = modifier
    )
}

/** Không có reconciliation.manage (vào bằng liên kết sâu): không gọi API. */
@Composable
fun NoPermissionContent(onBack: () -> Unit, modifier: Modifier = Modifier) {
    CenteredMessage(
        icon = Icons.Default.Lock,
        title = stringResource(R.string.recon_common_no_permission),
        message = stringResource(R.string.recon_common_no_permission_message),
        actionLabel = stringResource(R.string.recon_plan_unsupported_back),
        onAction = onBack,
        modifier = modifier
    )
}

@Composable
private fun CenteredMessage(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ReconOutlinedAction(text = actionLabel, onClick = onAction)
        }
    }
}
