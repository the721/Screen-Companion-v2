package com.screencompanions.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val HangarColors = lightColorScheme(
    primary = Color(0xFFD62828),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDAD6),
    onPrimaryContainer = Color(0xFF410003),
    secondary = Color(0xFF1D3557),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6E3FF),
    onSecondaryContainer = Color(0xFF061B36),
    tertiary = Color(0xFF2A9D8F),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF5F3EC),
    onBackground = Color(0xFF1B1F26),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1F26),
    surfaceVariant = Color(0xFFEAE6DA),
    onSurfaceVariant = Color(0xFF454A54)
)

private val HangarShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp)
)

@Composable
fun HangarTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = HangarColors,
        shapes = HangarShapes,
        content = content
    )
}
