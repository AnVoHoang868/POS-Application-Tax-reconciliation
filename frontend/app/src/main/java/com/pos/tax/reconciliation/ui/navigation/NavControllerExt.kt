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
