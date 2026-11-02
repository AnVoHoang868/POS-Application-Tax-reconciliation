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
 * @param centered kiểu hộp thoại xác nhận xóa theo thiết kế: biểu tượng tròn ở trên, tiêu đề và nội dung căn giữa, nút cao hơn.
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
    centered: Boolean = false,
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
            shape = RoundedCornerShape(if (centered) 28.dp else 24.dp),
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
            Column(modifier = Modifier.padding(horizontal = if (centered) 22.dp else 20.dp, vertical = if (centered) 24.dp else 20.dp)) {
                DialogHeader(title = title, icon = icon, destructive = destructive, centered = centered)
                Spacer(Modifier.height(16.dp))
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clearFocusOnTapOutside()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(if (centered) 8.dp else 14.dp),
                    horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
                    content = content
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    if (dismissLabel != null) {
                        OutlinedButton(
                            onClick = onDismiss,
                            enabled = !loading,
                            shape = RoundedCornerShape(if (centered) 16.dp else 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(if (centered) 52.dp else 48.dp)
                        ) { Text(dismissLabel, fontWeight = if (centered) FontWeight.Bold else null) }
                    }
                    Button(
                        onClick = onConfirm,
                        enabled = confirmEnabled && !loading,
                        shape = RoundedCornerShape(if (centered) 16.dp else 12.dp),
                        colors = if (destructive) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                                disabledContainerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.24f),
                                disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                            )
                        } else ButtonDefaults.buttonColors(),
                        modifier = Modifier
                            .weight(1f)
                            .height(if (centered) 52.dp else 48.dp)
                    ) {
                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimary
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
private fun DialogHeader(title: String, icon: ImageVector?, destructive: Boolean, centered: Boolean) {
    if (centered) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            if (icon != null) {
                Surface(
                    shape = CircleShape,
                    color = if (destructive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
        }
        return
    }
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

/** Như [DialogMessage] nhưng cho phép in đậm một phần (ví dụ tên mục sắp xóa). */
@Composable
fun DialogMessage(text: androidx.compose.ui.text.AnnotatedString, modifier: Modifier = Modifier, centered: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * Ghép chuỗi tài nguyên có một ô %1$s với [arg] in đậm, ví dụ "Sản phẩm %1$s sẽ bị xóa." -> tên sản phẩm in đậm.
 */
@Composable
fun boldArgText(@androidx.annotation.StringRes resId: Int, arg: String): androidx.compose.ui.text.AnnotatedString {
    val marker = "\u0001"
    val template = androidx.compose.ui.res.stringResource(resId, marker)
    val at = template.indexOf(marker)
    return androidx.compose.ui.text.buildAnnotatedString {
        if (at < 0) {
            append(template)
        } else {
            append(template.substring(0, at))
            pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.Unspecified))
            append(arg)
            pop()
            append(template.substring(at + marker.length))
        }
    }
}
