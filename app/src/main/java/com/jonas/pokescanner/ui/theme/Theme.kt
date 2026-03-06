package io.owyr7.pokescanner.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkScheme = darkColorScheme(
    primary = BlueAccent,
    secondary = GoldAccent,
    background = SlateDark,
    surface = SlateMid,
    onPrimary = SlateDark,
    onSecondary = SlateDark
)

private val LightScheme = lightColorScheme(
    primary = BlueAccent,
    secondary = GoldAccent,
    background = SurfaceLight,
    surface = SurfaceLight
)

@Composable
fun PokeScannerTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        typography = AppTypography,
        content = content
    )
}


