package com.example.salleuxtracker.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Colors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF00301A),
    primaryContainer = ForestDeep,
    onPrimaryContainer = Color(0xFFD3F5E1),
    secondary = Accent,
    secondaryContainer = ForestDeep,
    onSecondaryContainer = Color(0xFFD3F5E1),
    tertiary = Accent,
    background = Background,
    onBackground = Color(0xFFF1F4F6),
    surface = Background,
    onSurface = Color(0xFFF1F4F6),
    onSurfaceVariant = Muted,
    surfaceVariant = FieldColor,
    surfaceContainerLowest = Background,
    surfaceContainerLow = CardColor,
    surfaceContainer = CardColor,
    surfaceContainerHigh = Color(0xFF1C2129),
    surfaceContainerHighest = FieldColor,
    outline = Color(0xFF4A5460),
    outlineVariant = Color(0xFF29303A),
    error = Color(0xFFFF8A80),
)

private val RoundShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Mode sombre uniquement. */
@Composable
fun SalleuxTrackerTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = Colors, shapes = RoundShapes, typography = Typography, content = content)
