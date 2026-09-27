package com.pos.tax.reconciliation.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

@Composable
fun AppNavGraph(
    navController: NavHostController = rememberNavController()
) {
    NavHost(
        navController = navController,
        startDestination = ScreenDestination.Auth.route
    ) {
        composable(ScreenDestination.Auth.route) {
            PlaceholderScreen("Màn hình Đăng Nhập (Auth)")
        }
        composable(ScreenDestination.Pos.route) {
            PlaceholderScreen("Màn hình Bán Hàng POS")
        }
        composable(ScreenDestination.Warranty.route) {
            PlaceholderScreen("Màn hình Tra Cứu Bảo Hành")
        }
        composable(ScreenDestination.Products.route) {
            PlaceholderScreen("Màn hình Quản Lý Sản Phẩm")
        }
        composable(ScreenDestination.Imports.route) {
            PlaceholderScreen("Màn hình Nhập Kho")
        }
        composable(ScreenDestination.SupplierDebts.route) {
            PlaceholderScreen("Màn hình Sổ Nợ nhà cung cấp")
        }
        composable(ScreenDestination.Reconciliation.route) {
            PlaceholderScreen("Màn hình Đối Soát Ngân Hàng")
        }
        composable(ScreenDestination.Reports.route) {
            PlaceholderScreen("Màn hình Báo Cáo Doanh Thu")
        }
        composable(ScreenDestination.Tax.route) {
            PlaceholderScreen("Màn hình Kê Khai Thuế")
        }
        composable(ScreenDestination.AiChat.route) {
            PlaceholderScreen("Màn hình Trợ Lý Thông Minh AI")
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(text = title)
    }
}
