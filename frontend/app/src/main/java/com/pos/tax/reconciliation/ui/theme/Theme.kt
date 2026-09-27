package com.pos.tax.reconciliation.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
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
    error = SemanticError,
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

    // Outline
    outline = AppOutline,
    outlineVariant = AppOutlineVariant,

    // Inverse
    inverseSurface = AppTextPrimary,
    inverseOnSurface = AppWhite,
    inversePrimary = Color(0xFF72CBD1)
)
@Composable
fun PosTaxTheme(
//    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    val colorScheme = PosTaxLightColorScheme

     if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window

            // Status bar follows app background
            window.statusBarColor = colorScheme.background.toArgb()
            window.navigationBarColor = colorScheme.background.toArgb()

//            val controller =
//                WindowCompat.getInsetsController(window, view)
//
//            // Light theme -> dark system icons
//            controller.isAppearanceLightStatusBars = !darkTheme
//            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PosTaxTypography,
        content = content
    )
}