package com.starlight.camera.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.starlight.camera.R
import com.starlight.camera.data.AccentStyle
import com.starlight.camera.data.CameraThemeStyle

val Lg1055FontFamily = FontFamily(Font(R.font.lg1055_light, FontWeight.Normal))
val SpaceGroteskFontFamily = FontFamily(Font(R.font.space_grotesk, FontWeight.Medium))
val JetBrainsMonoFontFamily = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Medium))

@Immutable
data class StarlightPalette(
    val themeStyle: CameraThemeStyle,
    val accent: Color,
    val secondaryAccent: Color,
    val canvasBackground: Color,
    val surfaceGlass: Color,
    val surfaceSheet: Color,
    val surfaceCard: Color,
    val borderSpecular: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val dangerRed: Color,
    val cornerRadius: Dp,
    val useGlassBlur: Boolean
)

val LocalStarlightPalette = staticCompositionLocalOf {
    buildPalette(CameraThemeStyle.LIQUID_GLASS, AccentStyle.LEICA_RED, glassEnabled = true)
}

fun buildPalette(
    theme: CameraThemeStyle,
    accentStyle: AccentStyle,
    glassEnabled: Boolean
): StarlightPalette {
    val accentColor = when (accentStyle) {
        AccentStyle.LEICA_RED -> Color(0xFFE2231A)
        AccentStyle.LEICA_GOLD -> Color(0xFFF5C36C)
        AccentStyle.HASSELBLAD_ORANGE -> Color(0xFFFF6A00)
        AccentStyle.HYPER_CYAN -> Color(0xFF38BDF8)
    }
    return when (theme) {
        CameraThemeStyle.LIQUID_GLASS -> StarlightPalette(
            themeStyle = theme,
            accent = accentColor,
            secondaryAccent = Color(0xFF7CE0FF),
            canvasBackground = Color(0xFF05070B),
            surfaceGlass = if (glassEnabled) Color(0x940E131B) else Color(0xE0111620),
            surfaceSheet = Color(0xDE10151F),
            surfaceCard = Color(0xB818202D),
            borderSpecular = Color(0x38FFFFFF),
            textPrimary = Color(0xFFF6F8FC),
            textSecondary = Color(0xFF9EB0C6),
            dangerRed = Color(0xFFE53935),
            cornerRadius = 26.dp,
            useGlassBlur = glassEnabled
        )
        CameraThemeStyle.LEICA_CLASSIC -> StarlightPalette(
            themeStyle = theme,
            accent = accentColor,
            secondaryAccent = Color(0xFFD9A75A),
            canvasBackground = Color(0xFF0C0D0F),
            surfaceGlass = Color(0xE817181C),
            surfaceSheet = Color(0xF5141518),
            surfaceCard = Color(0xFF1F2126),
            borderSpecular = Color(0x2EFFFFFF),
            textPrimary = Color(0xFFF4F3EE),
            textSecondary = Color(0xFFA6A39B),
            dangerRed = Color(0xFFE2231A),
            cornerRadius = 14.dp,
            useGlassBlur = false
        )
        CameraThemeStyle.MIUI_LIQUID -> StarlightPalette(
            themeStyle = theme,
            accent = if (accentStyle == AccentStyle.LEICA_RED) Color(0xFFFFBA00) else accentColor,
            secondaryAccent = Color(0xFF38BDF8),
            canvasBackground = Color(0xFF070A10),
            surfaceGlass = if (glassEnabled) Color(0xAA121722) else Color(0xE6141926),
            surfaceSheet = Color(0xEA121722),
            surfaceCard = Color(0xCC1C2333),
            borderSpecular = Color(0x337CE0FF),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFFA3B4CC),
            dangerRed = Color(0xFFFF3B30),
            cornerRadius = 24.dp,
            useGlassBlur = glassEnabled
        )
        CameraThemeStyle.PITCH_BLACK_OLED -> StarlightPalette(
            themeStyle = theme,
            accent = accentColor,
            secondaryAccent = Color(0xFF94A3B8),
            canvasBackground = Color(0xFF000000),
            surfaceGlass = Color(0xEE000000),
            surfaceSheet = Color(0xFF050506),
            surfaceCard = Color(0xFF0C0C0E),
            borderSpecular = Color(0x26FFFFFF),
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFF8B909A),
            dangerRed = Color(0xFFD32F2F),
            cornerRadius = 16.dp,
            useGlassBlur = false
        )
        CameraThemeStyle.PRO_ALPHA -> StarlightPalette(
            themeStyle = theme,
            accent = if (accentStyle == AccentStyle.LEICA_RED) Color(0xFFFF6A00) else accentColor,
            secondaryAccent = Color(0xFF00E5FF),
            canvasBackground = Color(0xFF090B0E),
            surfaceGlass = Color(0xE60F1319),
            surfaceSheet = Color(0xF50E1117),
            surfaceCard = Color(0xFF171D26),
            borderSpecular = Color(0x4000E5FF),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFF8EA4BE),
            dangerRed = Color(0xFFFF3B30),
            cornerRadius = 10.dp,
            useGlassBlur = glassEnabled
        )
    }
}

private val StarlightTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        letterSpacing = (-0.5).sp
    ),
    titleLarge = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = Lg1055FontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = Lg1055FontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun StarlightCameraTheme(
    themeStyle: CameraThemeStyle = CameraThemeStyle.LIQUID_GLASS,
    accentStyle: AccentStyle = AccentStyle.LEICA_RED,
    glassEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = buildPalette(themeStyle, accentStyle, glassEnabled)
    val colorScheme = darkColorScheme(
        primary = palette.accent,
        secondary = palette.secondaryAccent,
        background = palette.canvasBackground,
        surface = palette.surfaceSheet,
        surfaceVariant = palette.surfaceCard,
        onPrimary = Color.White,
        onSecondary = Color(0xFF061018),
        onBackground = palette.textPrimary,
        onSurface = palette.textPrimary,
        onSurfaceVariant = palette.textSecondary,
        error = palette.dangerRed
    )

    CompositionLocalProvider(LocalStarlightPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = StarlightTypography,
            content = content
        )
    }
}
