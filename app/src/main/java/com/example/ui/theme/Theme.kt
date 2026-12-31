package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MedTraceColorScheme =
  lightColorScheme(
    primary = MedRed,
    onPrimary = MedSurface,
    primaryContainer = MedRedSoft,
    onPrimaryContainer = MedRed,
    secondary = MedBlue,
    onSecondary = MedSurface,
    secondaryContainer = MedBlueSoft,
    onSecondaryContainer = MedBlue,
    tertiary = MedGreen,
    onTertiary = MedSurface,
    tertiaryContainer = MedGreenSoft,
    onTertiaryContainer = MedGreenDark,
    background = MedBg,
    onBackground = MedTextPrimary,
    surface = MedSurface,
    onSurface = MedTextPrimary,
    surfaceVariant = MedSurfaceMuted,
    onSurfaceVariant = MedTextSecondary,
    outline = MedOutline,
    outlineVariant = MedDivider,
    error = MedRed,
    errorContainer = MedRedSoftStrong,
    onError = MedSurface,
    onErrorContainer = MedRedText,
  )

val MedTraceShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
  )

@Composable
fun MedTraceTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = MedTraceColorScheme,
    typography = Typography,
    shapes = MedTraceShapes,
    content = content,
  )
}
