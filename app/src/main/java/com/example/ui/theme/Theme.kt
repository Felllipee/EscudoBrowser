package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val BabyBlueWhiteColorScheme = lightColorScheme(
    primary = BabyBlueDeep,
    onPrimary = PureWhite,
    primaryContainer = BabyBluePale,
    onPrimaryContainer = Color(0xFF075985),
    secondary = ShieldEmerald,
    onSecondary = PureWhite,
    secondaryContainer = ShieldEmeraldSoft,
    onSecondaryContainer = Color(0xFF065F46),
    tertiary = BabyBluePrimary,
    onTertiary = PureWhite,
    error = ThreatCoral,
    onError = PureWhite,
    background = BabyBlueIce,
    onBackground = SlateInk,
    surface = PureWhite,
    onSurface = SlateInk,
    surfaceVariant = BabyBluePale,
    onSurfaceVariant = SlateInkMuted,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = BabyBlueIce,
    surfaceContainer = BabyBluePale,
    surfaceContainerHigh = BabyBlueSoft,
    outline = SkyOutline,
    outlineVariant = SkyOutlineSoft
)

val EscudoShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp)
)

@Composable
fun EscudoWebTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = BabyBlueWhiteColorScheme,
        typography = EscudoTypography,
        shapes = EscudoShapes,
        content = content
    )
}
