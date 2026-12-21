package com.fitstudy.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class FitStudyAccents(
    val training: Color,
    val nutrition: Color,
    val water: Color,
    val sleep: Color,
    val study: Color,
    val cardBorder: Color,
    val cardElevated: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val mutedText: Color
)

private val LightAccents = FitStudyAccents(
    training = Color(0xFF059669),     // Emerald 600
    nutrition = Color(0xFFEA580C),    // Orange 600
    water = Color(0xFF0284C7),        // Sky 600
    sleep = Color(0xFF4F46E5),        // Indigo 600
    study = Color(0xFF6366F1),        // Electric Indigo
    cardBorder = Color(0xFFE2E8F0),
    cardElevated = Color(0xFFFFFFFF),
    heroStart = Color(0xFF0F2B28),
    heroEnd = Color(0xFF153E39),
    mutedText = Color(0xFF64748B)
)

private val DarkAccents = FitStudyAccents(
    training = Color(0xFF34D399),     // Emerald 400
    nutrition = Color(0xFFFB923C),    // Orange 400
    water = Color(0xFF38BDF8),        // Sky 400
    sleep = Color(0xFF818CF8),        // Indigo 400
    study = Color(0xFFA5B4FC),        // Soft Electric Indigo
    cardBorder = Color(0xFF24303D),
    cardElevated = Color(0xFF141B22),
    heroStart = Color(0xFF0E2925),
    heroEnd = Color(0xFF162436),
    mutedText = Color(0xFF94A3B8)
)

val LocalFitStudyAccents = staticCompositionLocalOf { LightAccents }

val MaterialTheme.fitStudyAccents: FitStudyAccents
    @Composable
    get() = LocalFitStudyAccents.current

private val FitStudyLightColors = lightColorScheme(
    primary = Color(0xFF059669),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = Color(0xFF4F46E5),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE0E7FF),
    onSecondaryContainer = Color(0xFF1E1B4B),
    tertiary = Color(0xFFEA580C),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFEDD5),
    onTertiaryContainer = Color(0xFF7C2D12),
    background = Color(0xFFF4F6F9),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE9EEF5),
    onSurfaceVariant = Color(0xFF475569),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    outline = Color(0xFFCBD5E1)
)

private val FitStudyDarkColors = darkColorScheme(
    primary = Color(0xFF34D399),
    onPrimary = Color(0xFF003828),
    primaryContainer = Color(0xFF064E3B),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = Color(0xFF818CF8),
    onSecondary = Color(0xFF1E1B4B),
    secondaryContainer = Color(0xFF2B2D5C),
    onSecondaryContainer = Color(0xFFE0E7FF),
    tertiary = Color(0xFFFB923C),
    onTertiary = Color(0xFF431407),
    tertiaryContainer = Color(0xFF5A250C),
    onTertiaryContainer = Color(0xFFFFEDD5),
    background = Color(0xFF0B1014),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF141B22),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1D2731),
    onSurfaceVariant = Color(0xFF94A3B8),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
    outline = Color(0xFF334155)
)

private val FitStudyShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val FitStudyTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 32.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.5).sp
    ),
    headlineLarge = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp
    ),
    headlineMedium = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelMedium = TextStyle(
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun FitStudyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val accents = if (darkTheme) DarkAccents else LightAccents
    CompositionLocalProvider(LocalFitStudyAccents provides accents) {
        MaterialTheme(
            colorScheme = if (darkTheme) FitStudyDarkColors else FitStudyLightColors,
            typography = FitStudyTypography,
            shapes = FitStudyShapes,
            content = content
        )
    }
}
