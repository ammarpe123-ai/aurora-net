package com.auroranet.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auroranet.app.core.model.ThemeMode

// Aurora palette: deep space background with three "aurora" accents.
val AuroraTeal = Color(0xFF4FE3C1)
val AuroraViolet = Color(0xFF8B7BFF)
val AuroraPink = Color(0xFFFF7BC5)
val AuroraBlue = Color(0xFF56A8FF)

val DeepSpace = Color(0xFF05070E)
val DarkSurface = Color(0xFF0C1222)
val DarkSurfaceVariant = Color(0xFF151D31)
val DarkOutline = Color(0xFF2A3550)
val TextPrimaryDark = Color(0xFFE9EEF9)
val TextSecondaryDark = Color(0xFF98A6C0)

val LightBackground = Color(0xFFF3F6FC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFE7EDF8)
val LightOutline = Color(0xFFC7D2E6)
val TextPrimaryLight = Color(0xFF0C1425)
val TextSecondaryLight = Color(0xFF4C5A72)
val LightPrimary = Color(0xFF0B7F6E)
val LightSecondary = Color(0xFF5545CC)

// Semantic status colors are intentionally not the only signal: every state also has a label.
val StatusPositive = Color(0xFF3ED6A8)
val StatusCaution = Color(0xFFF2B33D)
val StatusWarning = Color(0xFFFF6B6B)
val StatusNeutral = Color(0xFF8A99B5)

private val DarkColors = darkColorScheme(
    primary = AuroraTeal,
    onPrimary = Color(0xFF00251E),
    primaryContainer = Color(0xFF0E3B34),
    onPrimaryContainer = AuroraTeal,
    secondary = AuroraViolet,
    onSecondary = Color(0xFF160B3D),
    secondaryContainer = Color(0xFF241C4D),
    onSecondaryContainer = Color(0xFFD7CFFF),
    tertiary = AuroraPink,
    onTertiary = Color(0xFF360A22),
    background = DeepSpace,
    onBackground = TextPrimaryDark,
    surface = DarkSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    outline = DarkOutline,
    error = StatusWarning,
    onError = Color(0xFF2A0505),
)

private val LightColors = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3F4EC),
    onPrimaryContainer = Color(0xFF00302A),
    secondary = LightSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3DFFF),
    onSecondaryContainer = Color(0xFF1A1145),
    tertiary = Color(0xFFB02A6B),
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = LightOutline,
    error = Color(0xFFC2382F),
    onError = Color.White,
)

private val AuroraTypography = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.2.sp),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
    labelSmall = TextStyle(fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.8.sp),
)

private val AuroraShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun AuroraTheme(themeMode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = AuroraTypography,
        shapes = AuroraShapes,
        content = content,
    )
}

@Composable
fun isAuroraDark(): Boolean = MaterialTheme.colorScheme.background == DeepSpace
