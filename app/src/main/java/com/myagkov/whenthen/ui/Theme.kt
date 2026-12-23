package com.myagkov.whenthen.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF00658E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC6E7FF),
    onPrimaryContainer = Color(0xFF001E2E),
    secondaryContainer = Color(0xFFCFE6F6),
    onSecondaryContainer = Color(0xFF0B1D29),
    background = Color(0xFFF6FAFE),
    onBackground = Color(0xFF171C1F),
    surface = Color(0xFFF6FAFE),
    onSurface = Color(0xFF171C1F),
    surfaceVariant = Color(0xFFEAEEF2),
    onSurfaceVariant = Color(0xFF41484D),
    surfaceContainerLowest = Color.White,
    outline = Color(0xFF71787E),
    outlineVariant = Color(0xFFDDE3EA),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF83CFFF),
    onPrimary = Color(0xFF00344C),
    primaryContainer = Color(0xFF004C6C),
    onPrimaryContainer = Color(0xFFC6E7FF),
    secondaryContainer = Color(0xFF364954),
    onSecondaryContainer = Color(0xFFD2E5F3),
    background = Color(0xFF0F1417),
    onBackground = Color(0xFFDFE3E7),
    surface = Color(0xFF0F1417),
    onSurface = Color(0xFFDFE3E7),
    surfaceVariant = Color(0xFF262B2E),
    onSurfaceVariant = Color(0xFFC1C7CE),
    surfaceContainerLowest = Color(0xFF1B2023),
    outline = Color(0xFF8B9298),
    outlineVariant = Color(0xFF353A3E),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
