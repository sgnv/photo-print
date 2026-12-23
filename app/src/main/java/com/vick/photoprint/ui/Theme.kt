package com.vick.photoprint.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// One neutral dark workspace, so photo colours are judged against grey. Orange echoes the date stamp.
private val colors = darkColorScheme(
    primary = Color(0xFFFFA24A),
    onPrimary = Color(0xFF3A1D00),
    primaryContainer = Color(0xFF5A3410),
    onPrimaryContainer = Color(0xFFFFDDBF),
    secondary = Color(0xFFC9CBCF),
    onSecondary = Color(0xFF2A2C2F),
    secondaryContainer = Color(0xFF5A3410),
    onSecondaryContainer = Color(0xFFFFDDBF),
    background = Color(0xFF1C1D1F),
    onBackground = Color(0xFFEDEEF0),
    surface = Color(0xFF1C1D1F),
    onSurface = Color(0xFFEDEEF0),
    surfaceVariant = Color(0xFF34363A),
    onSurfaceVariant = Color(0xFFBFC2C7),
    surfaceContainerLowest = Color(0xFF17181A),
    surfaceContainerLow = Color(0xFF232427),
    surfaceContainer = Color(0xFF27292C),
    surfaceContainerHigh = Color(0xFF2E3033),
    surfaceContainerHighest = Color(0xFF383A3E),
    outline = Color(0xFF85898F),
    outlineVariant = Color(0xFF45484D),
)

@Composable
fun PhotoPrintTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)
