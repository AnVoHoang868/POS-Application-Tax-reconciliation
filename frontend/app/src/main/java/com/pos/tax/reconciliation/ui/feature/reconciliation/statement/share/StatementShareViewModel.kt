package com.pos.tax.reconciliation.ui.feature.reconciliation.statement.share

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.security.AppLockManager
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.domain.usecase.reconciliation.DiscardPendingStatementShareUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ObservePendingStatementShareUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Việc cần làm với tệp sao kê nhận từ ứng dụng khác (thiết kế M10 mục 3.4). */
enum class ShareDecision {
    /** Không có tệp chờ. */
    NONE,

    /** Có tệp nhưng chưa đăng nhập, đang khóa hoặc chưa nạp quyền: giữ tạm, không đọc nội dung. */
    WAIT,

    /** Đủ điều kiện: mở màn nhập sao kê với tệp đã chọn sẵn. */
    OPEN_IMPORT,

    /** Người dùng không có reconciliation.manage: xóa bản sao ngay, không gọi API. */
    DISCARD_NO_PERMISSION
}

/** Quy tắc chọn việc cho tệp chia sẻ. Thuần Kotlin để kiểm thử. */
object ShareRouting {
    fun decide(
        hasPending: Boolean,
        loggedIn: Boolean,
        lockLoaded: Boolean,
        locked: Boolean,
        permissionsLoaded: Boolean,
        canUse: Boolean
    ): ShareDecision = when {
        !hasPending -> ShareDecision.NONE
        !loggedIn || !lockLoaded || locked || !permissionsLoaded -> ShareDecision.WAIT
        canUse -> ShareDecision.OPEN_IMPORT
        else -> ShareDecision.DISCARD_NO_PERMISSION
    }
}

/**
 * Theo dõi hộp chờ tệp chia sẻ ở phạm vi Activity để NavGraph quyết định mở màn nhập sao kê, chờ hoặc hủy.
 * Tệp đã được sao chép vào bộ nhớ riêng ngay khi nhận; ở đây không đọc nội dung tệp.
 */
@HiltViewModel
class StatementShareViewModel @Inject constructor(
    observePending: ObservePendingStatementShareUseCase,
    private val discardPending: DiscardPendingStatementShareUseCase,
    permissionChecker: PermissionChecker,
    tokenManager: TokenManager,
    appLockManager: AppLockManager
) : ViewModel() {

    val decision: StateFlow<ShareDecision> = combine(
        observePending().map { it != null },
        tokenManager.accessTokenFlow.map { it != null },
        appLockManager.state,
        permissionChecker.loaded,
        permissionChecker.permissions
    ) { hasPending, loggedIn, lock, loaded, perms ->
        ShareRouting.decide(
            hasPending = hasPending,
            loggedIn = loggedIn,
            lockLoaded = lock.loaded,
            locked = lock.locked,
            permissionsLoaded = loaded,
            canUse = Permissions.RECONCILIATION_MANAGE in perms
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ShareDecision.NONE)

    /** Hủy tệp chờ và xóa bản sao (người dùng không có quyền). */
    fun discard() = discardPending()
}
