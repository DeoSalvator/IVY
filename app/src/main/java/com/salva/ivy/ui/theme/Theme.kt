package com.salva.ivy.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// IVY's accent is a single, unmistakable "work red" — used ONLY for the WORK
// alert state, so it stays meaningful instead of decorative.
val IvyWorkRed = Color(0xFFE0263B)
val IvyInk = Color(0xFF14151A)
val IvyPaper = Color(0xFFF7F7F5)

private val LightColors = lightColorScheme(
    primary = IvyInk,
    onPrimary = IvyPaper,
    secondary = IvyWorkRed,
    onSecondary = Color.White,
    background = IvyPaper,
    surface = IvyPaper,
    onBackground = IvyInk,
    onSurface = IvyInk
)

private val DarkColors = darkColorScheme(
    primary = IvyPaper,
    onPrimary = IvyInk,
    secondary = IvyWorkRed,
    onSecondary = Color.White,
    background = IvyInk,
    surface = IvyInk,
    onBackground = IvyPaper,
    onSurface = IvyPaper
)

@Composable
fun IvyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false, // off by default: IVY's identity is the fixed work-red, not wallpaper-derived color
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colorScheme, typography = IvyTypography, content = content)
}
