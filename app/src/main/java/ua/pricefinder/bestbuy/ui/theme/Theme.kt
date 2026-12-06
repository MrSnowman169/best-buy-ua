package ua.pricefinder.bestbuy.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE7FF),
    onPrimaryContainer = Color(0xFF0B2A6B),
    secondary = Color(0xFF0B8A5F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3F5E6),
    onSecondaryContainer = Color(0xFF053D2A),
    tertiary = Color(0xFFB45309),
    tertiaryContainer = Color(0xFFFFE8CC),
    onTertiaryContainer = Color(0xFF5A2A00),
    background = Color(0xFFF6F7FB),
    onBackground = Color(0xFF14171F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14171F),
    surfaceVariant = Color(0xFFECEFF5),
    onSurfaceVariant = Color(0xFF5B6475),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF1F3F8),
    surfaceContainerHigh = Color(0xFFECEFF5),
    surfaceContainerHighest = Color(0xFFE5E9F1),
    outline = Color(0xFFB8C0CF),
    outlineVariant = Color(0xFFDDE2EB),
    error = Color(0xFFD92D20),
    errorContainer = Color(0xFFFFE4E1),
    onErrorContainer = Color(0xFF7A1410),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8AB4FF),
    onPrimary = Color(0xFF0A1F4D),
    primaryContainer = Color(0xFF1C3A78),
    onPrimaryContainer = Color(0xFFDCE7FF),
    secondary = Color(0xFF4ADE9A),
    onSecondary = Color(0xFF00301F),
    secondaryContainer = Color(0xFF0F4A35),
    onSecondaryContainer = Color(0xFFC9F7E2),
    tertiary = Color(0xFFFFB86B),
    tertiaryContainer = Color(0xFF5A3A12),
    onTertiaryContainer = Color(0xFFFFE8CC),
    background = Color(0xFF0F1115),
    onBackground = Color(0xFFE8EBF2),
    surface = Color(0xFF171A21),
    onSurface = Color(0xFFE8EBF2),
    surfaceVariant = Color(0xFF232833),
    onSurfaceVariant = Color(0xFF9AA3B5),
    surfaceContainerLowest = Color(0xFF0C0E12),
    surfaceContainerLow = Color(0xFF171A21),
    surfaceContainer = Color(0xFF1B1F27),
    surfaceContainerHigh = Color(0xFF232833),
    surfaceContainerHighest = Color(0xFF2C3240),
    outline = Color(0xFF4A5263),
    outlineVariant = Color(0xFF2C3240),
    error = Color(0xFFFF7A6E),
    errorContainer = Color(0xFF5C1A15),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun BestBuyTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = AppShapes, content = content)
}
