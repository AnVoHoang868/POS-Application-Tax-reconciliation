package com.pos.tax.reconciliation

import androidx.compose.foundation.isSystemInDarkTheme
import com.pos.tax.reconciliation.ui.theme.ThemeViewModel
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.ui.feature.lock.AppLockViewModel
import com.pos.tax.reconciliation.ui.feature.lock.LockScreen
import com.pos.tax.reconciliation.ui.navigation.AppNavGraph
import com.pos.tax.reconciliation.ui.theme.PosTaxTheme
import androidx.lifecycle.lifecycleScope
import com.pos.tax.reconciliation.core.share.StatementShareIntents
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ReceiveSharedStatementUseCase
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

/** FragmentActivity (thay cho ComponentActivity) vì BiometricPrompt cần FragmentActivity. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var receiveSharedStatement: ReceiveSharedStatementUseCase

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Chỉ xử lý Intent khi mở mới: tạo lại Activity (thu hồi tiến trình) nhận lại Intent cũ, không sao chép tệp lần hai.
        if (savedInstanceState == null) handleShareIntent(intent)
        setContent {
            val themeViewModel: ThemeViewModel = hiltViewModel()
            val darkMode by themeViewModel.darkMode.collectAsStateWithLifecycle()
            PosTaxTheme(darkTheme = darkMode ?: isSystemInDarkTheme()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val lockViewModel: AppLockViewModel = hiltViewModel()
                    val lock by lockViewModel.lockState.collectAsStateWithLifecycle()
                    val loggedIn by lockViewModel.isLoggedIn.collectAsStateWithLifecycle()

                    Box(Modifier.fillMaxSize()) {
                        AppNavGraph()
                        if (lock.locked && loggedIn) {
                            LockScreen(
                                biometricEnabled = lock.biometricEnabled,
                                failedAttempts = lock.failedAttempts,
                                onVerifyPin = lockViewModel::verifyPin,
                                onBiometricSuccess = lockViewModel::onBiometricSuccess,
                                onLogout = lockViewModel::logout
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    /**
     * Nhận tệp sao kê từ Zalo, email, trình duyệt (SEND/VIEW). Sao chép ngay vào bộ nhớ riêng vì quyền đọc Uri chỉ tồn tại
     * ngắn; việc mở màn nhập sao kê (đăng nhập, khóa, quyền) do AppNavGraph quyết định. Không ghi tên tệp vào log.
     */
    private fun handleShareIntent(intent: Intent?) {
        val sources = StatementShareIntents.extractSources(intent)
        if (sources.isEmpty()) return
        lifecycleScope.launch { receiveSharedStatement(sources) }
    }
}
