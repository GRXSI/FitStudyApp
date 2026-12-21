package com.fitstudy.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val TealPrimaryLight = Color(0xFF0E6E66)
private val TealOnPrimaryLight = Color(0xFFFFFFFF)
private val TealContainerLight = Color(0xFFCCEBE7)
private val TealOnContainerLight = Color(0xFF00201D)

private val IndigoSecondaryLight = Color(0xFF3E5689)
private val IndigoOnSecondaryLight = Color(0xFFFFFFFF)
private val IndigoContainerLight = Color(0xFFDCE4F8)
private val IndigoOnContainerLight = Color(0xFF102042)

private val AmberTertiaryLight = Color(0xFF9C6500)
private val AmberOnTertiaryLight = Color(0xFFFFFFFF)
private val AmberContainerLight = Color(0xFFFFE5B8)
private val AmberOnContainerLight = Color(0xFF331E00)

private val FitStudyLightColors = lightColorScheme(
    primary = TealPrimaryLight,
    onPrimary = TealOnPrimaryLight,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = TealOnContainerLight,
    secondary = IndigoSecondaryLight,
    onSecondary = IndigoOnSecondaryLight,
    secondaryContainer = IndigoContainerLight,
    onSecondaryContainer = IndigoOnContainerLight,
    tertiary = AmberTertiaryLight,
    onTertiary = AmberOnTertiaryLight,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = AmberOnContainerLight,
    background = Color(0xFFF6F8F7),
    onBackground = Color(0xFF161D1C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF161D1C),
    surfaceVariant = Color(0xFFE3ECEA),
    onSurfaceVariant = Color(0xFF3F4E4B),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF6F7E7B)
)

private val FitStudyDarkColors = darkColorScheme(
    primary = Color(0xFF7FD5CC),
    onPrimary = Color(0xFF003733),
    primaryContainer = Color(0xFF00504A),
    onPrimaryContainer = Color(0xFFCCEBE7),
    secondary = Color(0xFFB3C7F8),
    onSecondary = Color(0xFF1A3160),
    secondaryContainer = Color(0xFF284070),
    onSecondaryContainer = Color(0xFFDCE4F8),
    tertiary = Color(0xFFFFC971),
    onTertiary = Color(0xFF543400),
    tertiaryContainer = Color(0xFF774B00),
    onTertiaryContainer = Color(0xFFFFE5B8),
    background = Color(0xFF0F1514),
    onBackground = Color(0xFFDCE4E2),
    surface = Color(0xFF151C1B),
    onSurface = Color(0xFFDCE4E2),
    surfaceVariant = Color(0xFF26312F),
    onSurfaceVariant = Color(0xFFB5C5C1),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF83938F)
)

private val FitStudyTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold
    ),
    headlineMedium = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleLarge = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun FitStudyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) FitStudyDarkColors else FitStudyLightColors,
        typography = FitStudyTypography,
        content = content
    )
}
