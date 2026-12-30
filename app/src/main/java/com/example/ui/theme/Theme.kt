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

private val LightColorScheme = lightColorScheme(
    primary = LibraryInk,
    onPrimary = CreamPaper,
    primaryContainer = SageContainer,
    onPrimaryContainer = LibraryInk,
    secondary = Terracotta,
    onSecondary = Color.White,
    secondaryContainer = TerracottaContainer,
    onSecondaryContainer = OnTerracottaContainer,
    tertiary = SageLeaf,
    onTertiary = Color.White,
    tertiaryContainer = OchreContainer,
    onTertiaryContainer = InkTextPrimary,
    background = CreamPaper,
    onBackground = InkTextPrimary,
    surface = ElevatedPaper,
    onSurface = InkTextPrimary,
    surfaceVariant = SoftParchment,
    onSurfaceVariant = InkTextSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = CreamPaper,
    surfaceContainer = SoftParchment,
    surfaceContainerHigh = WarmSand,
    surfaceContainerHighest = BorderParchment,
    outline = BorderParchment,
    outlineVariant = WarmSand,
    error = DangerCrimson,
    onError = Color.White,
    errorContainer = DangerContainer,
    onErrorContainer = DangerCrimson
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkTealPrimary,
    onPrimary = LibraryInk,
    primaryContainer = LibraryInkLight,
    onPrimaryContainer = DarkTextPrimary,
    secondary = DarkTerracotta,
    onSecondary = Color(0xFF3E1907),
    secondaryContainer = Color(0xFF5A2A15),
    onSecondaryContainer = Color(0xFFFFDBCB),
    tertiary = DarkSage,
    onTertiary = Color(0xFF0E2B1F),
    background = DarkWalnutBg,
    onBackground = DarkTextPrimary,
    surface = DarkWalnutSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkWalnutSurfaceHigh,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = Color(0xFF0C1417),
    surfaceContainerLow = DarkWalnutBg,
    surfaceContainer = DarkWalnutSurface,
    surfaceContainerHigh = DarkWalnutSurfaceHigh,
    surfaceContainerHighest = DarkWalnutBorder,
    outline = DarkWalnutBorder,
    outlineVariant = DarkWalnutSurfaceHigh,
    error = Color(0xFFF97066),
    onError = Color(0xFF55160C),
    errorContainer = Color(0xFF55160C),
    onErrorContainer = Color(0xFFFEE4E2)
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun OkumaDefteriTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = AppShapes,
        content = content
    )
}
