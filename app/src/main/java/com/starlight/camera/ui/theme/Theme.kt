package com.starlight.camera.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.starlight.camera.R

val SpaceGroteskFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

val PlusJakartaSansFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val JetBrainsMonoFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.SemiBold)
)

object StarlightColors {
    val PureBlack = Color(0xFF000000)
    val ObsidianSurface = Color(0xFF14161B)
    val ElevatedSurface = Color(0xFF1C2029)
    val GlassSurface = Color(0xA6141926)
    val GlassBorder = Color(0x52C4D6FF)
    val GlassHighlight = Color(0x28FFFFFF)

    val Periwinkle = Color(0xFFB8C9F8)
    val OnPeriwinkle = Color(0xFF0D1B38)
    val StarlightCyan = Color(0xFF93E5F8)
    val OnStarlightCyan = Color(0xFF04202C)

    val TelemetryCpu = Color(0xFF8AB4F8)
    val TelemetryGpu = Color(0xFF6DD58C)
    val TelemetryMem = Color(0xFFF5C451)
    val TelemetryBat = Color(0xFFE6EDF7)
    val TelemetryFree = Color(0xFFA7B5CC)

    val RecordRed = Color(0xFFFF453A)
    val DividerSubtle = Color(0xFF262A34)
    val TextPrimary = Color(0xFFF2F5FA)
    val TextSecondary = Color(0xFF9BA4B5)
}

private val StarlightDarkColorScheme = darkColorScheme(
    primary = StarlightColors.Periwinkle,
    onPrimary = StarlightColors.OnPeriwinkle,
    primaryContainer = Color(0xFF233252),
    onPrimaryContainer = Color(0xFFDAE4FF),
    secondary = StarlightColors.StarlightCyan,
    onSecondary = StarlightColors.OnStarlightCyan,
    secondaryContainer = Color(0xFF143542),
    onSecondaryContainer = Color(0xFFC9F4FF),
    tertiary = StarlightColors.TelemetryGpu,
    onTertiary = Color(0xFF072914),
    background = StarlightColors.ObsidianSurface,
    onBackground = StarlightColors.TextPrimary,
    surface = StarlightColors.ObsidianSurface,
    onSurface = StarlightColors.TextPrimary,
    surfaceVariant = StarlightColors.ElevatedSurface,
    onSurfaceVariant = StarlightColors.TextSecondary,
    outline = Color(0xFF394152),
    outlineVariant = StarlightColors.DividerSubtle,
    error = StarlightColors.RecordRed,
    onError = Color.White
)

private val StarlightTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = SpaceGroteskFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = SpaceGroteskFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = SpaceGroteskFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    labelLarge = TextStyle(
        fontFamily = SpaceGroteskFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.3.sp
    ),
    labelMedium = TextStyle(
        fontFamily = SpaceGroteskFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.3.sp
    )
)

private val StarlightShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp)
)

@Composable
fun StarlightCameraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StarlightDarkColorScheme,
        typography = StarlightTypography,
        shapes = StarlightShapes,
        content = content
    )
}
