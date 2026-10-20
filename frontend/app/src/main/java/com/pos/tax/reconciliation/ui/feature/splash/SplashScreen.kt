package com.pos.tax.reconciliation.ui.feature.splash

import com.pos.tax.reconciliation.ui.common.BrandLogoTile
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R

@Composable
fun SplashScreen(
    viewModel: SplashViewModel = hiltViewModel(),
    onNavigateToDashboard: () -> Unit,
    onNavigateToLogin: () -> Unit,
    onNavigateToChangePassword: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                SplashUiEffect.NavigateToDashboard -> onNavigateToDashboard()
                SplashUiEffect.NavigateToLogin -> onNavigateToLogin()
                SplashUiEffect.NavigateToChangePassword -> onNavigateToChangePassword()
            }
        }
    }

    SplashContent()
}

@Composable
private fun SplashContent() {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, animationSpec = tween(600)) }

    val infinite = rememberInfiniteTransition(label = "splash")
    // Hai vòng sóng lan ra từ logo, lệch pha nửa chu kỳ.
    val wave = infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing)),
        label = "wave"
    )
    // Thanh tiến trình không xác định.
    val slide = infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing)),
        label = "slide"
    )

    val accent = MaterialTheme.colorScheme.primaryContainer
    val ring = MaterialTheme.colorScheme.primary

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(accent.copy(alpha = 0.7f), radius = 170.dp.toPx(), center = Offset(size.width, 0f))
                    drawCircle(accent.copy(alpha = 0.6f), radius = 150.dp.toPx(), center = Offset(0f, size.height))
                }
                .padding(paddingValues)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.weight(0.9f))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .alpha(enter.value)
                        .scale(0.95f + 0.05f * enter.value)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.drawBehind {
                            listOf(0f, 0.5f).forEach { offset ->
                                val phase = (wave.value + offset) % 1f
                                drawCircle(
                                    color = ring.copy(alpha = 0.5f * (1f - phase)),
                                    radius = 95.dp.toPx() * (0.6f + 1.2f * phase),
                                    center = center,
                                    style = Stroke(width = 1.5.dp.toPx())
                                )
                            }
                        }
                    ) {
                        BrandLogoTile(size = 128.dp)
                    }

                    Spacer(modifier = Modifier.height(28.dp))

                    Text(
                        text = stringResource(id = R.string.auth_brand_wordmark),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = stringResource(id = R.string.splash_tagline),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.weight(1.1f))

                IndeterminateBar(
                    progress = slide.value,
                    modifier = Modifier.padding(bottom = 48.dp)
                )
            }
        }
    }
}

/** Thanh tiến trình mảnh: một đoạn màu chủ đạo trượt qua nền mờ. */
@Composable
private fun IndeterminateBar(progress: Float, modifier: Modifier = Modifier) {
    val description = stringResource(id = R.string.splash_loading)
    val track = MaterialTheme.colorScheme.outline
    val bar = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .width(112.dp)
            .height(4.dp)
            .clip(CircleShape)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            }
            .drawBehind {
                drawRect(track)
                val barWidth = size.width * 0.44f
                val startX = -barWidth + (size.width + barWidth) * progress
                drawRoundRect(
                    color = bar,
                    topLeft = Offset(startX, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = CornerRadius(size.height / 2f)
                )
            }
    )
}
