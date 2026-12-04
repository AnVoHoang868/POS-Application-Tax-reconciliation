package com.pos.tax.reconciliation

import androidx.compose.foundation.isSystemInDarkTheme
import com.pos.tax.reconciliation.ui.theme.ThemeViewModel
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
import com.pos.tax.reconciliation.core.push.DeepLink
import com.pos.tax.reconciliation.core.push.PendingDeepLinkStore
import com.pos.tax.reconciliation.ui.feature.lock.AppLockViewModel
import com.pos.tax.reconciliation.ui.feature.lock.LockScreen
import com.pos.tax.reconciliation.ui.navigation.AppNavGraph
import com.pos.tax.reconciliation.ui.theme.PosTaxTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** FragmentActivity (thay cho ComponentActivity) vì BiometricPrompt cần FragmentActivity. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var deepLinkStore: PendingDeepLinkStore

    /** Android 13+: xin quyền hiện thông báo; từ chối thì thông báo vẫn xem được trong ứng dụng. */
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Chỉ khi mở mới: tạo lại do xoay màn hình vẫn mang Intent cũ, không được mở lại màn đích.
        if (savedInstanceState == null) handleNotificationIntent(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        enableEdgeToEdge()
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

    /** Ứng dụng đang mở (singleTop) mà bấm thông báo đẩy: nhận Intent mới. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    /** Đưa dữ liệu của thông báo đẩy (loại sự kiện, mã thực thể) vào kho chờ; đồ thị điều hướng sẽ mở màn đích. */
    private fun handleNotificationIntent(intent: Intent?) {
        val extras = intent?.extras ?: return
        val keys = listOf(DeepLink.EXTRA_EVENT, DeepLink.EXTRA_ENTITY_ID, DeepLink.EXTRA_NOTIFICATION_ID)
        val link = DeepLink.fromExtras(keys.associateWith { extras.getString(it) }) ?: return
        deepLinkStore.post(link)
        // Xóa để Intent này không bị xử lý lại khi Activity được khôi phục.
        keys.forEach { intent.removeExtra(it) }
    }
}
