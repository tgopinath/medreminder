package com.gopinath.medreminder.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gopinath.medreminder.data.prefs.ThemeMode

object Brand {
    val Primary = Color(0xFF237C70)
    val Secondary = Color(0xFF72B6A5)
    val Background = Color(0xFFF6F8F7)
    val Surface = Color(0xFFFFFFFF)
    val TextPrimary = Color(0xFF172B28)
    val TextSecondary = Color(0xFF71817C)
    val Warning = Color(0xFFE9A23B)
    val Danger = Color(0xFFD9534F)
    val Success = Color(0xFF299D70)
    val DarkBackground = Color(0xFF101B19)
    val DarkSurface = Color(0xFF192724)
    val DarkPrimary = Color(0xFF79C6B4)
    val DarkText = Color(0xFFF2F7F5)
    /** Member avatar tints, chosen to stay readable with white initials. */
    val MemberColors = listOf(Color(0xFF237C70), Color(0xFF8A6FB8), Color(0xFFC9784A), Color(0xFF3F7FB5), Color(0xFFB85C7A), Color(0xFF6E8B3D))
}

@Immutable
data class StatusColors(val success: Color, val warning: Color, val danger: Color, val muted: Color, val successContainer: Color, val warningContainer: Color, val dangerContainer: Color, val mutedContainer: Color)

val LocalStatusColors = staticCompositionLocalOf {
    StatusColors(Brand.Success, Brand.Warning, Brand.Danger, Brand.TextSecondary, Color(0xFFE3F4EC), Color(0xFFFCF1DF), Color(0xFFFBE7E6), Color(0xFFEDF1EF))
}

private val LightColors = lightColorScheme(
    primary = Brand.Primary, onPrimary = Color.White, primaryContainer = Color(0xFFD5EDE7), onPrimaryContainer = Color(0xFF0E3A34),
    secondary = Brand.Secondary, onSecondary = Color.White, secondaryContainer = Color(0xFFE2F2EE), onSecondaryContainer = Color(0xFF173F37),
    background = Brand.Background, onBackground = Brand.TextPrimary, surface = Brand.Surface, onSurface = Brand.TextPrimary,
    surfaceVariant = Color(0xFFEDF1EF), onSurfaceVariant = Brand.TextSecondary, surfaceContainer = Brand.Surface, surfaceContainerLow = Color(0xFFF9FBFA),
    surfaceContainerHigh = Color(0xFFF1F4F3), surfaceContainerHighest = Color(0xFFE9EEEC),
    outline = Color(0xFFC9D3D0), outlineVariant = Color(0xFFE3E9E7), error = Brand.Danger, onError = Color.White, errorContainer = Color(0xFFFBE7E6),
)

private val DarkColors = darkColorScheme(
    primary = Brand.DarkPrimary, onPrimary = Color(0xFF0B2A25), primaryContainer = Color(0xFF1F4A43), onPrimaryContainer = Color(0xFFCDEDE5),
    secondary = Brand.Secondary, onSecondary = Color(0xFF0B2A25), secondaryContainer = Color(0xFF213B36), onSecondaryContainer = Color(0xFFD5EEE7),
    background = Brand.DarkBackground, onBackground = Brand.DarkText, surface = Brand.DarkSurface, onSurface = Brand.DarkText,
    surfaceVariant = Color(0xFF22322F), onSurfaceVariant = Color(0xFFA6B6B1), surfaceContainer = Brand.DarkSurface, surfaceContainerLow = Color(0xFF15211F),
    surfaceContainerHigh = Color(0xFF1F2E2B), surfaceContainerHighest = Color(0xFF263734),
    outline = Color(0xFF3C4F4B), outlineVariant = Color(0xFF2C3D3A), error = Color(0xFFEF8A86), onError = Color(0xFF3B0A08), errorContainer = Color(0xFF4A1E1C),
)

private val DarkStatus = StatusColors(Color(0xFF5CC79B), Color(0xFFF0BA65), Color(0xFFEF8A86), Color(0xFFA6B6B1), Color(0xFF1C3A2F), Color(0xFF3D3020), Color(0xFF45201E), Color(0xFF22322F))

private val Sans = FontFamily.SansSerif

val MedTypography = Typography(
    displaySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 23.sp),
    titleSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.4.sp),
)

val MedShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
)

/** 8dp spacing scale. */
object Space { val xs = 4.dp; val s = 8.dp; val m = 16.dp; val l = 24.dp; val xl = 32.dp; val screen = 20.dp }

@Composable
fun MedTheme(themeMode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (themeMode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    CompositionLocalProvider(LocalStatusColors provides if (dark) DarkStatus else LocalStatusColors.current) {
        MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = MedTypography, shapes = MedShapes, content = content)
    }
}
