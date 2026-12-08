package com.example.kyfein_frontend.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object KyfeinColors {
    val Primary = Color(0xFF1B4332)         // Deep Forest Green
    val PrimaryDark = Color(0xFF0F241A)     // Dark Greenish Black
    val PrimarySelected = Color(0xFF14532D)
    val Secondary = Color(0xFFD4A373)       // Warm Wood / Gold
    val Accent = Color(0xFFDDA15E)          // Light Wood Gold
    val ShiftBrown = Color(0xFF5C3D2E)
    val Background = Color(0xFFF6F8F6)      // Soft Neutral Sage
    val Surface = Color(0xFFFFFFFF)
    val SurfaceTint = Color(0xFFF8FAF9)
    val InputFill = Color(0xFFFAFBF9)
    val LoginRightBg = Color(0xFFE9F5E6)
    val ReceiptPaper = Color(0xFFFCFBF8)
    val Border = Color(0xFFE5EBE7)
    val Divider = Color(0xFFF0F2F0)
    val TextPrimary = Color(0xFF2D312E)
    val TextDark = Color(0xFF1A1D1B)
    val TextMuted = Color(0xFF7A7A7A)

    // Semantic Status Colors
    val Success = Color(0xFF10B981)
    val SuccessDark = Color(0xFF059669)
    val SuccessBadgeBg = Color(0xFFDCFCE7)
    val SuccessBadgeText = Color(0xFF166534)

    val Warning = Color(0xFFF59E0B)
    val WarningDark = Color(0xFFD97706)
    val WarningDeep = Color(0xFFB45309)
    val WarningBg = Color(0xFFFFFBEB)
    val WarningBorder = Color(0xFFFDE68A)
    val WarningBadgeBg = Color(0xFFFEF3C7)
    val WarningBadgeText = Color(0xFF92400E)

    val Error = Color(0xFFEF4444)
    val ErrorDark = Color(0xFFDC2626)
    val ErrorBadgeBg = Color(0xFFFEE2E2)
    val ErrorBadgeText = Color(0xFF991B1B)
    val ErrorBorder = Color(0xFFFECACA)

    val Info = Color(0xFF6366F1)
    val InfoBlue = Color(0xFF2563EB)
    val InfoBadgeBg = Color(0xFFDBEAFE)
    val InfoBadgeText = Color(0xFF1E40AF)

    val OrangeBadgeBg = Color(0xFFFFEDD5)
    val OrangeBadgeText = Color(0xFFC2410C)
}

private val KyfeinLightColorScheme = lightColorScheme(
    primary = KyfeinColors.Primary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8F3DC),
    onPrimaryContainer = KyfeinColors.PrimaryDark,
    secondary = KyfeinColors.Secondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF5E6D3),
    onSecondaryContainer = KyfeinColors.ShiftBrown,
    tertiary = KyfeinColors.Accent,
    onTertiary = Color.White,
    background = KyfeinColors.Background,
    onBackground = KyfeinColors.TextPrimary,
    surface = KyfeinColors.Surface,
    onSurface = KyfeinColors.TextPrimary,
    surfaceVariant = KyfeinColors.SurfaceTint,
    onSurfaceVariant = KyfeinColors.TextMuted,
    outline = KyfeinColors.Border,
    outlineVariant = KyfeinColors.Divider,
    error = KyfeinColors.Error,
    onError = Color.White,
    errorContainer = KyfeinColors.ErrorBadgeBg,
    onErrorContainer = KyfeinColors.ErrorBadgeText
)

val KyfeinTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 36.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        color = KyfeinColors.TextMuted
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp
    )
)

val KyfeinShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun KyfeinTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KyfeinLightColorScheme,
        typography = KyfeinTypography,
        shapes = KyfeinShapes,
        content = content
    )
}
