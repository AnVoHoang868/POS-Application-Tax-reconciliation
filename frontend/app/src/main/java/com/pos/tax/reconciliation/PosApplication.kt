package com.pos.tax.reconciliation

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.pos.tax.reconciliation.core.security.AppLockManager
import com.pos.tax.reconciliation.domain.repository.CatalogRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import com.pos.tax.reconciliation.domain.repository.StatementFileRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PosApplication : Application() {

    @Inject
    lateinit var appLockManager: AppLockManager

    @Inject
    lateinit var catalogRepository: CatalogRepository

    @Inject
    lateinit var statementFileRepository: StatementFileRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // M10: tiến trình mới không còn luồng nhập sao kê đang mở, nên xóa bản sao tạm còn sót (thiết kế M10 mục 3.5).
        // Chạy đồng bộ (vài tệp nhỏ) và trước khi MainActivity nhận tệp chia sẻ nên không xóa nhầm tệp vừa nhận.
        runBlocking { statementFileRepository.clearAll() }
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
