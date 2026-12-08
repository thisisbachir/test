package com.seventyfivehard.tracker.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seventyfivehard.tracker.R
import com.seventyfivehard.tracker.data.ThemeMode

/**
 * Fixed accent colours that read well on both light and dark backgrounds. Use them for icons,
 * fills and charts. For coloured *text* use [MaterialTheme.tones], which adjusts per theme.
 */
object Palette {
    val Fire = Color(0xFFF2557E)
    val Done = Color(0xFF10B981)
    val Missed = Color(0xFFF43F5E)
    val Water = Color(0xFF38A8F8)
    val Reading = Color(0xFFF5A524)
    val Outdoor = Color(0xFF14B8A6)
    val Photo = Color(0xFF8B5CF6)
    val Muted = Color(0xFF8E8BA8)
}

/** The holographic gradient: violet, indigo, cyan and a touch of pink. */
object Holo {
    /** Deep stops: white text stays readable on top (buttons, today's tile). */
    val deep = listOf(Color(0xFF7C3AED), Color(0xFF4F46E5), Color(0xFF0E7FA8))
    /** Bright stops for strokes, rings and borders. */
    val bright = listOf(Color(0xFFA78BFA), Color(0xFF22D3EE), Color(0xFFF472B6))
    val fill: Brush = Brush.horizontalGradient(deep)
}

/** Theme-aware semantic colours: [x] for icons and fills, [xText] for text on the background. */
@Immutable
data class Tones(
    val success: Color,
    val successText: Color,
    val warning: Color,
    val warningText: Color,
    val info: Color,
    val infoText: Color,
    val calm: Color,
    val calmText: Color,
    val danger: Color,
    /** Hairline border used on small tiles. */
    val cardBorder: Color,
    /** Translucent card fill: the aurora glows through. */
    val glass: Color,
    /** Holographic hairline around cards. */
    val glassBorder: Brush,
    /** Aurora blobs drawn behind every screen. */
    val aurora: List<Color>,
    /** Gradient for big titles. */
    val titleBrush: Brush,
    val dark: Boolean,
)

private val LightTones = Tones(
    success = Palette.Done, successText = Color(0xFF047857),
    warning = Palette.Reading, warningText = Color(0xFF92400E),
    info = Palette.Water, infoText = Color(0xFF0369A1),
    calm = Palette.Photo, calmText = Color(0xFF5B21B6),
    danger = Color(0xFFE11D48),
    cardBorder = Color(0xFFE4E0F7),
    glass = Color.White.copy(alpha = 0.74f),
    glassBorder = Brush.linearGradient(listOf(Color(0x59A78BFA), Color(0x4022D3EE), Color(0x4DF472B6))),
    aurora = listOf(Color(0x40A78BFA), Color(0x3322D3EE), Color(0x2EF472B6)),
    titleBrush = Brush.linearGradient(listOf(Color(0xFF2E1065), Color(0xFF5B21B6), Color(0xFF0E7490))),
    dark = false,
)

private val DarkTones = Tones(
    success = Color(0xFF34D399), successText = Color(0xFF6EE7B7),
    warning = Color(0xFFFBBF24), warningText = Color(0xFFFCD34D),
    info = Color(0xFF38BDF8), infoText = Color(0xFF7DD3FC),
    calm = Color(0xFFA78BFA), calmText = Color(0xFFC4B5FD),
    danger = Color(0xFFFB7185),
    cardBorder = Color(0x1FFFFFFF),
    glass = Color(0xFF16163A).copy(alpha = 0.62f),
    glassBorder = Brush.linearGradient(listOf(Color(0x66A78BFA), Color(0x3322D3EE), Color(0x59F472B6))),
    aurora = listOf(Color(0x707C3AED), Color(0x4D06B6D4), Color(0x47DB2777)),
    titleBrush = Brush.linearGradient(listOf(Color(0xFFE9E3FF), Color(0xFFB9A6FF), Color(0xFF7DE3F4))),
    dark = true,
)

val LocalTones = staticCompositionLocalOf { LightTones }

val MaterialTheme.tones: Tones
    @Composable @ReadOnlyComposable get() = LocalTones.current

private val LightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFF6D28D9),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE6FF),
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = Color(0xFF059669),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5F7EA),
    onSecondaryContainer = Color(0xFF053B2B),
    tertiary = Color(0xFF0E7490),
    background = Color(0xFFF5F3FF),
    onBackground = Color(0xFF16132B),
    surface = Color(0xFFF5F3FF),
    onSurface = Color(0xFF16132B),
    surfaceVariant = Color(0xFFE9E5FA),
    onSurfaceVariant = Color(0xFF5A5672),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFBFAFF),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFEFECFB),
    surfaceContainerHighest = Color(0xFFE4E0F5),
    inverseSurface = Color(0xFF221E3D),
    inverseOnSurface = Color(0xFFF2EFFF),
    outline = Color(0xFFC6C1E0),
    outlineVariant = Color(0xFFE4E0F5),
    error = Color(0xFFE11D48),
    scrim = Color.Black,
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFB4A0FF),
    onPrimary = Color(0xFF1C0F4D),
    primaryContainer = Color(0xFF33236E),
    onPrimaryContainer = Color(0xFFE6DEFF),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF00281A),
    secondaryContainer = Color(0xFF0F3D33),
    onSecondaryContainer = Color(0xFFC3F5E3),
    tertiary = Color(0xFF22D3EE),
    background = Color(0xFF07071A),
    onBackground = Color(0xFFEEECFF),
    surface = Color(0xFF07071A),
    onSurface = Color(0xFFEEECFF),
    surfaceVariant = Color(0xFF22213F),
    onSurfaceVariant = Color(0xFFA6A3C8),
    surfaceContainerLowest = Color(0xFF050512),
    surfaceContainerLow = Color(0xFF0F0F26),
    surfaceContainer = Color(0xFF15152F),
    surfaceContainerHigh = Color(0xFF1F1E3D),
    surfaceContainerHighest = Color(0xFF2A294C),
    inverseSurface = Color(0xFFE9E6FF),
    inverseOnSurface = Color(0xFF15152F),
    outline = Color(0xFF45426E),
    outlineVariant = Color(0xFF26254A),
    error = Color(0xFFFB7185),
    scrim = Color.Black,
)

/** Space Grotesk for headings and numbers: the techy voice. Body text stays in the system font for reading. */
private val Grotesk = FontFamily(
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_medium, FontWeight.SemiBold),
    Font(R.font.space_grotesk_bold, FontWeight.Bold),
)

private val base = Typography()
private val AppTypography = base.copy(
    displayLarge = base.displayLarge.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp),
    displayMedium = base.displayMedium.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    displaySmall = base.displaySmall.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold),
    headlineLarge = TextStyle(fontFamily = Grotesk, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontFamily = Grotesk, fontSize = 27.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = Grotesk, fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontFamily = Grotesk, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun isAppDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun TrackerTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalTones provides if (dark) DarkTones else LightTones) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
