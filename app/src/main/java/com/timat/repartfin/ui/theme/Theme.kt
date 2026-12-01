package com.timat.repartfin.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFF2EE),
    onPrimaryContainer = Color(0xFF00201F),
    secondary = Navy,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6E6EF),
    onSecondaryContainer = Navy,
    tertiary = Leaf,
    tertiaryContainer = Color(0xFFDCEFCF),
    background = Color(0xFFF7FAF9),
    surface = Color(0xFFF7FAF9),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F5F4),
    surfaceContainer = Color(0xFFEBF0EF),
    surfaceContainerHigh = Color(0xFFE5EBEA),
)

private val DarkColors = darkColorScheme(
    primary = TealLight,
    onPrimary = Color(0xFF003734),
    primaryContainer = Color(0xFF00504D),
    onPrimaryContainer = Color(0xFFCFF2EE),
    secondary = NavyLight,
    onSecondary = Color(0xFF00344A),
    secondaryContainer = Color(0xFF1E4A60),
    tertiary = LeafLight,
    background = Color(0xFF0F1514),
    surface = Color(0xFF0F1514),
    surfaceContainerLowest = Color(0xFF0A0F0F),
    surfaceContainerLow = Color(0xFF171D1C),
    surfaceContainer = Color(0xFF1B2120),
    surfaceContainerHigh = Color(0xFF252B2A),
)

@Immutable
data class StatusColors(val positive: Color, val warning: Color)

val LocalStatusColors = staticCompositionLocalOf { StatusColors(Positive, Warning) }

@Composable
fun ReportFinTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val status = if (darkTheme) StatusColors(PositiveDark, WarningDark) else StatusColors(Positive, Warning)
    androidx.compose.runtime.CompositionLocalProvider(LocalStatusColors provides status) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = Typography,
            content = content,
        )
    }
}
