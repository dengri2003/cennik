package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = MintPrimaryDark,
    onPrimary = OnMintDark,
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = OnEmeraldContainerDark,
    secondary = CoralSecondaryDark,
    onSecondary = OnCoralDark,
    secondaryContainer = TangerineContainerDark,
    onSecondaryContainer = OnTangerineContainerDark,
    tertiary = SlateContainer,
    onTertiary = OnSlateContainer,
    background = SlateBackgroundDark,
    onBackground = OnDarkText,
    surface = SlateSurfaceDark,
    onSurface = OnDarkText,
    surfaceVariant = SlateSurfaceVariantDark,
    onSurfaceVariant = OnDarkMuted,
    outline = DarkOutline,
    outlineVariant = DarkOutline
)

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = OnEmerald,
    primaryContainer = MintContainer,
    onPrimaryContainer = OnMintContainer,
    secondary = TangerineSecondary,
    onSecondary = OnTangerine,
    secondaryContainer = TangerineContainer,
    onSecondaryContainer = OnTangerineContainer,
    tertiary = SlateTertiary,
    onTertiary = OnSlateTertiary,
    tertiaryContainer = SlateContainer,
    onTertiaryContainer = OnSlateContainer,
    background = AlabasterBackground,
    onBackground = OnAlabaster,
    surface = CrispSurface,
    onSurface = OnAlabaster,
    surfaceVariant = SoftSageSurfaceVariant,
    onSurfaceVariant = OnSurfaceMuted,
    outline = HairlineOutline,
    outlineVariant = HairlineOutline,
    error = ErrorRed,
    errorContainer = ErrorContainerLight
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PriceScannerTheme(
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
