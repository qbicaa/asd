package com.polaraicoach.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Pc {
    val Bg = Color(0xFF07090C)
    val Surface = Color(0xFF0F1318)
    val Surface2 = Color(0xFF161B22)
    val Outline = Color(0xFF232A33)
    val Blue = Color(0xFF3B82F6)
    val Cyan = Color(0xFF22D3EE)
    val Teal = Color(0xFF14B8A6)
    val Text = Color(0xFFE6EDF3)
    val Muted = Color(0xFF8B949E)
    val Positive = Color(0xFF34D399)
    val Attention = Color(0xFFF59E0B)
    val Negative = Color(0xFFF87171)
    val Deep = Color(0xFF1D4ED8)
    val Rem = Color(0xFF22D3EE)
    val Light = Color(0xFF60A5FA)
    val Wake = Color(0xFFF59E0B)
}

private val scheme = darkColorScheme(
    primary = Pc.Cyan,
    onPrimary = Color(0xFF00151A),
    secondary = Pc.Blue,
    onSecondary = Color.White,
    tertiary = Pc.Teal,
    background = Pc.Bg,
    onBackground = Pc.Text,
    surface = Pc.Surface,
    onSurface = Pc.Text,
    surfaceVariant = Pc.Surface2,
    onSurfaceVariant = Pc.Muted,
    surfaceContainer = Pc.Surface,
    surfaceContainerHigh = Pc.Surface2,
    outline = Pc.Outline,
    outlineVariant = Pc.Outline,
    error = Pc.Negative,
)

private val base = Typography()
private val typography = Typography(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontFamily = FontFamily.Default, fontSize = 11.sp, letterSpacing = 0.8.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun PolarCoachTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
