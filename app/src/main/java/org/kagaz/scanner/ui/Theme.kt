package org.kagaz.scanner.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val BrandDeep = Color(0xFF0E4D40)
val Brand = Color(0xFF1F8A6E)

private val Light = lightColorScheme(
    primary = Brand, onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEFE4), onPrimaryContainer = Color(0xFF00382C),
    secondary = Color(0xFF2F6FB8), secondaryContainer = Color(0xFFD7E6FA), onSecondaryContainer = Color(0xFF0B2F57),
    tertiary = Color(0xFFC2611F), tertiaryContainer = Color(0xFFFFE0CC), onTertiaryContainer = Color(0xFF4A1E00),
    background = Color(0xFFF6F8F7), surface = Color(0xFFF6F8F7),
    surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFEFF3F1), surfaceVariant = Color(0xFFE2E8E5),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF7FD9BD), onPrimary = Color(0xFF00382C),
    primaryContainer = Color(0xFF115443), onPrimaryContainer = Color(0xFFCDEFE4),
    secondary = Color(0xFFA9C8F0), secondaryContainer = Color(0xFF1C4677), onSecondaryContainer = Color(0xFFD7E6FA),
    tertiary = Color(0xFFFFB68A), tertiaryContainer = Color(0xFF6B2E12), onTertiaryContainer = Color(0xFFFFE0CC),
    background = Color(0xFF0F1513), surface = Color(0xFF0F1513),
    surfaceContainerLow = Color(0xFF171E1B), surfaceContainer = Color(0xFF1B2320), surfaceVariant = Color(0xFF2A3430),
)

@Composable
fun KagazTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        shapes = Shapes(medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp)),
        content = content,
    )
}
