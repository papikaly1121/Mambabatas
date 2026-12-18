package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val TrpDarkColorScheme = darkColorScheme(
    primary = TrpColors.GreenNeon,
    onPrimary = Color(0xFF001A0B),
    primaryContainer = TrpColors.GreenDeep,
    onPrimaryContainer = TrpColors.GreenGlow,
    secondary = TrpColors.GreenEmerald,
    onSecondary = Color(0xFF001F14),
    secondaryContainer = TrpColors.SurfaceElevated,
    onSecondaryContainer = TrpColors.GreenGlow,
    tertiary = TrpColors.MintAccent,
    onTertiary = Color(0xFF001A14),
    background = TrpColors.Black,
    onBackground = TrpColors.TextPrimary,
    surface = TrpColors.SurfaceDark,
    onSurface = TrpColors.TextPrimary,
    surfaceVariant = TrpColors.SurfaceCard,
    onSurfaceVariant = TrpColors.TextSecondary,
    outline = TrpColors.Border,
    outlineVariant = TrpColors.BorderBright,
    error = TrpColors.ErrorRed,
    onError = Color(0xFF2B0002),
    errorContainer = TrpColors.ErrorDark,
    onErrorContainer = TrpColors.ErrorRed
)

val TrpShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TrpShieldTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TrpDarkColorScheme,
        typography = Typography,
        shapes = TrpShapes,
        content = content
    )
}
