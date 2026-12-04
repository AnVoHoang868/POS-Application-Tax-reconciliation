package com.pos.tax.reconciliation.domain.usecase.auth

import com.pos.tax.reconciliation.core.push.PushTokenRegistrar
import com.pos.tax.reconciliation.domain.repository.AuthRepository
import com.pos.tax.reconciliation.domain.repository.NotificationRepository
import javax.inject.Inject

class LogoutUseCase @Inject constructor(
    private val repository: AuthRepository,
    private val pushTokenRegistrar: PushTokenRegistrar,
    private val notificationRepository: NotificationRepository
) {
    suspend operator fun invoke() {
        // Hủy token FCM khi còn phiên: máy dùng chung không được nhận thông báo của tài khoản vừa đăng xuất.
        pushTokenRegistrar.unregister()
        repository.logout()
        notificationRepository.clear()  // máy dùng chung: không hiện số chưa đọc của tài khoản trước
    }
}
