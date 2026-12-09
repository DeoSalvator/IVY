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

val FomoBg = Color(0xFF151619)
val FomoCard = Color(0xFF232429)
val FomoCardHi = Color(0xFF2C2D33)
val FomoLine = Color(0xFF393B43)
val FomoMuted = Color(0xFF9A9DA6)
val FomoGreen = Color(0xFF3CCB7F)
val FomoAmber = Color(0xFFFF9F1C)
val FomoBlue = Color(0xFF6EA8FF)
/** Brand yellow from the FoMo\ mockups. */
val FomoYellow = Color(0xFFFFD21F)
val FomoYellowDeep = Color(0xFFF5B400)
val OnYellow = Color(0xFF17181B)

private val DarkColors = darkColorScheme(
    primary = FomoYellow,
    onPrimary = OnYellow,
    secondary = FomoYellow,
    onSecondary = OnYellow,
    background = FomoBg,
    surface = FomoBg,
    surfaceVariant = FomoCard,
    surfaceContainer = FomoCard,
    surfaceContainerHigh = FomoCardHi,
    surfaceContainerLow = FomoCard,
    surfaceContainerLowest = FomoBg,
    surfaceContainerHighest = FomoCardHi,
    onBackground = IvyPaper,
    onSurface = IvyPaper,
    onSurfaceVariant = FomoMuted,
    outline = FomoLine,
    outlineVariant = FomoLine,
    secondaryContainer = Color(0xFF4A3D07),
    onSecondaryContainer = FomoYellow
)

@Composable
fun IvyTheme(
    darkTheme: Boolean = true, // FOMO is a dark, alarm-style app in every system theme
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
