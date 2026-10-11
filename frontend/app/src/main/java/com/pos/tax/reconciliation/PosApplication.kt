package com.pos.tax.reconciliation

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.pos.tax.reconciliation.core.security.AppLockManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PosApplication : Application() {

    @Inject
    lateinit var appLockManager: AppLockManager

    override fun onCreate() {
        super.onCreate()
        // Ở nền quá 5 phút thì khi quay lại phải mở khóa (BR-SEC-07).
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = appLockManager.onForeground()
            override fun onStop(owner: LifecycleOwner) = appLockManager.onBackground()
        })
    }
}
