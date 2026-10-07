package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Hộp thoại chuẩn của ứng dụng: góc bo lớn, tiêu đề (kèm biểu tượng tuỳ chọn), nội dung cuộn được,
 * hai nút cùng hàng (Hủy / Xác nhận). Chạm ra ngoài ô nhập thì ẩn bàn phím; khi [loading] khóa mọi nút
 * và không cho đóng để tránh gửi hai lần (UIRule 3.3).
 *
 * @param destructive nút xác nhận tô màu lỗi (xóa, khóa tài khoản...).
 * @param dismissLabel null = chỉ có một nút xác nhận.
 */
@Composable
fun AppDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    dismissLabel: String? = null,
    loading: Boolean = false,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    // Inset của cửa sổ chính (thanh trạng thái, thanh điều hướng, bàn phím). Cửa sổ hộp thoại có thể không
    // nhận được inset khi vẽ tràn viền nên lấy từ cửa sổ chính, rồi chọn giá trị lớn hơn ở mỗi cạnh.
    val hostInsets = WindowInsets.safeDrawing.asPaddingValues()
    val hostDirection = LocalLayoutDirection.current
    Dialog(
        onDismissRequest = { if (!loading) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val ownInsets = WindowInsets.safeDrawing.asPaddingValues()
        val ownDirection = LocalLayoutDirection.current
        // Cửa sổ hộp thoại vẽ tràn viền: tự chừa chỗ cho thanh trạng thái, thanh điều hướng hệ thống và bàn phím.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = maxOf(hostInsets.calculateLeftPadding(hostDirection), ownInsets.calculateLeftPadding(ownDirection)),
                    top = maxOf(hostInsets.calculateTopPadding(), ownInsets.calculateTopPadding()),
                    end = maxOf(hostInsets.calculateRightPadding(hostDirection), ownInsets.calculateRightPadding(ownDirection)),
                    bottom = maxOf(hostInsets.calculateBottomPadding(), ownInsets.calculateBottomPadding())
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { if (!loading) onDismiss() }
        ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = modifier
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { /* chặn chạm xuyên xuống lớp nền */ }
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                DialogHeader(title = title, icon = icon, destructive = destructive)
                Spacer(Modifier.height(16.dp))
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clearFocusOnTapOutside()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    content = content
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    if (dismissLabel != null) {
                        OutlinedButton(
                            onClick = onDismiss,
                            enabled = !loading,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) { Text(dismissLabel) }
                    }
                    Button(
                        onClick = onConfirm,
                        enabled = confirmEnabled && !loading,
                        shape = RoundedCornerShape(12.dp),
                        colors = if (destructive) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        } else ButtonDefaults.buttonColors(),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text(confirmLabel, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun DialogHeader(title: String, icon: ImageVector?, destructive: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (icon != null) {
            Surface(
                shape = CircleShape,
                color = if (destructive) MaterialTheme.colorScheme.errorContainer
                else MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (destructive) MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

/** Đoạn mô tả ngắn trong hộp thoại. */
@Composable
fun DialogMessage(text: String, modifier: Modifier = Modifier, centered: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        modifier = modifier.fillMaxWidth()
    )
}
