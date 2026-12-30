package com.example.salleuxtracker.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import com.example.salleuxtracker.R

@Composable
@ReadOnlyComposable
private fun colors() = darkColorScheme(
    primary = Accent,
    onPrimary = OnAccent,
    primaryContainer = PrimaryDeep,
    onPrimaryContainer = colorResource(R.color.on_primary_deep),
    secondary = Accent,
    secondaryContainer = PrimaryDeep,
    onSecondaryContainer = colorResource(R.color.on_primary_deep),
    tertiary = Accent,
    background = Background,
    onBackground = colorResource(R.color.text),
    surface = Background,
    onSurface = colorResource(R.color.text),
    onSurfaceVariant = colorResource(R.color.text_muted),
    surfaceVariant = FieldColor,
    surfaceContainerLowest = Background,
    surfaceContainerLow = CardColor,
    surfaceContainer = CardColor,
    surfaceContainerHigh = colorResource(R.color.card_high),
    surfaceContainerHighest = FieldColor,
    outline = colorResource(R.color.outline),
    outlineVariant = colorResource(R.color.outline_soft),
    error = colorResource(R.color.error),
)

private val RoundShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Mode sombre uniquement. */
@Composable
fun SalleuxTrackerTheme(content: @Composable () -> Unit) {
    val assets = LocalContext.current.applicationContext.assets
    MaterialTheme(colorScheme = colors(), shapes = RoundShapes, typography = remember(assets) { typography(assets) }, content = content)
}
