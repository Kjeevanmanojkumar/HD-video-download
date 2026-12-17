package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

private val AppDarkColorScheme = darkColorScheme(
    primary = PrimaryPurple,
    onPrimary = PrimaryText,
    primaryContainer = PurpleTint,
    onPrimaryContainer = SecondaryPurple,
    secondary = SecondaryPurple,
    onSecondary = PrimaryText,
    secondaryContainer = ElevatedPanel,
    onSecondaryContainer = PrimaryText,
    tertiary = InfoBlue,
    onTertiary = PrimaryText,
    background = AppBackground,
    onBackground = PrimaryText,
    surface = PanelBackground,
    onSurface = PrimaryText,
    surfaceVariant = InputBackground,
    onSurfaceVariant = SecondaryText,
    surfaceContainerLowest = SidebarBackground,
    surfaceContainerLow = PanelBackground,
    surfaceContainer = InputBackground,
    surfaceContainerHigh = ElevatedPanel,
    outline = BorderColor,
    outlineVariant = SubtleBorder,
    error = ErrorRed,
    onError = PrimaryText,
    errorContainer = ErrorTint,
    onErrorContainer = ErrorRed,
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

val LocalAnimationsEnabled = staticCompositionLocalOf { true }

@Composable
fun UniversalDownloaderTheme(
    animationsEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalAnimationsEnabled provides animationsEnabled) {
        MaterialTheme(
            colorScheme = AppDarkColorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content,
        )
    }
}
