package com.pos.tax.reconciliation.ui.navigation

import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.NavOptionsBuilder

/**
 * Điều hướng chống bấm đúp: chỉ thực hiện khi màn hiện tại đã ở trạng thái RESUMED.
 * Bấm nhanh hai lần, lần đầu đã bắt đầu chuyển cảnh nên màn hiện tại chưa RESUMED và lần hai bị bỏ qua.
 * Nhờ vậy không pop hai lần (làm trắng màn hình vì hết back stack) hoặc push hai lần cùng một màn.
 */
fun NavController.popBackStackSafely(): Boolean {
    if (currentBackStackEntry?.lifecycle?.currentState != Lifecycle.State.RESUMED) return false
    return popBackStack()
}

fun NavController.navigateSafely(route: String) {
    if (currentBackStackEntry?.lifecycle?.currentState != Lifecycle.State.RESUMED) return
    navigate(route)
}

/** Như [navigateSafely] nhưng có tùy chọn điều hướng (popUpTo...). */
fun NavController.navigateSafely(route: String, builder: NavOptionsBuilder.() -> Unit) {
    if (currentBackStackEntry?.lifecycle?.currentState != Lifecycle.State.RESUMED) return
    navigate(route, builder)
}

/**
 * Ghi phiếu xong (hoặc "Xem danh sách phiếu"): về danh sách phiếu thu chi. Nếu danh sách đã nằm ngay dưới thì pop,
 * không thì thay form bằng danh sách. Thông báo "Đã ghi phiếu" đi qua savedStateHandle của mục danh sách.
 */
fun NavController.backToExpenseList(notice: com.pos.tax.reconciliation.ui.feature.cashbook.PostedNotice?) {
    val listRoute = ScreenDestination.ExpenseList.route
    if (previousBackStackEntry?.destination?.route == listRoute) {
        if (notice != null) {
            previousBackStackEntry?.savedStateHandle?.set(
                com.pos.tax.reconciliation.ui.feature.cashbook.KEY_POSTED_NOTICE, notice
            )
        }
        popBackStack()
    } else {
        navigate(listRoute) { popUpTo(ScreenDestination.ExpenseForm.route) { inclusive = true } }
        if (notice != null) {
            runCatching {
                getBackStackEntry(listRoute).savedStateHandle[com.pos.tax.reconciliation.ui.feature.cashbook.KEY_POSTED_NOTICE] = notice
            }
        }
    }
}
