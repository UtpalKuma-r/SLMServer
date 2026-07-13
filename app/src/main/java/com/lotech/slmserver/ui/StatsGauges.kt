package com.lotech.slmserver.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun CircularGauge(
    value: Float,
    maxValue: Float,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    size: Dp = 120.dp,
    strokeWidth: Dp = 12.dp,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
) {
    val percentage = (value / maxValue).coerceIn(0f, 1f)
    val animatedPercentage by animateFloatAsState(
        targetValue = percentage,
        animationSpec = tween(durationMillis = 500),
        label = "gaugeAnimation"
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            // Draw background track arc (270 degrees arc from 135 to 45)
            drawArc(
                color = secondaryColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
            )

            // Draw progress arc
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.7f),
                        primaryColor,
                        primaryColor.copy(alpha = 0.9f)
                    )
                ),
                startAngle = 135f,
                sweepAngle = 270f * animatedPercentage,
                useCenter = false,
                style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = subtitle,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SegmentedRamBar(
    slmServerMb: Long,
    otherAppsMb: Long,
    freeMb: Long,
    totalMb: Long,
    modifier: Modifier = Modifier,
    slmColor: Color = MaterialTheme.colorScheme.primary,
    otherColor: Color = MaterialTheme.colorScheme.tertiary,
    freeColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
) {
    val total = if (totalMb > 0) totalMb.toFloat() else 1f
    val slmWeight = (slmServerMb.toFloat() / total).coerceIn(0f, 1f)
    val otherWeight = (otherAppsMb.toFloat() / total).coerceIn(0f, 1f)

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        val cornerRadius = androidx.compose.ui.geometry.CornerRadius(height / 2f, height / 2f)

        // Background track (Free RAM)
        drawRoundRect(
            color = freeColor,
            size = size,
            cornerRadius = cornerRadius
        )

        // Draw Other Apps + SLM segment
        val combinedWidth = width * (slmWeight + otherWeight)
        if (combinedWidth > 0) {
            drawRoundRect(
                color = otherColor,
                size = androidx.compose.ui.geometry.Size(combinedWidth, height),
                cornerRadius = cornerRadius
            )
        }

        // Draw SLM segment on top left
        val slmWidth = width * slmWeight
        if (slmWidth > 0) {
            drawRoundRect(
                color = slmColor,
                size = androidx.compose.ui.geometry.Size(slmWidth, height),
                cornerRadius = cornerRadius
            )
        }
    }
}
