package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch

/**
 * Khoảng chừa ở cuối nội dung cuộn của tab con Dashboard (chiều cao thanh menu dưới).
 * Nội dung vẽ tràn xuống dưới thanh menu; phần cuộn cần cộng thêm giá trị này để không bị che.
 */
val LocalContentBottomInset = staticCompositionLocalOf { 0.dp }

/** Snackbar của màn hiện tại; các tab con của Dashboard dùng chung snackbar của Dashboard. */
val LocalAppSnackbar = staticCompositionLocalOf<SnackbarHostState?> { null }

/**
 * Scaffold gốc cho mọi màn hình (UISkill 2.2). So với [Scaffold] thường:
 *  - chạm ra ngoài ô nhập thì ẩn bàn phím;
 *  - nội dung tự đẩy lên khi bàn phím hiện ([imePadding]) nên ô nhập không bị che;
 *  - có sẵn SnackbarHost và cung cấp [LocalAppSnackbar] cho nội dung bên trong.
 *
 * Các tab con của Dashboard KHÔNG bọc Scaffold này (đã nằm trong Scaffold của Dashboard).
 */
@Composable
fun AppScreenScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    // Mặc định là Snackbar chuẩn; M9 truyền AppToastHost.
    snackbarHost: @Composable (SnackbarHostState) -> Unit = { SnackbarHost(hostState = it) },
    containerColor: Color = MaterialTheme.colorScheme.background,
    // Mặc định chừa chỗ cho thanh điều hướng của hệ thống (nút Back/Home) để nút nổi, danh sách không bị che.
    // Màn có thanh nút riêng ở đáy tự xử lý inset thì truyền WindowInsets(0, 0, 0, 0).
    contentWindowInsets: WindowInsets = WindowInsets.navigationBars,
    // true: nội dung (đầu trang teal) được vẽ tràn lên dưới thanh trạng thái; màn tự chừa chỗ bằng statusBarsPadding().
    drawBehindStatusBar: Boolean = false,
    content: @Composable (PaddingValues) -> Unit
) {
    CompositionLocalProvider(LocalAppSnackbar provides snackbarHostState) {
        Scaffold(
            modifier = if (drawBehindStatusBar) {
                modifier.windowInsetsPadding(
                    WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                )
            } else {
                modifier.systemBarsPadding()
            },
            topBar = topBar,
            bottomBar = bottomBar,
            snackbarHost = { snackbarHost(snackbarHostState) },
            floatingActionButton = floatingActionButton,
            containerColor = containerColor,
            contentWindowInsets = contentWindowInsets
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .clearFocusOnTapOutside()
            ) {
                content(padding)
            }
        }
    }
}

/**
 * Trả về hàm hiện thông báo ngắn bằng Snackbar (thay cho Toast, UISkill mục 6).
 * Thông báo mới thay thế thông báo đang hiện thay vì xếp hàng.
 */
@Composable
fun rememberSnackMessage(): (String) -> Unit {
    val host = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    return remember(host) {
        { message: String ->
            if (host != null) {
                scope.launch {
                    host.currentSnackbarData?.dismiss()
                    host.showSnackbar(message)
                }
            }
            Unit
        }
    }
}
