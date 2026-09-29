package com.pos.tax.reconciliation.ui.feature.auth.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.theme.SemanticInfo
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AuthBusinessFlowCanvas(
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val successColor = SemanticSuccess
    val infoColor = SemanticInfo
    val containerBg = MaterialTheme.colorScheme.surface

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val progress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5500, easing = LinearEasing)
        ),
        label = "flowProgress"
    )

    Box(
        modifier = modifier
            .width(280.dp)
            .height(168.dp),
        contentAlignment = Alignment.Center
    ) {
        // Jetpack Compose Canvas: Curved Loop Path & Traveling Kinetic Pulse Dot
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val rx = size.width * 0.38f
            val ry = size.height * 0.38f

            // 1. Draw Connecting Radial Ray Lines from outer nodes to center (140, 84)
            drawLine(
                color = primaryColor.copy(alpha = 0.25f),
                start = Offset(cx - rx, cy),
                end = Offset(cx, cy),
                strokeWidth = 2.5f
            )
            drawLine(
                color = secondaryColor.copy(alpha = 0.25f),
                start = Offset(cx, cy - ry),
                end = Offset(cx, cy),
                strokeWidth = 2.5f
            )
            drawLine(
                color = successColor.copy(alpha = 0.3f),
                start = Offset(cx + rx, cy),
                end = Offset(cx, cy),
                strokeWidth = 2.5f
            )
            drawLine(
                color = infoColor.copy(alpha = 0.25f),
                start = Offset(cx, cy + ry),
                end = Offset(cx, cy),
                strokeWidth = 2.5f
            )

            // 2. Draw Elliptical Loop Track with Dashed Effect
            drawOval(
                color = primaryColor.copy(alpha = 0.35f),
                topLeft = Offset(cx - rx, cy - ry),
                size = Size(rx * 2f, ry * 2f),
                style = Stroke(
                    width = 2.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                )
            )

            // 3. Calculate traveling dot along ellipse
            val angle = (progress * 2f * PI).toFloat()
            val dotX = cx + rx * cos(angle)
            val dotY = cy + ry * sin(angle)

            // Outer Glow Aura
            drawCircle(
                color = primaryColor.copy(alpha = 0.35f),
                radius = 12f,
                center = Offset(dotX, dotY)
            )
            // Inner Pulsing Dot
            drawCircle(
                color = primaryColor,
                radius = 6f,
                center = Offset(dotX, dotY)
            )
            drawCircle(
                color = Color.White,
                radius = 3f,
                center = Offset(dotX, dotY)
            )
        }

        // Center Master Ledger Node (MenuBook Icon)
        Box(
            modifier = Modifier
                .size(56.dp)
                .shadow(4.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(containerBg)
                .padding(3.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(13.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        // Top Node: Invoice / Hóa đơn
        Box(
            modifier = Modifier
                .offset(y = (-58).dp)
                .size(36.dp)
                .shadow(2.dp, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .background(containerBg),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        // Left Node: Storefront / Cửa hàng
        Box(
            modifier = Modifier
                .offset(x = (-106).dp)
                .size(36.dp)
                .shadow(2.dp, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .background(containerBg),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Storefront,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        // Right Node: Payment & VietQR (Green Accent)
        Box(
            modifier = Modifier
                .offset(x = 106.dp)
                .size(36.dp)
                .shadow(2.dp, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .background(containerBg),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SemanticSuccess.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = null,
                    tint = SemanticSuccess,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        // Bottom Node: Insights / Đối soát (Blue Accent)
        Box(
            modifier = Modifier
                .offset(y = 58.dp)
                .size(36.dp)
                .shadow(2.dp, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .background(containerBg),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SemanticInfo.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Insights,
                    contentDescription = null,
                    tint = SemanticInfo,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}
