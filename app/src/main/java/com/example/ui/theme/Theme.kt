package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.core.datastore.ThemeMode

private val PushBridgeDarkColors =
  darkColorScheme(
    primary = CyanBright,
    onPrimary = NavyPrimary,
    primaryContainer = Color(0xFF0A3A5C),
    onPrimaryContainer = Color(0xFFCFEFFF),
    secondary = CyanAccent,
    onSecondary = NavyPrimary,
    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = DarkOnSurface,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceMuted,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    outline = Color(0xFF2B425B),
  )

private val PushBridgeLightColors =
  lightColorScheme(
    primary = NavyPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EFFF),
    onPrimaryContainer = NavyPrimary,
    secondary = CyanAccent,
    onSecondary = Color.White,
    secondaryContainer = SlateSurfaceContainerLight,
    onSecondaryContainer = InkDark,
    background = SlateSurfaceLight,
    onBackground = InkDark,
    surface = CardWhite,
    onSurface = InkDark,
    surfaceVariant = SlateSurfaceContainerLight,
    onSurfaceVariant = InkMuted,
    error = UrgentRed,
    onError = Color.White,
    outline = Color(0xFFCBD5E1),
  )

private val PushBridgeShapes =
  Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
  )

@Composable
fun PushBridgeTheme(
  themeMode: ThemeMode = ThemeMode.SYSTEM,
  content: @Composable () -> Unit,
) {
  val isDark =
    when (themeMode) {
      ThemeMode.SYSTEM -> isSystemInDarkTheme()
      ThemeMode.LIGHT -> false
      ThemeMode.DARK -> true
    }

  MaterialTheme(
    colorScheme = if (isDark) PushBridgeDarkColors else PushBridgeLightColors,
    typography = PushBridgeTypography,
    shapes = PushBridgeShapes,
    content = content,
  )
}
