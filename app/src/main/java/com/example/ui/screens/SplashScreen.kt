package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.TrpColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val RotationPalettes = listOf(
    Color(0xFF00E676) to Color(0xFF69F0AE), // Cycle 1: Neon Emerald
    Color(0xFF1DE9B6) to Color(0xFF00E5FF), // Cycle 2: Mint Cyan
    Color(0xFF76FF03) to Color(0xFF00C853), // Cycle 3: Electric Lime
    Color(0xFF00BFA5) to Color(0xFFB9F6CA)  // Cycle 4: Jade Frost
)

@Composable
fun SplashScreen(
    onFinished: () -> Unit
) {
    var cumulativeAngle by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        val totalDurationMs = 2850L
        var startNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (startNanos == 0L) startNanos = frameNanos
                val elapsedMs = (frameNanos - startNanos) / 1_000_000L
                // 390 deg/sec -> ~3 full rotations in 2.85 seconds so every rotation changes color
                cumulativeAngle = elapsedMs * 0.39f
                if (elapsedMs >= totalDurationMs) {
                    onFinished()
                }
            }
            if (cumulativeAngle >= totalDurationMs * 0.39f) break
        }
    }

    val rotationIndex = (cumulativeAngle / 360f).toInt()
    val palettePair = RotationPalettes[rotationIndex % RotationPalettes.size]
    val primaryArcColor by animateColorAsState(
        targetValue = palettePair.first,
        animationSpec = tween(durationMillis = 260),
        label = "splashArcPrimary"
    )
    val secondaryArcColor by animateColorAsState(
        targetValue = palettePair.second,
        animationSpec = tween(durationMillis = 260),
        label = "splashArcSecondary"
    )

    val sweepAngle = 155f + 105f * ((sin(cumulativeAngle * PI / 180.0).toFloat() + 1f) * 0.5f)
    val startAngle = (cumulativeAngle % 360f) - 90f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TrpColors.Black)
            .testTag("splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(24.dp)
        ) {
            Box(
                modifier = Modifier.size(196.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = size.minDimension / 2f - 10.dp.toPx()

                    // Ambient glow matched to current rotation color
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primaryArcColor.copy(alpha = 0.22f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radius * 1.18f
                        ),
                        radius = radius * 1.18f,
                        center = center
                    )

                    // Base track ring
                    drawCircle(
                        color = TrpColors.SurfaceElevated,
                        radius = radius,
                        center = center,
                        style = Stroke(width = 6.dp.toPx())
                    )

                    // Rotating color-changing progress arc
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                primaryArcColor.copy(alpha = 0.12f),
                                primaryArcColor,
                                secondaryArcColor
                            ),
                            center = center
                        ),
                        startAngle = startAngle,
                        sweepAngle = sweepAngle,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                    )

                    // Glowing tip indicator at the leading edge of the progress bar
                    val tipRad = Math.toRadians((startAngle + sweepAngle).toDouble())
                    val tipOffset = Offset(
                        x = center.x + radius * cos(tipRad).toFloat(),
                        y = center.y + radius * sin(tipRad).toFloat()
                    )
                    drawCircle(
                        color = secondaryArcColor,
                        radius = 5.dp.toPx(),
                        center = tipOffset
                    )
                }

                // Centered TRP Shield Logo
                Image(
                    painter = painterResource(id = R.drawable.img_trp_shield_logo_1797565628454),
                    contentDescription = "TRP Shield Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(132.dp)
                        .clip(CircleShape)
                        .border(2.dp, primaryArcColor.copy(alpha = 0.65f), CircleShape)
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = "TRP SHIELD",
                color = TrpColors.TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 3.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(TrpColors.SurfaceCard)
                    .border(1.dp, primaryArcColor.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "LOADING TUNNEL ENGINE · CYCLE ${rotationIndex + 1}",
                    color = primaryArcColor,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
