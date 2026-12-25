package com.pos.tax.reconciliation

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.pos.tax.reconciliation.core.guides.EtaxGuideProvider
import com.pos.tax.reconciliation.core.push.NotificationChannels
import com.pos.tax.reconciliation.core.push.PushTokenRegistrar
import com.pos.tax.reconciliation.core.security.AppLockManager
import com.pos.tax.reconciliation.domain.repository.CatalogRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PosApplication : Application() {

    @Inject
    lateinit var appLockManager: AppLockManager

    @Inject
    lateinit var catalogRepository: CatalogRepository

    @Inject
    lateinit var pushTokenRegistrar: PushTokenRegistrar

    @Inject
    lateinit var etaxGuides: EtaxGuideProvider

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensure(this)
        pushTokenRegistrar.start()
        etaxGuides.start()
        // Ở nền quá 5 phút thì khi quay lại phải mở khóa (BR-SEC-07).
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                appLockManager.onForeground()
                // Mỗi lần trở về nền trước: đồng bộ danh mục nếu đã quá 15 phút (lỗi mạng thì im lặng giữ bộ đệm).
                appScope.launch { catalogRepository.sync() }
            }
            override fun onStop(owner: LifecycleOwner) = appLockManager.onBackground()
        })
    }
}
