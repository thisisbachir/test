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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seventyfivehard.tracker.data.ThemeMode

/**
 * Fixed accent colours that read well on both light and dark backgrounds. Use them for icons,
 * fills and charts. For coloured *text* use [MaterialTheme.tones], which adjusts per theme.
 */
object Palette {
    val Fire = Color(0xFFE8502F)
    val Done = Color(0xFF26A65B)
    val Missed = Color(0xFFD93A2F)
    val Water = Color(0xFF2F8CF0)
    val Reading = Color(0xFFF0A020)
    val Outdoor = Color(0xFF1FB384)
    val Photo = Color(0xFF8C6BF0)
    val Muted = Color(0xFF8E8E96)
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
    /** Hairline border used on light cards. */
    val cardBorder: Color,
    val dark: Boolean,
)

private val LightTones = Tones(
    success = Palette.Done, successText = Color(0xFF13773D),
    warning = Palette.Reading, warningText = Color(0xFF8A5300),
    info = Palette.Water, infoText = Color(0xFF155FB8),
    calm = Palette.Photo, calmText = Color(0xFF5B3BC4),
    danger = Color(0xFFC62E24),
    cardBorder = Color(0xFFE6E6EB),
    dark = false,
)

private val DarkTones = Tones(
    success = Color(0xFF3CCB72), successText = Color(0xFF6BDB95),
    warning = Color(0xFFFFB534), warningText = Color(0xFFFFC966),
    info = Color(0xFF5AA9FF), infoText = Color(0xFF8CC3FF),
    calm = Color(0xFFA98BFF), calmText = Color(0xFFC3AEFF),
    danger = Color(0xFFFF6B60),
    cardBorder = Color.Transparent,
    dark = true,
)

val LocalTones = staticCompositionLocalOf { LightTones }

val MaterialTheme.tones: Tones
    @Composable @ReadOnlyComposable get() = LocalTones.current

private val LightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFFD9441F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE3DA),
    onPrimaryContainer = Color(0xFF5A1705),
    secondary = Color(0xFF26A65B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDF5E5),
    onSecondaryContainer = Color(0xFF0B3D1F),
    tertiary = Color(0xFF2F6FD6),
    background = Color(0xFFF4F4F6),
    onBackground = Color(0xFF17171B),
    surface = Color(0xFFF4F4F6),
    onSurface = Color(0xFF17171B),
    surfaceVariant = Color(0xFFE9E9EE),
    onSurfaceVariant = Color(0xFF5E5E68),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFAFB),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFEDEDF1),
    surfaceContainerHighest = Color(0xFFE3E3E9),
    inverseSurface = Color(0xFF2A2A30),
    inverseOnSurface = Color(0xFFF2F2F5),
    outline = Color(0xFFC4C4CC),
    outlineVariant = Color(0xFFE3E3E8),
    error = Color(0xFFC62E24),
    scrim = Color.Black,
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFFF6A47),
    onPrimary = Color(0xFF2B0A02),
    primaryContainer = Color(0xFF4A1A0E),
    onPrimaryContainer = Color(0xFFFFDAD0),
    secondary = Color(0xFF3CCB72),
    onSecondary = Color(0xFF00210E),
    secondaryContainer = Color(0xFF14432A),
    onSecondaryContainer = Color(0xFFC4F2D4),
    tertiary = Color(0xFF5AA9FF),
    background = Color(0xFF0F0F12),
    onBackground = Color(0xFFF1F1F4),
    surface = Color(0xFF0F0F12),
    onSurface = Color(0xFFF1F1F4),
    surfaceVariant = Color(0xFF26262D),
    onSurfaceVariant = Color(0xFFA3A3AD),
    surfaceContainerLowest = Color(0xFF0A0A0C),
    surfaceContainerLow = Color(0xFF151519),
    surfaceContainer = Color(0xFF1B1B20),
    surfaceContainerHigh = Color(0xFF25252B),
    surfaceContainerHighest = Color(0xFF303037),
    inverseSurface = Color(0xFFEDEDF1),
    inverseOnSurface = Color(0xFF1B1B20),
    outline = Color(0xFF4A4A53),
    outlineVariant = Color(0xFF2C2C33),
    error = Color(0xFFFF6B60),
    scrim = Color.Black,
)

private val base = Typography()
private val AppTypography = base.copy(
    displayLarge = base.displayLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1).sp),
    displayMedium = base.displayMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold),
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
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
