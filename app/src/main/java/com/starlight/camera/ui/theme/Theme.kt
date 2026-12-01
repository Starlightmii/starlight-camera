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

/**
 * ColorOS 17 "Living Flow" Luminous Soft Glass & Leica Optical Dark Theme Tokens.
 * Credits: Starlight.
 */
object StarlightColors {
    val PureBlack = Color(0xFF05070B)
    val ObsidianSurface = Color(0xFF0B0F17)
    val ElevatedSurface = Color(0xFF141B27)
    val GlassSurface = Color(0x9E141D2A)
    val GlassSurfaceDeep = Color(0xB80A0F18)
    val GlassBorder = Color(0x3DFFFFFF)
    val GlassBorderCyan = Color(0x477CE0FF)
    val GlassHighlight = Color(0x36FFFFFF)

    val LuminousCyan = Color(0xFF7CE0FF)
    val OnLuminousCyan = Color(0xFF051822)
    val Periwinkle = Color(0xFFB8C9F8)
    val OnPeriwinkle = Color(0xFF0D1B38)
    val StarlightCyan = Color(0xFF7CE0FF)
    val OnStarlightCyan = Color(0xFF04202C)

    val LeicaCrimson = Color(0xFFE53935)
    val ChampagneGold = Color(0xFFF5C77A)
    val OnChampagneGold = Color(0xFF211706)

    val TelemetryCpu = Color(0xFF7CE0FF)
    val TelemetryGpu = Color(0xFF6DD58C)
    val TelemetryMem = Color(0xFFF5C77A)
    val TelemetryBat = Color(0xFFE6EDF7)
    val TelemetryFree = Color(0xFF9CB0C4)

    val RecordRed = Color(0xFFE53935)
    val DividerSubtle = Color(0x1EFFFFFF)
    val TextPrimary = Color(0xFFF2F7FC)
    val TextSecondary = Color(0xFF9CB0C4)

    fun glassTop(intensity: Float): Color {
        val a = (0.64f * intensity.coerceIn(0.35f, 1.25f)).coerceIn(0.22f, 0.88f)
        return Color(0x14 / 255f, 0x1D / 255f, 0x2A / 255f, a)
    }

    fun glassBottom(intensity: Float): Color {
        val a = (0.48f * intensity.coerceIn(0.35f, 1.25f)).coerceIn(0.16f, 0.78f)
        return Color(0x0A / 255f, 0x0F / 255f, 0x18 / 255f, a)
    }

    fun glassRimTop(intensity: Float): Color {
        val a = (0.26f * (0.65f + 0.35f * intensity.coerceIn(0.35f, 1.25f))).coerceIn(0.10f, 0.42f)
        return Color(1f, 1f, 1f, a)
    }
}

private val StarlightDarkColorScheme = darkColorScheme(
    primary = StarlightColors.LuminousCyan,
    onPrimary = StarlightColors.OnLuminousCyan,
    primaryContainer = Color(0xFF143140),
    onPrimaryContainer = Color(0xFFCFF4FF),
    secondary = StarlightColors.ChampagneGold,
    onSecondary = StarlightColors.OnChampagneGold,
    secondaryContainer = Color(0xFF332610),
    onSecondaryContainer = Color(0xFFFFE5B4),
    tertiary = StarlightColors.TelemetryGpu,
    onTertiary = Color(0xFF072914),
    background = StarlightColors.ObsidianSurface,
    onBackground = StarlightColors.TextPrimary,
    surface = StarlightColors.ObsidianSurface,
    onSurface = StarlightColors.TextPrimary,
    surfaceVariant = StarlightColors.ElevatedSurface,
    onSurfaceVariant = StarlightColors.TextSecondary,
    outline = Color(0xFF334154),
    outlineVariant = StarlightColors.DividerSubtle,
    error = StarlightColors.LeicaCrimson,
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
        fontSize = 15.5.sp,
        lineHeight = 21.sp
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
        fontSize = 12.5.sp,
        lineHeight = 18.sp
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
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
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
