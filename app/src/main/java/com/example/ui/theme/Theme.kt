package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val IOSCamColorScheme = darkColorScheme(
    primary = CameraGold,
    onPrimary = StudioBlack,
    secondary = TitaniumWhite,
    onSecondary = StudioBlack,
    tertiary = RecordRed,
    background = StudioBlack,
    onBackground = TitaniumWhite,
    surface = StudioCharcoal,
    onSurface = TitaniumWhite,
    surfaceVariant = StudioElevated,
    onSurfaceVariant = TitaniumGrey,
    outline = GlassBorderSubtle,
    error = RecordRed,
    onError = TitaniumWhite
)

private val IOSCamShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun IOSCamTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = IOSCamColorScheme,
        typography = IOSCamTypography,
        shapes = IOSCamShapes,
        content = content
    )
}
