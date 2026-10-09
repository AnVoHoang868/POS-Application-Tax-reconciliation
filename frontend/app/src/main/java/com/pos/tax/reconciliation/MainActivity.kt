package com.pos.tax.reconciliation

import androidx.compose.foundation.isSystemInDarkTheme
import com.pos.tax.reconciliation.ui.theme.ThemeViewModel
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
import dagger.hilt.android.AndroidEntryPoint

/** FragmentActivity (thay cho ComponentActivity) vì BiometricPrompt cần FragmentActivity. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
}
