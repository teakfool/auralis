package com.auralis.app.ui.theme

import androidx.compose.material3.ColorScheme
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
import com.auralis.app.model.AppThemeMode

private val SunlitSageScheme = lightColorScheme(
    primary = Color(0xFF1B4D3E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6EFE4),
    onPrimaryContainer = Color(0xFF0A291F),
    secondary = Color(0xFFD96B43),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFE1D4),
    onSecondaryContainer = Color(0xFF471908),
    tertiary = Color(0xFF3E6E7C),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFAF8F3),
    onBackground = Color(0xFF1A221E),
    surface = Color(0xFFFAF8F3),
    onSurface = Color(0xFF1A221E),
    surfaceVariant = Color(0xFFEEECE3),
    onSurfaceVariant = Color(0xFF4B5650),
    outline = Color(0xFFC5C9C1)
)

private val NordicMistScheme = lightColorScheme(
    primary = Color(0xFF0F4C5C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD0EDF5),
    onPrimaryContainer = Color(0xFF052730),
    secondary = Color(0xFFD68C2F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFEBD0),
    onSecondaryContainer = Color(0xFF3F2300),
    tertiary = Color(0xFF4B6B8A),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF3F8FB),
    onBackground = Color(0xFF13222A),
    surface = Color(0xFFF3F8FB),
    onSurface = Color(0xFF13222A),
    surfaceVariant = Color(0xFFE4EEF3),
    onSurfaceVariant = Color(0xFF495B64),
    outline = Color(0xFFBCCBD2)
)

private val EspressoPaperScheme = lightColorScheme(
    primary = Color(0xFF5D3A29),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF0DDD2),
    onPrimaryContainer = Color(0xFF2B160B),
    secondary = Color(0xFFC27834),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFE5CC),
    onSecondaryContainer = Color(0xFF3D2005),
    tertiary = Color(0xFF4D6B53),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF7F0E4),
    onBackground = Color(0xFF241B15),
    surface = Color(0xFFF7F0E4),
    onSurface = Color(0xFF241B15),
    surfaceVariant = Color(0xFFECE2D1),
    onSurfaceVariant = Color(0xFF5A4C41),
    outline = Color(0xFFCCC0AE)
)

private val TwilightIndigoScheme = darkColorScheme(
    primary = Color(0xFF7AD3AE),
    onPrimary = Color(0xFF052E1E),
    primaryContainer = Color(0xFF174535),
    onPrimaryContainer = Color(0xFFCFF7E5),
    secondary = Color(0xFFF4B669),
    onSecondary = Color(0xFF3B2200),
    secondaryContainer = Color(0xFF57370D),
    onSecondaryContainer = Color(0xFFFFE2BE),
    tertiary = Color(0xFF93B8E8),
    onTertiary = Color(0xFF0D2745),
    background = Color(0xFF0E1525),
    onBackground = Color(0xFFECEFF4),
    surface = Color(0xFF141D30),
    onSurface = Color(0xFFECEFF4),
    surfaceVariant = Color(0xFF1E2A42),
    onSurfaceVariant = Color(0xFFB3BFD4),
    outline = Color(0xFF3A4967)
)

val AuralisTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

fun colorSchemeFor(mode: AppThemeMode): ColorScheme = when (mode) {
    AppThemeMode.SUNLIT_SAGE -> SunlitSageScheme
    AppThemeMode.NORDIC_MIST -> NordicMistScheme
    AppThemeMode.ESPRESSO_PAPER -> EspressoPaperScheme
    AppThemeMode.TWILIGHT_INDIGO -> TwilightIndigoScheme
}

@Composable
fun AuralisTheme(
    themeMode: AppThemeMode,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = colorSchemeFor(themeMode),
        typography = AuralisTypography,
        content = content
    )
}
