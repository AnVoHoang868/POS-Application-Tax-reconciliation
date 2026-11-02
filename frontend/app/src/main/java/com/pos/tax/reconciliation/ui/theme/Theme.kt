package com.pos.tax.reconciliation.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
val PosTaxLightColorScheme: ColorScheme = lightColorScheme(

    // Primary
    primary = BrandPrimary,
    onPrimary = AppWhite,

    primaryContainer = Color(0xFFD7F2F4),
    onPrimaryContainer = BrandPrimaryDark,

    // Secondary
    secondary = BrandSecondary,
    onSecondary = AppWhite,

    secondaryContainer = Color(0xFFDCECF5),
    onSecondaryContainer = BrandSecondaryDark,

    // Tertiary / Success
    tertiary = SemanticSuccess,
    onTertiary = AppWhite,

    tertiaryContainer = SuccessContainer,
    onTertiaryContainer = Color(0xFF0A5C3D),

    // Error
    error = ErrorAccessibleLight,
    onError = AppWhite,

    errorContainer = ErrorContainer,
    onErrorContainer = Color(0xFF7A1F1B),

    // Background
    background = AppBackground,
    onBackground = AppTextPrimary,

    // Surface
    surface = AppSurface,
    onSurface = AppTextPrimary,

    surfaceVariant = AppSurfaceVariant,
    onSurfaceVariant = AppTextSecondary,
    surfaceTint = BrandPrimary,
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDDE2E8),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF9FAFC),
    surfaceContainer = Color(0xFFF3F5F8),
    surfaceContainerHigh = Color(0xFFEEF1F5),
    surfaceContainerHighest = Color(0xFFE8ECF1),

    // Outline
    outline = AppOutline,
    outlineVariant = AppOutlineVariant,

    // Inverse
    inverseSurface = AppTextPrimary,
    inverseOnSurface = AppWhite,
    inversePrimary = Color(0xFF72CBD1)
)
val PosTaxDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF72CBD1),
    onPrimary = Color(0xFF003C42),
    primaryContainer = Color(0xFF075C66),
    onPrimaryContainer = Color(0xFFD7F2F4),
    secondary = Color(0xFF9CCBEA),
    onSecondary = Color(0xFF0B2F44),
    secondaryContainer = Color(0xFF254B63),
    onSecondaryContainer = Color(0xFFDCECF5),
    tertiary = Color(0xFF4CD6A0),
    onTertiary = Color(0xFF00382A),
    tertiaryContainer = Color(0xFF0A5C3D),
    onTertiaryContainer = Color(0xFFBFF0DB),
    error = Color(0xFFFF8A84),
    onError = Color(0xFF4A0E0B),
    errorContainer = Color(0xFF5C1F1C),
    onErrorContainer = Color(0xFFFFD9D6),
    background = Color(0xFF0F1417),
    onBackground = Color(0xFFE4E9EC),
    surface = Color(0xFF161C20),
    onSurface = Color(0xFFE4E9EC),
    surfaceVariant = Color(0xFF232B30),
    onSurfaceVariant = Color(0xFFA9B4BA),
    surfaceTint = Color(0xFF72CBD1),
    surfaceBright = Color(0xFF2F383E),
    surfaceDim = Color(0xFF0F1417),
    surfaceContainerLowest = Color(0xFF0B1013),
    surfaceContainerLow = Color(0xFF12181B),
    surfaceContainer = Color(0xFF1A2125),
    surfaceContainerHigh = Color(0xFF222A2F),
    surfaceContainerHighest = Color(0xFF2B343A),
    outline = Color(0xFF4A565D),
    outlineVariant = Color(0xFF333D43),
    inverseSurface = Color(0xFFE4E9EC),
    inverseOnSurface = Color(0xFF161C20),
    inversePrimary = Color(0xFF087E8B)
)

@Composable
fun PosTaxTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    val colorScheme = if (darkTheme) PosTaxDarkColorScheme else PosTaxLightColorScheme

     if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window

            // Status bar follows app background
            // Để thanh hệ thống trong suốt: nền của header/menu dưới tự kéo dài xuống dưới thanh điều hướng,
            // không bị một dải màu nền khác chen vào (edge-to-edge).
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }

            val controller = WindowCompat.getInsetsController(window, view)
            // Nền sáng -> biểu tượng hệ thống tối, và ngược lại
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        com.pos.tax.reconciliation.ui.common.LocalReduceMotion provides com.pos.tax.reconciliation.ui.common.rememberReduceMotion()
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PosTaxTypography,
            content = content
        )
    }
}
