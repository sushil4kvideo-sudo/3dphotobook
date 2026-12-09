package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = SoftGoldAccent,
    onPrimary = EspressoInk,
    primaryContainer = StudioSurfaceElevated,
    onPrimaryContainer = WarmIvory,
    secondary = TerracottaRose,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF4B2B28),
    onSecondaryContainer = WarmIvory,
    tertiary = SageLinen,
    onTertiary = EspressoInk,
    background = StudioCharcoal,
    onBackground = WarmIvory,
    surface = StudioSurface,
    onSurface = WarmIvory,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = Color(0xFFCBBFB5),
    outline = Color(0xFF5D4D44)
)

private val LightColorScheme = lightColorScheme(
    primary = WarmWalnut,
    onPrimary = Color.White,
    primaryContainer = GallerySand,
    onPrimaryContainer = EspressoInk,
    secondary = TerracottaRose,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF9E0DF),
    onSecondaryContainer = Color(0xFF4E1B18),
    tertiary = ChampagneGold,
    onTertiary = EspressoInk,
    background = GalleryCream,
    onBackground = EspressoInk,
    surface = GalleryPaper,
    onSurface = EspressoInk,
    surfaceVariant = GallerySand,
    onSurfaceVariant = MutedSepia,
    outline = Color(0xFFD1C5B8)
)

@Composable
fun MemoryBookTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        content = content
    )
}
