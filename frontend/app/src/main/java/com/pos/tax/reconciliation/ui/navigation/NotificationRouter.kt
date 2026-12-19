package com.pos.tax.reconciliation.ui.navigation

import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.notification.NotificationEvent

/** Nơi một thông báo dẫn tới. */
sealed interface NotificationTarget {
    /** Mở màn có route [route]. */
    data class Open(val route: String) : NotificationTarget

    /** Có đích nhưng người dùng không còn quyền (ví dụ bị rút quyền duyệt sau khi thông báo được gửi). */
    data object NoPermission : NotificationTarget

    /** Không có đích: loại sự kiện chưa biết (máy chủ mới hơn ứng dụng) hoặc thiếu mã thực thể. Ở lại danh sách. */
    data object None : NotificationTarget
}

/**
 * Quyết định màn đích của một thông báo. Hàm thuần (không dùng Android) để kiểm thử từng loại sự kiện.
 * [has] kiểm tra cờ quyền của người dùng hiện tại; máy chủ vẫn kiểm lại khi mở màn đích.
 */
object NotificationRouter {
    fun targetFor(event: NotificationEvent, entityId: String?, has: (String) -> Boolean): NotificationTarget {
        fun open(needed: List<String>, route: String?): NotificationTarget = when {
            route == null -> NotificationTarget.None
            needed.none(has) -> NotificationTarget.NoPermission
            else -> NotificationTarget.Open(route)
        }
        return when (event) {
            NotificationEvent.RETURN_PENDING ->
                open(listOf(Permissions.RETURN_APPROVE), entityId?.let(ScreenDestination.ReturnDetail::createRoute))
            NotificationEvent.RETURN_APPROVED, NotificationEvent.RETURN_REJECTED ->
                open(
                    listOf(Permissions.RETURN_CREATE, Permissions.RETURN_APPROVE),
                    entityId?.let(ScreenDestination.ReturnDetail::createRoute)
                )
            NotificationEvent.STOCK_COUNT_PENDING, NotificationEvent.STOCK_COUNT_APPROVED,
            NotificationEvent.STOCK_COUNT_CANCELLED ->
                open(
                    listOf(Permissions.STOCK_COUNT, Permissions.STOCK_ADJUST_APPROVE),
                    entityId?.let(ScreenDestination.StockCountDetail::createRoute)
                )
            // Mã thực thể là mã lô nhập sao kê, không phải màn riêng: mở màn Đối soát (mặc định hiện mục chưa xử lý).
            NotificationEvent.BANK_TRANSFER_REVIEW ->
                open(listOf(Permissions.RECONCILIATION_MANAGE), ScreenDestination.ReconciliationPage.route)
            // Cảnh báo thuế không gắn một thực thể: mở màn Kê khai thuế.
            NotificationEvent.TAX_NEAR_EXEMPT, NotificationEvent.TAX_EXEMPT_EXCEEDED,
            NotificationEvent.TAX_EINVOICE_DUE_SOON, NotificationEvent.TAX_EINVOICE_OVERDUE,
            NotificationEvent.TAX_REVENUE_BACK_UNDER ->
                open(listOf(Permissions.TAX_VIEW, Permissions.TAX_MANAGE), ScreenDestination.Tax.route)
            NotificationEvent.UNKNOWN -> NotificationTarget.None
        }
    }
}
