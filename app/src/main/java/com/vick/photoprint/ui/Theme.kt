package com.vick.photoprint.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** One bright colour per area of the app. [strong] is readable as text on white, and under white text. */
enum class Accent(val strong: Color, val pale: Color, val onPale: Color) {
    Blue(Color(0xFF1A73E8), Color(0xFFE8F0FE), Color(0xFF174EA6)),
    Green(Color(0xFF188038), Color(0xFFE6F4EA), Color(0xFF0D652D)),
    Amber(Color(0xFFB06000), Color(0xFFFEF7E0), Color(0xFF8A4B00)),
    Red(Color(0xFFD93025), Color(0xFFFCE8E6), Color(0xFFA50E0E)),
}

// White bars and panels around a neutral grey workspace, so photo colours are judged against grey.
private val colors = lightColorScheme(
    primary = Accent.Blue.strong,
    onPrimary = Color.White,
    primaryContainer = Accent.Blue.pale,
    onPrimaryContainer = Accent.Blue.onPale,
    secondary = Accent.Blue.strong,
    onSecondary = Color.White,
    secondaryContainer = Accent.Blue.pale,
    onSecondaryContainer = Accent.Blue.onPale,
    tertiary = Accent.Green.strong,
    onTertiary = Color.White,
    tertiaryContainer = Accent.Green.pale,
    onTertiaryContainer = Accent.Green.onPale,
    error = Accent.Red.strong,
    onError = Color.White,
    errorContainer = Accent.Red.pale,
    onErrorContainer = Accent.Red.onPale,
    background = Color(0xFFF1F3F4),
    onBackground = Color(0xFF202124),
    surface = Color.White,
    onSurface = Color(0xFF202124),
    surfaceVariant = Color(0xFFF1F3F4),
    onSurfaceVariant = Color(0xFF5F6368),
    surfaceTint = Accent.Blue.strong,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFDADCE0),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE8EAED),
    outline = Color(0xFF80868B),
    outlineVariant = Color(0xFFDADCE0),
)

@Composable
fun PhotoPrintTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)

/** Recolours every control inside [content] with [accent]. */
@Composable
fun AccentTheme(accent: Accent, content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = MaterialTheme.colorScheme.copy(
        primary = accent.strong,
        primaryContainer = accent.pale,
        onPrimaryContainer = accent.onPale,
        secondary = accent.strong,
        secondaryContainer = accent.pale,
        onSecondaryContainer = accent.onPale,
    ),
    content = content,
)
