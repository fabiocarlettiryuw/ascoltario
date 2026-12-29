// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.fabiocarlettiryuw.ascoltario.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Ink = Color(0xFF14213A)
val Cobalt = Color(0xFF2743C9)
/** Solo per ciò che si è trovato o si sta seguendo. */
val Marker = Color(0xFFE4F23C)

private val Light = lightColorScheme(
    primary = Cobalt,
    onPrimary = Color.White,
    secondary = Cobalt,
    primaryContainer = Color(0xFFE3E8F8),
    onPrimaryContainer = Cobalt,
    secondaryContainer = Color(0xFFE3E8F8),
    onSecondaryContainer = Cobalt,
    background = Color(0xFFF3F5F9),
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    onSurfaceVariant = Color(0xFF55617A),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    outline = Color(0xFFB9C2D3),
    outlineVariant = Color(0xFFD5DBE6),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB3C1FF),
    onPrimary = Ink,
    secondary = Color(0xFFB3C1FF),
    primaryContainer = Color(0xFF26386B),
    onPrimaryContainer = Color(0xFFD9E0FF),
    secondaryContainer = Color(0xFF26386B),
    onSecondaryContainer = Color(0xFFD9E0FF),
    background = Color(0xFF0C1423),
    onBackground = Color(0xFFE8ECF5),
    surface = Ink,
    onSurface = Color(0xFFE8ECF5),
    onSurfaceVariant = Color(0xFFA9B5CD),
    surfaceContainer = Ink,
    surfaceContainerHigh = Color(0xFF1C2B49),
    outline = Color(0xFF5E6D8E),
    outlineVariant = Color(0xFF2B3A59),
)

/** Carattere con grazie per ciò che si legge, senza grazie per i comandi: entrambi già nel telefono. */
val Reading = TextStyle(fontFamily = FontFamily.Serif, fontSize = 16.sp, lineHeight = 25.sp)

private val Type = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 36.sp
    ),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 25.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
)

@Composable
fun AscoltarioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = Type,
        content = content,
    )
}
